package com.example.androidbackupgui.ui

import com.example.androidbackupgui.R
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.checkAll

class StageDisplayNameTest : FunSpec({

    context("backupStageLabelRes") {
        test("maps known backup stages to label resources") {
            backupStageLabelRes("apk") shouldBe R.string.stage_backup_apk
            backupStageLabelRes("data") shouldBe R.string.stage_backup_data
            backupStageLabelRes("obb") shouldBe R.string.stage_backup_obb
            backupStageLabelRes("ssaid") shouldBe R.string.stage_backup_ssaid
            backupStageLabelRes("appdone") shouldBe R.string.stage_app_done
            backupStageLabelRes("restic") shouldBe R.string.stage_upload
            backupStageLabelRes("done") shouldBe R.string.status_done
            backupStageLabelRes("partial") shouldBe R.string.stage_partial
        }

        test("empty stage falls back to 处理中 (not 完成)") {
            // 回归测试：原来空字符串 per-app "done" 会让 UI 反复闪"完成"，
            // 现在空串显示"处理中"，per-app 完成是"已完成"，避免误导用户。
            backupStageLabelRes("") shouldBe R.string.stage_working
        }

        test("unknown stage has no label resource") {
            backupStageLabelRes("weird-stage") shouldBe null
        }

        test("every stage produced by BackupOperation has a non-default mapping") {
            // 这些是 BackupOperation.kt 实际 emit 的所有 stage 值，
            // 任一新增未映射会导致 UI 显示原始英文 stage，需要在映射表里同步。
            val emittedStages = listOf("apk", "data", "obb", "ssaid", "appdone")
            emittedStages.forEach { stage ->
                val label = backupStageLabelRes(stage)
                label shouldNotBe null
                label shouldNotBe R.string.stage_working
            }
        }
    }

    context("restoreStageLabelRes") {
        test("maps known restore stages to label resources") {
            restoreStageLabelRes("install") shouldBe R.string.stage_restore_install
            restoreStageLabelRes("data") shouldBe R.string.stage_restore_data
            restoreStageLabelRes("obb") shouldBe R.string.stage_restore_obb
            restoreStageLabelRes("ssaid") shouldBe R.string.stage_restore_ssaid
            restoreStageLabelRes("permissions") shouldBe R.string.stage_restore_permissions
            restoreStageLabelRes("appdone") shouldBe R.string.stage_app_done
            restoreStageLabelRes("done") shouldBe R.string.status_done
            restoreStageLabelRes("partial") shouldBe R.string.stage_partial
        }

        test("empty stage falls back to 处理中") {
            restoreStageLabelRes("") shouldBe R.string.stage_working
        }

        test("every stage produced by RestoreOperation has a non-default mapping") {
            val emittedStages = listOf("install", "data", "obb", "ssaid", "permissions", "appdone")
            emittedStages.forEach { stage ->
                val label = restoreStageLabelRes(stage)
                label shouldNotBe null
                label shouldNotBe R.string.stage_working
            }
        }
    }

    context("partial stage is distinct from done") {
        // 备份工具关键诉求：失败状态必须可被 UI 区分（染 error 色 / 不拉满进度条）。
        // 这两个映射必须不同，否则 ProgressBlock 的 isError 分支永不触发。
        test("backup partial != done") {
            backupStageLabelRes("partial") shouldNotBe backupStageLabelRes("done")
        }

        test("restore partial != done") {
            restoreStageLabelRes("partial") shouldNotBe restoreStageLabelRes("done")
        }
    }

    context("fallbacks") {
        test("unknown stage is available for the UI to display as-is") {
            checkAll(30, Arb.element("unknown-stage", "custom-stage")) { stage ->
                backupStageLabelRes(stage) shouldBe null
                restoreStageLabelRes(stage) shouldBe null
            }
        }
    }
})
