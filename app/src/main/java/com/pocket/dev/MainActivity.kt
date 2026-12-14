package com.pocket.dev

import android.content.Context
import android.os.Bundle
import android.content.ComponentCallbacks2
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pocket.dev.ui.AppStrings
import com.pocket.dev.ui.MainViewModel
import com.pocket.dev.ui.PocketDevApp
import com.pocket.dev.ui.RecoveryScreen
import com.pocket.dev.ui.theme.AppThemeMode
import com.pocket.dev.ui.theme.PocketTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val mainViewModel: MainViewModel by viewModels()
    private var inRecovery = false

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashGuard.install(this)
        if (savedInstanceState == null) CrashGuard.onLaunch(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (CrashGuard.shouldShowRecovery(this)) {
            inRecovery = true
            setContent {
                PocketTheme(themeMode = AppThemeMode.DARK) {
                    RecoveryScreen(onTryAgain = {
                        CrashGuard.markHealthy(this)
                        inRecovery = false
                        recreate()
                    })
                }
            }
            return
        }
        setContent {
            LaunchedEffect(Unit) {
                delay(CrashGuard.HEALTHY_AFTER_MILLIS)
                CrashGuard.markHealthy(this@MainActivity)
            }
            val vm = mainViewModel
            val state by vm.state.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalActivityResultRegistryOwner provides this,
            ) {
                PocketTheme(themeMode = state.themeMode) {
                    PocketDevApp(vm)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!inRecovery && level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            mainViewModel.releaseMemoryCaches()
        }
    }
}
