package com.pocket.dev.freellmapi

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pocket.dev.MainActivity
import com.pocket.dev.R
import com.pocket.dev.runtime.RuntimeInstaller
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Foreground service that runs the stock FreeLLMAPI server inside the Pocket
 * Dev Ubuntu sandbox on 127.0.0.1:3001. Starts automatically when the user
 * has enabled the gateway (dashboard toggle or an active FreeLLMAPI profile);
 * the process binds loopback only, so the LAN can never reach it.
 */
class FreeLlmService : Service() {
    private val serviceJob = SupervisorJob()
    private val scope = CoroutineScope(serviceJob + Dispatchers.IO)
    private var serverJob: Job? = null
    private var process: Process? = null

    @Volatile private var stoppedByUser = false

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stoppedByUser = true
            process?.destroy()
            serverJob?.cancel(CancellationException("Stopped by user"))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification("Starting FreeLLMAPI gateway…"))
        if (serverJob?.isActive != true) {
            stoppedByUser = false
            serverJob = scope.launch { runServerLoop() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stoppedByUser = true
        process?.destroy()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun runServerLoop() {
        val manager = FreeLlmServerManager(applicationContext)
        val installer = RuntimeInstaller(applicationContext)
        var restarts = 0
        while (!stoppedByUser) {
            try {
                if (!manager.isServerInstalled()) {
                    updateNotification("Downloading FreeLLMAPI gateway…")
                    manager.ensureInstalled { _, _ -> }
                }
                if (!installer.isInstalled()) {
                    // Sandbox not set up yet (Node missing): stay foreground and
                    // retry shortly; first-run setup installs Node/Git in-place.
                    delay(5_000)
                    continue
                }
                val installed = installer.installedRuntime()
                val workspace = File(filesDir, "freellmapi-workspace").apply { mkdirs() }
                val logFile = File(cacheDir, "freellmapi-server.log")
                updateNotification("FreeLLMAPI gateway running · 127.0.0.1:${FreeLlmServerManager.PORT}")
                process = installer.process(
                    proot = installed.proot,
                    rootfs = installed.rootfs,
                    workspace = workspace,
                    environment = manager.serverEnvironment(),
                    guestCommand = listOf("/usr/bin/env", "node", "/opt/freellmapi/server.mjs"),
                    outputFile = logFile,
                )
                val serverProcess = process ?: continue
                val healthy = manager.awaitHealthy()
                if (healthy) {
                    manager.pruneExtraKeylessOnce()
                }
                withContext(Dispatchers.IO) { serverProcess.waitFor() }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.w(TAG, "FreeLLMAPI gateway error: ${error.message}")
            } finally {
                process?.destroy()
                process = null
            }
            if (stoppedByUser) break
            restarts++
            if (restarts > MAX_RESTARTS) {
                updateNotification("FreeLLMAPI gateway stopped (restart limit)")
                break
            }
            delay(3_000)
        }
        if (!stoppedByUser) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
    }

    private fun notification(text: String) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("FreeLLMAPI gateway")
        .setContentText(text)
        .setOngoing(true)
        .setContentIntent(openAppIntent())
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            this,
            301,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val ACTION_START = "com.pocket.dev.freellmapi.START"
        const val ACTION_STOP = "com.pocket.dev.freellmapi.STOP"
        private const val TAG = "FreeLlmService"
        private const val CHANNEL_ID = "freellmapi_gateway"
        private const val NOTIFICATION_ID = 61
        private const val MAX_RESTARTS = 5

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, FreeLlmService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, FreeLlmService::class.java).setAction(ACTION_STOP))
        }

        fun startIfEnabled(context: Context) {
            if (FreeLlmServerManager(context).isEnabled()) start(context)
        }

        fun ensureNotificationChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "FreeLLMAPI gateway",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = "Local FreeLLMAPI gateway running inside the sandbox" },
            )
        }
    }
}
