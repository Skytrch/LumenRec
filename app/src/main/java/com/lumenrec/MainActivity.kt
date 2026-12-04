package com.lumenrec

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.lumenrec.data.SettingsStore
import com.lumenrec.recorder.Phase
import com.lumenrec.recorder.RecorderState
import com.lumenrec.recorder.ScreenRecorderService
import com.lumenrec.ui.LumenApp

class MainActivity : ComponentActivity() {
    companion object { const val ACTION_QUICK_START = "com.lumenrec.QUICK_START" }

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { launchProjection() }

    private val projLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) {
            startForegroundService(ScreenRecorderService.startIntent(this, r.resultCode, data))
            moveTaskToBack(true) // volta para o jogo/app que você quer gravar
        } else Toast.makeText(this, "Captura de tela não autorizada.", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SettingsStore.init(this)
        enableEdgeToEdge()
        setContent {
            LumenApp(
                onStart = ::requestStart,
                onPause = { startService(ScreenRecorderService.controlIntent(this, ScreenRecorderService.ACTION_PAUSE)) },
                onResume = { startService(ScreenRecorderService.controlIntent(this, ScreenRecorderService.ACTION_RESUME)) },
                onStop = { startService(ScreenRecorderService.controlIntent(this, ScreenRecorderService.ACTION_STOP)) },
            )
        }
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.action == ACTION_QUICK_START) {
            i.action = null
            if (RecorderState.ui.value.phase == Phase.IDLE) requestStart()
        }
    }

    private fun requestStart() {
        val need = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) launchProjection() else permLauncher.launch(need.toTypedArray())
    }

    private fun launchProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projLauncher.launch(mpm.createScreenCaptureIntent())
    }
}
