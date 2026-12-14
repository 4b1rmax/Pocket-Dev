package com.pocket.dev.ui

import android.content.Context
import androidx.annotation.StringRes

/**
 * Resolves strings in the default app language for code outside Compose
 * (ViewModel toasts, services, notifications, runtime status), where LocalContext isn't available.
 */
object AppStrings {
    fun context(context: Context): Context = context

    fun get(context: Context, @StringRes id: Int, vararg args: Any): String =
        context.getString(id, *args)
}
