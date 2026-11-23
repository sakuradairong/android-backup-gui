package com.example.androidbackupgui.backup.restic

import com.example.androidbackupgui.AppText

data class ResticTransferProgress(val message: AppText, val fraction: Float? = null)
