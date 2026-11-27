package com.example.androidbackupgui.backup

import com.example.androidbackupgui.root.RootShell
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.File
import java.nio.file.Files

class BackupIntegrityCheckerTest : FunSpec({
    val pkg = "com.example.app"
    lateinit var dir: File
    lateinit var archive: File

    beforeTest {
        dir = Files.createTempDirectory("backup-checksum").toFile()
        val appDir = File(dir, pkg)
        appDir.mkdir()
        archive = File(appDir, "${pkg}_data.tar.gz")
        archive.createNewFile()
        mockkObject(RootShell)
    }
    afterTest {
        unmockkObject(RootShell)
        dir.deleteRecursively()
    }

    test("校验清单中的路径相对于备份根目录") {
        val digest = "a".repeat(64)
        coEvery { RootShell.exec(any()) } returns RootShell.ShellResult("$digest  -", "", 0)

        BackupIntegrityChecker.generateChecksumFile(dir, listOf(pkg), "gzip") shouldBe true
        File(dir, "checksums.sha256").readText() shouldBe "$digest  $pkg/${archive.name}"
    }

    test("读取摘要失败时归档校验和清单生成均失败") {
        coEvery { RootShell.exec(any()) } returns RootShell.ShellResult("", "", 0)
        coEvery { RootShell.exec(match { it.startsWith("sha256sum") }) } returns
            RootShell.ShellResult("", "read error", 1)

        BackupIntegrityChecker.checkArchive(archive.absolutePath, false).isComplete shouldBe false
        BackupIntegrityChecker.generateChecksumFile(dir, listOf(pkg), "gzip") shouldBe false
        File(dir, "checksums.sha256").exists() shouldBe false
    }
})
