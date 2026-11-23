package com.example.androidbackupgui.ui

import com.example.androidbackupgui.AppText
import com.example.androidbackupgui.AppText.Companion.text
import com.example.androidbackupgui.R
import com.example.androidbackupgui.backup.core.AppError

internal fun errorDetail(message: String?): AppText =
    if (message.isNullOrBlank()) text(R.string.error_unknown) else AppText.Raw(message)

internal fun AppError?.userDetail(): AppText = this?.displayText ?: errorDetail(this?.message)
