package com.example.androidbackupgui

import android.content.res.Resources
import androidx.annotation.StringRes

/** Keeps app messages in state until the UI or notification needs to display them. */
sealed interface AppText {
    fun resolve(resources: Resources): String

    data class Raw(val value: String) : AppText {
        override fun resolve(resources: Resources): String = value
    }

    data class Resource(@StringRes val id: Int, val args: List<Any>) : AppText {
        override fun resolve(resources: Resources): String =
            if (args.isEmpty()) {
                resources.getString(id)
            } else {
                resources.getString(id, *args.map { if (it is AppText) it.resolve(resources) else it }.toTypedArray())
            }
    }

    data class Lines(val parts: List<AppText>) : AppText {
        override fun resolve(resources: Resources): String =
            parts.joinToString("\n") { it.resolve(resources) }
    }

    companion object {
        val Empty: AppText = Raw("")

        fun text(@StringRes id: Int, vararg args: Any): AppText = Resource(id, args.toList())

        fun lines(vararg parts: AppText): AppText = Lines(parts.toList())
    }
}
