package com.example.androidbackupgui.backup.restic

import android.util.Log
import com.example.androidbackupgui.AppText
import com.example.androidbackupgui.AppText.Companion.text
import com.example.androidbackupgui.R
import com.example.androidbackupgui.backup.AppInfo
import com.example.androidbackupgui.backup.BackupFileIO
import com.example.androidbackupgui.backup.core.AppDetailsBuilder
import com.example.androidbackupgui.backup.core.AppError
import com.example.androidbackupgui.backup.core.AppResult
import com.example.androidbackupgui.backup.core.LogUtil
import com.example.androidbackupgui.backup.core.SnapshotAppInfo
import com.example.androidbackupgui.backup.core.err
import com.example.androidbackupgui.backup.scan.AppScanner
import com.example.androidbackupgui.root.RootShell
import com.example.androidbackupgui.root.shellEscape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * "流式"备份——将应用数据 tar 到临时目录，然后由 restic 统一备份。
 *
 * 原实现使用 FIFO + `restic backup --stdin`，但由于 RootShell 每次 exec
 * 会独立打开/关闭 FIFO，导致 restic 在第一次写入后收到 EOF 退出。
 *
 * 当前实现改为：
 * 1. 创建临时工作目录 stream_data/
 * 2. 将元数据 + APK 文件复制到该目录
 * 3. 对每个应用，tar 数据到该目录下的独立文件
 * 4. 运行 restic backup 指向该目录（无 --stdin，无 FIFO）
 * 5. 备份完成后清理临时目录
 *
 * 和普通备份的区别：临时目录会在备份完成后自动删除，不留本地存档。
 * 仅当 [BackupConfig.useStreaming] 启用时使用。
 */
object ResticStreamBackup {
    private const val TAG = "ResticStreamBackup"

    /** 单个应用跳过备份的数据大小阈值（500MB） */
    private const val MAX_STREAM_APP_SIZE_BYTES = 500L * 1024 * 1024

