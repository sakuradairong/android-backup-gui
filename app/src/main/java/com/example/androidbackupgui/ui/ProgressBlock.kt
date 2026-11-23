package com.example.androidbackupgui.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.androidbackupgui.R

/**
 * 备份/恢复通用结构化进度展示组件，三态：
 *  - [isRunning] && [progressTotal] > 0：显示阶段名 + 计数 + 进度条 + 消息行
 *  - [isRunning] && 无结构化进度：圆形 spinner + [statusText]
 *  - !isRunning：仅显示 [statusText]
 *
 * 阶段名通过 [stageLabelRes] 映射，由调用方提供（备份/恢复各有自己的映射表，
 * 见 [backupStageLabelRes] / [restoreStageLabelRes]）。
 *
 * 失败语义：当 [progressStage] 为 "partial" 时进度条与计数使用 error 色，
 * 用于让用户在多个应用部分失败时立刻察觉（备份工具的关键诉求）。
 *
 * @param progressPercent 0.0~1.0 的确定百分比，null 表示按计数计算
 */
@Composable
fun ProgressBlock(
    isRunning: Boolean,
    statusText: String,
    progressCurrent: Int,
    progressTotal: Int,
    progressStage: String,
    progressPackageName: String,
    progressMessage: String,
    progressPercent: Float?,
    stageLabelRes: (String) -> Int?,
    modifier: Modifier = Modifier,
) {
    val labelRes = stageLabelRes(progressStage)
    val stageLabel = if (labelRes != null) stringResource(labelRes) else progressStage
    val isError = progressStage == "partial"
    if (isRunning && progressTotal > 0) {
        val counterColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        val trackColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        val computedFraction =
            (progressPercent ?: (progressCurrent.toFloat() / progressTotal.coerceAtLeast(1)))
                .coerceIn(0f, 1f)

        Column(modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text =
                        stageLabel +
                            if (progressPackageName.isNotEmpty()) " — $progressPackageName" else "",
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "$progressCurrent/$progressTotal",
                    style = MaterialTheme.typography.labelSmall,
                    color = counterColor,
                )
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { computedFraction },
                color = trackColor,
                modifier = Modifier.fillMaxWidth().height(6.dp),
            )
            if (progressMessage.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = progressMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else if (isRunning) {
        Row(
            modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

@StringRes
internal fun backupStageLabelRes(stage: String): Int? =
    when (stage) {
        "apk" -> R.string.stage_backup_apk
        "data" -> R.string.stage_backup_data
        "obb" -> R.string.stage_backup_obb
        "ssaid" -> R.string.stage_backup_ssaid
        "restic" -> R.string.stage_upload
        else -> commonStageLabelRes(stage)
    }

@StringRes
internal fun restoreStageLabelRes(stage: String): Int? =
    when (stage) {
        "install" -> R.string.stage_restore_install
        "data" -> R.string.stage_restore_data
        "obb" -> R.string.stage_restore_obb
        "ssaid" -> R.string.stage_restore_ssaid
        "permissions" -> R.string.stage_restore_permissions
        "restic" -> R.string.stage_download
        else -> commonStageLabelRes(stage)
    }

@StringRes
private fun commonStageLabelRes(stage: String): Int? =
    when (stage) {
        "appdone" -> R.string.stage_app_done
        "done" -> R.string.status_done
        "partial" -> R.string.stage_partial
        "cancelled" -> R.string.status_cancelled
        "" -> R.string.stage_working
        else -> null
    }
