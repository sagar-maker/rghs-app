package com.rghs.rampurhat

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.net.HttpURLConnection
import java.net.URL

class MyFirebaseMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        val defaultTitle = getString(R.string.notification_default_title)
        val title = remoteMessage.notification?.title
            ?.takeIf { it.isNotBlank() }
            ?: remoteMessage.data["title"]?.takeIf { it.isNotBlank() }
            ?: defaultTitle
        val body = remoteMessage.notification?.body
            ?.takeIf { it.isNotBlank() }
            ?: remoteMessage.data["body"]?.takeIf { it.isNotBlank() }
            ?: remoteMessage.data["message"]?.takeIf { it.isNotBlank() }
            ?: ""
        val targetUrl = remoteMessage.data["url"]?.takeIf { it.isNotBlank() }
        val imageUrl = remoteMessage.notification?.imageUrl?.toString()
            ?: remoteMessage.data["image"]?.takeIf { it.isNotBlank() }

        val bigImage = if (!imageUrl.isNullOrBlank()) downloadBitmapSafely(imageUrl) else null
        showNotification(title, body, targetUrl, bigImage)

        // Notify active MainActivity so users inside the app also see a gentle banner
        val broadcast = Intent(AppConfig.ACTION_FOREGROUND_NOTICE).apply {
            setPackage(packageName)
            putExtra(AppConfig.EXTRA_NOTICE_TITLE, title)
            putExtra(AppConfig.EXTRA_NOTICE_BODY, body)
            if (!targetUrl.isNullOrBlank()) {
                putExtra(AppConfig.EXTRA_NOTICE_URL, targetUrl)
            }
        }
        sendBroadcast(broadcast)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Re-subscription to topic happens automatically on app start
    }

    private fun showNotification(
        title: String,
        body: String,
        targetUrl: String?,
        bigImage: Bitmap?
    ) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel(this, manager)

        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!targetUrl.isNullOrBlank()) {
                putExtra(AppConfig.EXTRA_NOTICE_URL, targetUrl)
            }
        }

        val notificationId = (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val accentColor = ContextCompat.getColor(this, R.color.rghs_navy)
        val builder = NotificationCompat.Builder(this, AppConfig.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notice)
            .setColor(accentColor)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (bigImage != null) {
            builder.setLargeIcon(bigImage)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(bigImage)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText(body)
                )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        manager.notify(notificationId, builder.build())
    }

    private fun downloadBitmapSafely(imageUrl: String): Bitmap? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(imageUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                doInput = true
                connect()
            }
            if (connection.responseCode in 200..299) {
                connection.inputStream.use { BitmapFactory.decodeStream(it) }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        fun ensureNotificationChannel(context: Context, manager: NotificationManager? = null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = manager
                    ?: (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                val channel = NotificationChannel(
                    AppConfig.NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                    enableLights(true)
                    lightColor = ContextCompat.getColor(context, R.color.rghs_navy)
                    enableVibration(true)
                    setShowBadge(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }
}
