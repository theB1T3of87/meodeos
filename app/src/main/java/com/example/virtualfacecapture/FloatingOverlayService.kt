package com.example.virtualfacecapture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat

/**
 * Full-screen, transparent, touch-through host for the existing Live2D surface.
 * The avatar is the only visible content: no frame, toolbar, buttons or backdrop.
 */
class FloatingOverlayService : Service() {

    companion object {
        private const val TAG = "Live2DTransparentOverlay"
        private const val CHANNEL_ID = "live2d_overlay"
        private const val NOTIFICATION_ID = 871

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: android.content.Context) {
            val intent = Intent(context, FloatingOverlayService::class.java)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: android.content.Context) {
            context.stopService(Intent(context, FloatingOverlayService::class.java))
        }
    }

    private lateinit var windowManager: WindowManager
    private var overlayRoot: FrameLayout? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // SAFETY GUARD: moving the Activity GLSurfaceView into this window destroys
        // its EGL surface and can leave the native Cubism renderer blank. Do not attach.
        Log.w(TAG, "Overlay disabled pending independent renderer and verified touch pass-through")
        stopSelf()
        return START_NOT_STICKY

        /*
        if (!android.provider.Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission is missing")
            stopSelf()
            return START_NOT_STICKY
        }

        if (overlayRoot == null && !attachAvatar()) {
            Log.e(TAG, "No Live2D surface is available")
            stopSelf()
            return START_NOT_STICKY
        }

        return START_STICKY
        */
    }

    private fun startAsForeground() {
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Live2D Vtuber Studio")
            .setContentText("Avatar transparente ativo sobre outros aplicativos")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachAvatar(): Boolean {
        val surface = Live2DViewRegistry.moveToOverlay() ?: return false
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            clipChildren = false
            clipToPadding = false
            addView(
                surface,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER
                )
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            // Android 12+ limits pass-through touches from untrusted overlays
            // to windows with <= 0.8 combined obscuring opacity.
            alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.8f else 1.0f
        }

        return try {
            windowManager.addView(root, params)
            overlayRoot = root
            isRunning = true
            Log.i(TAG, "Transparent full-screen avatar overlay attached")
            true
        } catch (error: Exception) {
            Log.e(TAG, "Unable to add transparent overlay window", error)
            (surface.parent as? ViewGroup)?.removeView(surface)
            Live2DViewRegistry.restoreToActivity()
            false
        }
    }

    override fun onDestroy() {
        overlayRoot?.let { root ->
            try {
                windowManager.removeView(root)
            } catch (error: Exception) {
                Log.w(TAG, "Overlay window was already detached", error)
            }
        }
        overlayRoot = null
        Live2DViewRegistry.restoreToActivity()
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Overlay transparente",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
