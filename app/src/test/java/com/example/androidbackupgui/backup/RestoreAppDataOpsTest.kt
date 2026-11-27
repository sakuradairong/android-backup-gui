package com.example.androidbackupgui.backup

import com.example.androidbackupgui.root.RootShell
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.File
import java.nio.file.Files

class RestoreAppDataOpsTest : FunSpec({
    test("各恢复步骤只校验并解压自己的归档") {
        val dir = Files.createTempDirectory("restore-archives").toFile()
        val pkg = "com.example.app_external"
        val internal = File(dir, "${pkg}_data.tar.gz")
        val external = File(dir, "${pkg}_external_data.tar.zst")
        val obb = File(dir, "${pkg}_obb.tar")
        mockkObject(RootShell, RestoreArchiveSafety)
        try {
            listOf(internal, external, obb).forEach { it.createNewFile() }
            coEvery { RootShell.exec(any()) } returns RootShell.ShellResult("", "", 0)
            coEvery { RestoreArchiveSafety.isArchiveSafe(any(), any(), any()) } returns true

            RestoreAppDataOps.restoreData(pkg, "0", dir, "tar", "zstd") shouldBe true
            RestoreAppDataOps.restoreObb(pkg, dir, "tar", "zstd") shouldBe true
            RestoreAppDataOps.restoreExternalData(pkg, dir, "tar", "zstd") shouldBe true

            for (archive in listOf(internal, external, obb)) {
                coVerify(exactly = 1) { RestoreArchiveSafety.isArchiveSafe(archive, any(), any()) }
                coVerify(exactly = 1) { RootShell.exec(match { it.contains(archive.absolutePath) }) }
            }
        } finally {
            unmockkObject(RestoreArchiveSafety, RootShell)
            dir.deleteRecursively()
        }
    }
})
