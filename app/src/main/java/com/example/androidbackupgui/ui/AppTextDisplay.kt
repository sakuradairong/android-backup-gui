package com.example.androidbackupgui.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.example.androidbackupgui.AppText

@Composable
internal fun AppText.asString(): String {
    // Read the configuration so Compose updates resource text when the locale changes.
    LocalConfiguration.current
    return resolve(LocalContext.current.resources)
}
