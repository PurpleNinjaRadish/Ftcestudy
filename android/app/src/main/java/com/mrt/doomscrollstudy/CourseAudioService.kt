package com.mrt.doomscrollstudy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * Keeps the course browser's audio going while the phone is locked or another app is open.
 * The course page keeps playing in CourseActivity's WebView; this foreground service only tells Android
 * that media is playing, so the app isn't frozen or closed. Its notification reopens the course or stops it.
 */
class CourseAudioService : Service() {
    companion object {
        private const val CHANNEL = "course_audio"
        private const val ID = 4107

        fun start(c: Context) {
            try {
                val i = Intent(c, CourseAudioService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) c.startForegroundService(i) else c.startService(i)
            } catch (_: Exception) {}   // e.g. Android refused a background start: audio may stop, nothing else breaks
        }
        fun stop(c: Context) { try { c.stopService(Intent(c, CourseAudioService::class.java)) } catch (_: Exception) {} }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Course audio", NotificationManager.IMPORTANCE_LOW)
                .apply { description = "Shows while the course keeps playing with the screen locked" })
        }
        val flagsPi = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(this, 1, Intent(this, CourseActivity::class.java), flagsPi)
        val stop = PendingIntent.getActivity(this, 2,
            Intent(this, CourseActivity::class.java).putExtra(CourseActivity.EXTRA_STOP_AUDIO, true), flagsPi)
        val b = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        val n = b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Course is playing")
            .setContentText("Tap to go back to the course")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause), "Stop", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(ID, n)
        return START_NOT_STICKY
    }
}
