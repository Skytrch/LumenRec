package com.lumenrec.recorder

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import com.lumenrec.MainActivity
import com.lumenrec.R
import com.lumenrec.data.SettingsStore
import com.lumenrec.ui.Accents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Botão flutuante com o mascote. Toque: iniciar / pausar / continuar. Segurar: parar. Arraste para mover.
 * Observação: o botão faz parte da tela, então aparece na gravação (fica semitransparente enquanto grava).
 */
class FloatingButtonService : Service() {
    companion object {
        fun sync(ctx: Context) {
            val s = SettingsStore.get()
            if (s.floatingButton && Settings.canDrawOverlays(ctx))
                ctx.startForegroundService(Intent(ctx, FloatingButtonService::class.java))
            else ctx.stopService(Intent(ctx, FloatingButtonService::class.java))
        }
    }

    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collecting = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Notifications.floating(this)
        if (Build.VERSION.SDK_INT >= 34) startForeground(Notifications.FLOAT_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(Notifications.FLOAT_ID, n)
        wm = getSystemService(WindowManager::class.java)
        buildView()
        return START_NOT_STICKY
    }

    private fun buildView() {
        root?.let { runCatching { wm.removeView(it) } }
        val s = SettingsStore.get()
        val d = resources.displayMetrics.density
        val size = (s.floatSizeDp * d).toInt()
        val accent = Accents[s.accent.coerceIn(0, Accents.lastIndex)].first.toArgb()

        val img = ImageView(this).apply {
            setImageResource(R.drawable.mascot_avatar)
            layoutParams = LinearLayout.LayoutParams(size, size)
            elevation = 8 * d
        }
        val label = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 11f; setPadding((8 * d).toInt(), (2 * d).toInt(), (8 * d).toInt(), (2 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(0xCC140C22.toInt()); setStroke((1 * d).toInt(), accent) }
            visibility = View.GONE
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(img); addView(label)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = (200 * d).toInt() }

        var ix = 0; var iy = 0
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean { ix = lp.x; iy = lp.y; return true }
            override fun onSingleTapUp(e: MotionEvent): Boolean { onTap(); return true }
            override fun onLongPress(e: MotionEvent) { if (RecorderState.ui.value.phase != Phase.IDLE) startService(ScreenRecorderService.controlIntent(this@FloatingButtonService, ScreenRecorderService.ACTION_STOP)) }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (e1 == null) return false
                lp.x = ix + (e2.rawX - e1.rawX).toInt(); lp.y = iy + (e2.rawY - e1.rawY).toInt()
                runCatching { wm.updateViewLayout(box, lp) }
                return true
            }
        })
        box.setOnTouchListener { _, ev -> gd.onTouchEvent(ev) }
        wm.addView(box, lp)
        root = box

        if (!collecting) {
            collecting = true
            scope.launch {
                RecorderState.ui.collect { u ->
                    val l = root?.getChildAt(1) as? TextView ?: return@collect
                    val t = "%02d:%02d".format(u.elapsedMs / 60000, u.elapsedMs / 1000 % 60)
                    when (u.phase) {
                        Phase.IDLE -> { l.visibility = View.GONE; root?.alpha = 1f }
                        Phase.COUNTDOWN -> { l.visibility = View.VISIBLE; l.text = "${u.countdown}"; root?.alpha = 1f }
                        Phase.RECORDING -> { l.visibility = View.VISIBLE; l.text = "● $t · ${u.fps}fps"; root?.alpha = 0.45f }
                        Phase.PAUSED -> { l.visibility = View.VISIBLE; l.text = "❚❚ $t"; root?.alpha = 0.6f }
                    }
                }
            }
        }
    }

    private fun onTap() {
        when (RecorderState.ui.value.phase) {
            Phase.IDLE -> startActivity(
                Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_QUICK_START)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            Phase.RECORDING -> startService(ScreenRecorderService.controlIntent(this, ScreenRecorderService.ACTION_PAUSE))
            Phase.PAUSED -> startService(ScreenRecorderService.controlIntent(this, ScreenRecorderService.ACTION_RESUME))
            Phase.COUNTDOWN -> startService(ScreenRecorderService.controlIntent(this, ScreenRecorderService.ACTION_STOP))
        }
    }

    override fun onDestroy() {
        scope.cancel()
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        super.onDestroy()
    }
}
