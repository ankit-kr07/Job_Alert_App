package com.personal.jobalert

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object Notifier {
    private const val CH = "jobs"
    private val fmt = DateTimeFormatter.ofPattern("dd MMM yyyy")

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Job alerts", NotificationManager.IMPORTANCE_HIGH))
    }

    private fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun pi(ctx: Context, code: Int, url: String?): PendingIntent {
        val i = if (url != null) Intent(Intent.ACTION_VIEW, Uri.parse(url)) else Intent(ctx, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun show(ctx: Context, j: Job, reason: String) {
        if (!canPost(ctx)) return
        val base = j.id.hashCode()
        val last = j.lastDate?.let { LocalDate.parse(it).format(fmt) } ?: "not found"
        val feeText = j.fee + (j.feeNote?.let { " ($it)" } ?: "")
        val b = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(reason)
            .setContentText(j.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${j.title}\nLast date: $last\nFee: $feeText"))
            .setContentIntent(pi(ctx, base, null))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        j.applyUrl?.let { b.addAction(0, "Apply", pi(ctx, base + 1, it)) }
        j.notificationUrl?.let { b.addAction(0, "Notification", pi(ctx, base + 2, it)) }
        j.articleUrl?.let { b.addAction(0, "Details", pi(ctx, base + 3, it)) }
        try { NotificationManagerCompat.from(ctx).notify(base, b.build()) } catch (_: SecurityException) {}
    }

    fun simple(ctx: Context, id: Int, title: String, text: String) {
        if (!canPost(ctx)) return
        val b = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setContentIntent(pi(ctx, id, null)).setAutoCancel(true)
        try { NotificationManagerCompat.from(ctx).notify(id, b.build()) } catch (_: SecurityException) {}
    }
}
