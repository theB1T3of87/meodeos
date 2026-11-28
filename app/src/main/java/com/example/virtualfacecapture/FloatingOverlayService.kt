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
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.roundToInt

/**
 * Floating host for the app's existing GLSurfaceView.
 * This service deliberately reuses the current view/native renderer rather
 * than creating a second Cubism renderer or importing Fox Girl's SDK.
 */
class FloatingOverlayService : Service() {

    companion object {
        private const val TAG = "FloatingOverlay"
        private const val CHANNEL_ID = "live2d_overlay"
        private const val NOTIFICATION_ID = 871
        @Volatile var isRunning: Boolean = false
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
    private var overlayRoot: LinearLayout? = null
    private var avatarHost: FrameLayout? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var avatarView: android.opengl.GLSurfaceView? = null
    private var menuVisible = true
    private var avatarScale = 1.0f

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startAsForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!android.provider.Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Overlay permission is missing")
            stopSelf()
            return START_NOT_STICKY
        }
        if (overlayRoot == null) {
            if (!attachAvatar()) {
                Log.e(TAG, "No Live2D surface is available to move into the overlay")
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Live2D Vtuber Studio")
            .setContentText("Avatar flutuante ativo")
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
        avatarView = surface

        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(210, 28, 22, 42))
            elevation = dp(10).toFloat()
        }

        val header = TextView(this).apply {
            text = "✦ Live2D  •  arraste para mover"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setBackgroundColor(Color.rgb(91, 62, 125))
        }

        val host = FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
        }
        (surface.parent as? android.view.ViewGroup)?.removeView(surface)
        host.addView(
            surface,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
        }

        val smaller = Button(this).apply {
            text = "−"
            setOnClickListener { resizeAvatar(0.85f) }
        }
        val larger = Button(this).apply {
            text = "+"
            setOnClickListener { resizeAvatar(1.15f) }
        }
        val hide = Button(this).apply {
            text = "Ocultar menu"
            setOnClickListener {
                menuVisible = !menuVisible
                menu.visibility = if (menuVisible) View.VISIBLE else View.GONE
                text = if (menuVisible) "Ocultar menu" else "Menu"
            }
        }
        val close = Button(this).apply {
            text = "Fechar"
            setOnClickListener { stopSelf() }
        }
        menu.addView(smaller)
        menu.addView(larger)
        menu.addView(hide)
        menu.addView(close)

        root.addView(header, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42)
        ))
        root.addView(host, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(270)
        ))
        root.addView(menu, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(58)
        ))

        val params = WindowManager.LayoutParams(
            dp(280),
            dp(370),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(120)
        }

        header.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchX = event.rawX
                        touchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - touchX).toInt()
                        params.y = startY + (event.rawY - touchY).toInt()
                        windowManager.updateViewLayout(root, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> return true
                }
                return false
            }
        })

        return try {
            windowManager.addView(root, params)
            overlayRoot = root
            avatarHost = host
            windowParams = params
            isRunning = true
            true
        } catch (error: Exception) {
            Log.e(TAG, "Unable to add floating window", error)
            (surface.parent as? android.view.ViewGroup)?.removeView(surface)
            Live2DViewRegistry.restoreToActivity()
            false
        }
    }

    private fun resizeAvatar(factor: Float) {
        val host = avatarHost ?: return
        val params = windowParams ?: return
        val density = resources.displayMetrics.density
        avatarScale = (avatarScale * factor).coerceIn(0.65f, 1.6f)
        params.width = (280 * density * avatarScale).roundToInt()
        params.height = (370 * density * avatarScale).roundToInt()
        val root = overlayRoot ?: return
        windowManager.updateViewLayout(root, params)
        host.scaleX = avatarScale
        host.scaleY = avatarScale
        host.requestLayout()
    }

    override fun onDestroy() {
        overlayRoot?.let { root ->
            try {
                windowManager.removeView(root)
            } catch (error: Exception) {
                Log.w(TAG, "Overlay window was already detached", error)
            }
        }
        avatarView?.let { view ->
            (view.parent as? android.view.ViewGroup)?.removeView(view)
        }
        Live2DViewRegistry.restoreToActivity()
        overlayRoot = null
        avatarHost = null
        avatarView = null
        windowParams = null
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Avatar flutuante",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
