package com.rghs.rampurhat

import android.net.Uri
import java.util.Locale

object AppConfig {
    const val APP_URL =
        "https://script.google.com/macros/s/AKfycbx3GBJSYiZhbnUPZzftFGQYXj50AEC6-dQodXdcT2UWb0xJhu5BCUk6R4gKpJ4I26nz9w/exec"

    const val USER_AGENT_MARKER = "RGHSApp"

    const val FCM_TOPIC_NOTICES = "notices"
    const val NOTIFICATION_CHANNEL_ID = "rghs_notifications"
    const val ACTION_FOREGROUND_NOTICE = "com.rghs.rampurhat.ACTION_FOREGROUND_NOTICE"
    const val ACTION_REFRESH = "com.rghs.rampurhat.ACTION_REFRESH"
    const val EXTRA_NOTICE_URL = "notice_url"
    const val EXTRA_NOTICE_TITLE = "notice_title"
    const val EXTRA_NOTICE_BODY = "notice_body"

    const val SCHOOL_HELPLINE = "7908092683"
    const val SCHOOL_EMAIL = "rampurhatgirlshighschool@gmail.com"
    const val SCHOOL_MAPS_URL = "https://maps.app.goo.gl/E2kpgMUwPXXpMBm7A"
    const val SCHOOL_FACEBOOK_URL = "https://www.facebook.com/rampurhatgirlshighschool"
    const val SCHOOL_TELEGRAM_URL = "https://t.me/rghsnotice"

    private val INTERNAL_EXACT_HOSTS = setOf(
        "script.google.com",
        "script.googleusercontent.com",
        "checkout.razorpay.com",
        "api.razorpay.com"
    )

    private val INTERNAL_HOST_SUFFIXES = listOf(
        "-script.googleusercontent.com",
        ".razorpay.com"
    )

    private val DOWNLOAD_EXTENSIONS = listOf(
        ".pdf", ".jpg", ".jpeg", ".png", ".webp", ".gif",
        ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
        ".zip", ".rar", ".apk", ".csv", ".txt"
    )

    private val PAYMENT_SCHEMES = setOf(
        "upi", "tez", "phonepe", "paytmmp", "bhim", "credpay", "mobikwik", "freecharge"
    )

    fun isPaymentScheme(scheme: String?): Boolean {
        return scheme != null && PAYMENT_SCHEMES.contains(scheme.lowercase(Locale.ROOT))
    }

    fun isInternalAppUrl(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme == "about" || scheme == "javascript" || scheme == "data" || scheme == "blob") {
            return true
        }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        if (host in INTERNAL_EXACT_HOSTS) return true
        return INTERNAL_HOST_SUFFIXES.any { host.endsWith(it) }
    }

    fun isDownloadUrl(uri: Uri): Boolean {
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        val path = uri.path?.lowercase(Locale.ROOT) ?: ""
        val exportParam = uri.getQueryParameter("export")?.lowercase(Locale.ROOT)

        // Google Drive explicit download links used by RGHS ID Card & Notice Lightbox
        if (host == "drive.usercontent.google.com" && path.contains("/download")) {
            return true
        }
        if ((host == "drive.google.com" || host == "docs.google.com") && exportParam == "download") {
            return true
        }
        if (host == "github.com" && path.contains("/releases/") && path.endsWith(".apk")) {
            return true
        }
        return DOWNLOAD_EXTENSIONS.any { path.endsWith(it) } &&
            !host.contains("googleusercontent.com") &&
            !host.contains("script.google.com")
    }
}
