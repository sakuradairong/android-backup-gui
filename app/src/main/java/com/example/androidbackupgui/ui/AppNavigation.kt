package com.example.androidbackupgui.ui

import androidx.annotation.StringRes
import com.example.androidbackupgui.R

/** Navigation destinations */
enum class Screen(@StringRes val titleRes: Int) {
    BACKUP(R.string.title_backup),
    RESTORE(R.string.title_restore),
    CONFIG(R.string.title_settings),
    LOG(R.string.log_title),
}