    /**
     * Run a streaming backup.
     */
    suspend fun backup(
        cacheDir: File,
        ownPackageName: String,
        apps: List<AppInfo>,
        noDataBackup: Set<String>,
        legacyApps: Map<String, SnapshotAppInfo>?,
        userId: String,
        restic: ResticWrapper,
        repoPath: String,
        password: String,
        tags: List<String>,
        hostname: String?,
        backend: String,
        backendUrl: String,
        backendUser: String,
        backendPass: String,
        backendShare: String,
        onProgress: suspend (ResticTransferProgress) -> Unit = {},
    ): AppResult<ResticWrapper.BackupSummary> =
        withContext(Dispatchers.IO) {
            suspend fun emit(message: AppText, fraction: Float? = null) {
                withContext(Dispatchers.Main) { onProgress(ResticTransferProgress(message, fraction)) }
            }

            // ── 1. Create temporary work directory ──────
            val workDir = File(cacheDir, "stream_data")
            if (workDir.exists()) RootShell.exec("rm -rf '${workDir.absolutePath.shellEscape()}'")
            workDir.mkdirs()
            Log.i(TAG, "Work dir created at ${workDir.absolutePath}")

            try {
                // ── 2. Write metadata ─────────────────────
                // 文件直接放在 workDir 根下，与普通备份结构一致
                emit(text(R.string.restic_prepare_metadata))
                BackupFileIO.writeFileForBackup(
                    File(workDir, "appList.txt"),
                    apps.joinToString("\n") { it.packageName.value },
                )
                BackupFileIO.writeFileForBackup(
                    File(workDir, "app_details.json"),
                    AppDetailsBuilder.buildAppDetailsJson(apps, legacyApps),
                )
                val manifestJson = buildString {
                    append("{")
                    append("\"schemaVersion\":1,")
                    append("\"mode\":\"restic-streaming-experimental\",")
                    append("\"completeBackup\":false,")
                    append("\"included\":[\"metadata\",\"apk\",\"app_data\"],")
                    append("\"excluded\":[\"obb\",\"external_data\",\"permissions\",\"ssaid\",\"wifi\"],")
                    append("\"maxAppDataBytes\":${MAX_STREAM_APP_SIZE_BYTES},")
                    append("\"createdAtEpochSeconds\":${System.currentTimeMillis() / 1000}")
                    append("}")
                }
                BackupFileIO.writeFileForBackup(
                    File(workDir, "streaming_manifest.json"),
                    manifestJson,
                )
                Log.i(TAG, "Metadata written to ${workDir.absolutePath}")

                // ── 3. Backup APK files ───────────────────
                // 统一使用 per-app 子目录结构，与普通备份和恢复代码兼容
                emit(text(R.string.restic_backup_apks))
                var apkCount = 0
                for (app in apps) {
                    if (!coroutineContext.isActive) return@withContext err(AppError.Cancelled)
                    val appDir = File(workDir, app.packageName.value)
                    appDir.mkdirs()
                    val paths = AppScanner.getApkPaths(app.packageName.value)
                    for ((i, apkPath) in paths.withIndex()) {
                        val destName = if (paths.size > 1) "${app.packageName.value}_split_$i.apk" else "${app.packageName.value}.apk"
                        val cpOk =
                            RootShell
                                .exec(
                                    "cp '${apkPath.shellEscape()}' '${File(appDir, destName).absolutePath.shellEscape()}' 2>/dev/null",
                                ).isSuccess
                        if (cpOk) apkCount++
                    }
                }
                Log.i(TAG, "Backed up $apkCount APK files")

                // ── 4. Backup app data ────────────────────
                var successCount = 0
                var failCount = 0

                for ((index, app) in apps.withIndex()) {
                    if (!coroutineContext.isActive) return@withContext err(AppError.Cancelled)

                    val pkgName = app.packageName.value
                    if (pkgName in noDataBackup) {
                        Log.d(TAG, "backup: skipping data for $pkgName (excluded)")
                        continue
                    }

                    emit(text(R.string.restic_backup_data, pkgName, index + 1, apps.size))

                    // Force-stop app before data backup for consistency
                    if (pkgName !in listOf("bin.mt.plus", "com.termux", "bin.mt.plus.canary", ownPackageName)) {
                        RootShell.exec("am force-stop --user ${userId.shellEscape()} '${pkgName.shellEscape()}' 2>/dev/null")
                    }

                    // Check data dirs exist
                    val dirs = mutableListOf<String>()
                    val dataCheck = RootShell.exec("test -d '/data/data/${pkgName.shellEscape()}' && echo 1 || echo 0")
                    if (dataCheck.output.trim() == "1") dirs.add("/data/data/$pkgName")

                    val userDeCheck =
                        RootShell.exec(
                            "test -d '/data/user_de/${userId.shellEscape()}/${pkgName.shellEscape()}' && echo 1 || echo 0",
                        )
                    if (userDeCheck.output.trim() == "1") dirs.add("/data/user_de/$userId/$pkgName")

                    if (dirs.isEmpty()) {
                        Log.d(TAG, "backup: no data dirs for $pkgName, skipping")
                        continue
                    }

                    // Estimate size, skip oversized apps
                    val dirArgs = dirs.joinToString(" ") { "'${it.shellEscape()}'" }
                    val preCheck =
                        RootShell.exec(
                            "du -sb --exclude='cache' --exclude='code_cache' --exclude='lib' --exclude='no_backup' --exclude='.ota' $dirArgs 2>/dev/null | awk '{s+=\$1} END{print s}'",
                        )
                    val estimatedBytes = preCheck.output.trim().toLongOrNull() ?: 0L
                    if (estimatedBytes > MAX_STREAM_APP_SIZE_BYTES) {
                        emit(text(R.string.restic_skip_large_data, pkgName, estimatedBytes / 1024 / 1024))
                        Log.w(TAG, "backup: $pkgName too large (${estimatedBytes / 1024 / 1024}MB), skipping")
                        continue
                    }

                    // Tar app data to per-app subdirectory
                    val appDir = File(workDir, pkgName)
                    appDir.mkdirs()
                    val tarFile = File(appDir, "${pkgName}_data.tar.zst")
                    // 使用系统 tar + 捆绑的 zstd（从 cacheDir 推导 filesDir）
                    val filesDir = File(cacheDir.parentFile, "files")
                    val zstdBin = File(File(filesDir, "bin"), "zstd_bin")
                    val zstdCmd = if (zstdBin.canExecute()) zstdBin.absolutePath else "zstd"
                    val tarCmd = "set -o pipefail; tar -cf - $dirArgs --exclude='cache' --exclude='code_cache' --exclude='lib' --exclude='no_backup' --exclude='.ota' 2>/dev/null | $zstdCmd -T0 -o '${tarFile.absolutePath.shellEscape()}'"
                    RootShell.exec("chmod +x '${zstdBin.absolutePath.shellEscape()}' 2>/dev/null")

                    val result = RootShell.exec(tarCmd)
                    if (result.isSuccess && tarFile.length() > 0) {
                        successCount++
                    } else {
                        Log.w(TAG, "backup: tar failed for $pkgName exit=${result.exitCode} err='${result.error.take(200)}'")
                        failCount++
                    }
                }

                emit(text(R.string.restic_upload_data, successCount, failCount))

                if (failCount > 0) {
                    Log.w(TAG, "backup: $failCount app(s) failed tar, aborting restic backup")
                    return@withContext err(AppError.Restic("tar failed for $failCount app(s)", -1, "", displayText = text(R.string.restic_tar_failed, failCount)))
                }

                // ── 5. Run restic backup ──────────────────
                val args = mutableListOf("backup", "--json")
                args.add(workDir.absolutePath)
                for (tag in tags) {
                    args.add("--tag")
                    args.add(tag)
                }
                if (hostname != null) {
                    args.add("--host")
                    args.add(hostname)
                }

                val cmdArgs = restic.runner.buildCommandArgs(args)
                Log.i(TAG, "Running restic ${cmdArgs.joinToString(" ")}")

                val result =
                    restic.executor.runResticStreamingWithBackend(
                        args = args,
                        repoPath = repoPath,
                        password = password,
                        cacheDir = restic.cacheDir,
                        backend = backend,
                        backendUrl = backendUrl,
                        backendUser = backendUser,
                        backendPass = backendPass,
                        backendShare = backendShare,
                        backendDomain = restic.backendDomain,
                        runner = restic.runner,
                        envResolver = restic.envResolver,
                        bridgeRunner = restic.bridgeRunner,
                        onLine = { line ->
                            try {
                                val progress = resticJson.decodeFromString<ResticWrapper.ResticProgress>(line)
                                if (progress.messageType == "status") {
                                    emit(
                                        text(
                                            R.string.restic_upload_progress,
                                            progress.percentDone * 100,
                                            progress.filesDone,
                                            progress.totalFiles,
                                            progress.bytesDone / 1024 / 1024,
                                            progress.totalBytes / 1024 / 1024,
                                        ),
                                        progress.percentDone.toFloat().coerceIn(0f, 1f),
                                    )
                                }
                            } catch (_: Exception) {
                                if (line.length < 200) emit(AppText.Raw(line))
                            }
                        },
                    )

                if (result.exitCode != 0) {
                    Log.e(TAG, "restic backup failed: exit=${result.exitCode} stderr=${result.stderr.take(500)}")
                    return@withContext err(AppError.Restic("restic 备份失败", result.exitCode, result.stderr, displayText = text(R.string.restic_command_failed, "backup")))
                }

                // ── 6. Parse summary ─────────────────────
                val summaryLine =
                    result.stdout.lines().lastOrNull { line ->
                        line.contains("\"message_type\"") && line.contains("\"summary\"")
                    }
                val summary =
                    if (summaryLine != null) {
                        try {
                            resticJson.decodeFromString<ResticWrapper.BackupSummary>(summaryLine)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to parse summary: ${e.message}")
                            null
                        }
                    } else {
                        null
                    }

                if (summary == null) {
                    return@withContext err(AppError.Parse("restic 未返回摘要信息", "", displayText = text(R.string.restic_backup_summary_missing)))
                }

                // ── 7. Verify snapshot ───────────────────
                val snapshotId = summary.snapshotId
                emit(text(R.string.restic_verify_snapshot, snapshotId.take(8)))
                val verified = try {
                    restic.executor.withBackend(
                        repoPath = repoPath,
                        password = password,
                        cacheDir = restic.cacheDir,
                        backend = backend,
                        backendUrl = backendUrl,
                        backendUser = backendUser,
                        backendPass = backendPass,
                        backendShare = backendShare,
                        backendDomain = restic.backendDomain,
                        runner = restic.runner,
                        envResolver = restic.envResolver,
                        bridgeRunner = restic.bridgeRunner,
                    ) { env ->
                        val verifyResult = restic.runner.runRestic(env, "snapshots", "--json")
                        verifyResult.exitCode == 0 && verifyResult.stdout.contains(snapshotId)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "backup: snapshot verification failed: ${e.message}")
                    false
                }

                if (!verified) {
                    Log.w(TAG, "backup: snapshot $snapshotId NOT found in snapshots list!")
                    return@withContext err(AppError.Restic("快照验证失败: $snapshotId", -1, "", displayText = text(R.string.restic_snapshot_verify_failed, snapshotId)))
                }
                Log.i(TAG, "backup: snapshot $snapshotId verified")

                AppResult.Success(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogUtil.e(TAG, "backup failed: ${e.message}")
                err(AppError.Restic("流式备份异常: ${e.message}", -1, "", displayText = text(R.string.backup_failed_detail, e.message ?: text(R.string.error_unknown))))
            } finally {
                // ── 8. Cleanup ───────────────────────────
                emit(text(R.string.restic_cleanup_temporary))
                RootShell.exec("rm -rf '${workDir.absolutePath.shellEscape()}'")
                Log.i(TAG, "Work dir cleaned up")
            }
        }
}
