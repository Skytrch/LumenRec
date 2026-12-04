package com.lumenrec.recorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.lumenrec.MainActivity
import com.lumenrec.R

object Notifications {
    const val REC_ID = 1001
    const val FLOAT_ID = 1002
    private const val CH_REC = "rec"
    private const val CH_FLOAT = "float"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REC, "Gravação", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_FLOAT, "Botão flutuante", NotificationManager.IMPORTANCE_MIN))
    }

    private fun open(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(ctx: Context, label: String, act: String, code: Int): Notification.Action =
        Notification.Action.Builder(
            null, label,
            PendingIntent.getService(ctx, code, ScreenRecorderService.controlIntent(ctx, act), PendingIntent.FLAG_IMMUTABLE),
        ).build()

    fun recording(ctx: Context, text: String, paused: Boolean, showActions: Boolean = true): Notification {
        ensureChannels(ctx)
        val b = Notification.Builder(ctx, CH_REC)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle("Lumen Rec")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(open(ctx))
        if (showActions) {
            b.addAction(
                if (paused) action(ctx, "Continuar", ScreenRecorderService.ACTION_RESUME, 1)
                else action(ctx, "Pausar", ScreenRecorderService.ACTION_PAUSE, 2)
            )
            b.addAction(action(ctx, "Parar", ScreenRecorderService.ACTION_STOP, 3))
        }
        return b.build()
    }

    fun floating(ctx: Context): Notification {
        ensureChannels(ctx)
        return Notification.Builder(ctx, CH_FLOAT)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle("Botão flutuante ativo")
            .setContentIntent(open(ctx))
            .build()
    }
}
