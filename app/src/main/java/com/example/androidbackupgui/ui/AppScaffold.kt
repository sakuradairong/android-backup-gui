package com.example.androidbackupgui.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.androidbackupgui.R

private val navItems = listOf(
    NavItem(Screen.BACKUP, Icons.Filled.Cloud, R.string.nav_backup),
    NavItem(Screen.RESTORE, Icons.Filled.Restore, R.string.nav_restore),
    NavItem(Screen.LOG, Icons.Filled.Description, R.string.nav_log),
    NavItem(Screen.CONFIG, Icons.Filled.Settings, R.string.nav_config),
)

private data class NavItem(
    val screen: Screen,
    val icon: ImageVector,
    @StringRes val labelRes: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold() {
    var currentScreen by rememberSaveable { mutableStateOf(Screen.CONFIG) }
    val snackbarHostState = remember { SnackbarHostState() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(currentScreen.titleRes)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                )
            )
        },
        bottomBar = {
            NavigationBar {
                navItems.forEach { item ->
                    val label = stringResource(item.labelRes)
                    NavigationBarItem(
                        selected = currentScreen == item.screen,
                        onClick = { currentScreen = item.screen },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(label) },
                    )
                }
            }
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier.padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            when (currentScreen) {
                Screen.BACKUP -> BackupScreen()
                Screen.RESTORE -> RestoreScreen()
                Screen.LOG -> LogScreen()
                Screen.CONFIG -> ConfigScreen(snackbarHostState = snackbarHostState)
            }
        }
    }
}
