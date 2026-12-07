package com.example.happywifehappylifeapp.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.happywifehappylifeapp.MainActivity
import com.example.happywifehappylifeapp.data.model.GeneratedMessage
import java.io.File

object NotificationHelper {

    const val CHANNEL_ID = "sweet_message_schedules"
    const val EXTRA_MESSAGE_ID = "extra_message_id"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Scheduled Sweet Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications when your scheduled custom message for your partner is ready or sent."
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showScheduledMessageNotification(
        context: Context,
        title: String,
        message: GeneratedMessage,
        wasAutoSent: Boolean
    ) {
        ensureChannel(context)

        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_MESSAGE_ID, message.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            message.id.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val header = if (wasAutoSent) {
            "Sent to ${message.recipientName} · $title"
        } else {
            "Ready for ${message.recipientName} · $title"
        }

        val bitmap = message.attachedPhotoUri?.let { loadThumbnailBitmap(context, it) }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(header)
            .setContentText(message.body)
            .setSubText(message.contextReason)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (bitmap != null) {
            builder.setLargeIcon(bitmap)
            builder.setStyle(
                NotificationCompat.BigPictureStyle()
                    .bigPicture(bitmap)
                    .setSummaryText(message.body)
            )
        } else {
            builder.setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("${message.body}\n\nContext: ${message.contextReason}")
            )
        }

        try {
            NotificationManagerCompat.from(context).notify(message.id.hashCode(), builder.build())
        } catch (_: SecurityException) {
            // Ignored if permission was revoked concurrently
        }
    }

    private fun loadThumbnailBitmap(context: Context, uriString: String): Bitmap? {
        return try {
            val uri = Uri.parse(uriString)
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            when (uri.scheme?.lowercase()) {
                "file" -> {
                    val file = File(uri.path ?: return null)
                    if (file.exists()) BitmapFactory.decodeFile(file.absolutePath, options) else null
                }
                "content" -> {
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, options)
                    }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
