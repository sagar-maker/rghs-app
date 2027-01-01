package com.rghs.rampurhat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import java.util.Locale

object UrlRouter {

    fun openExternal(context: Context, uri: Uri, userAgent: String? = null) {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: run {
            Toast.makeText(context, R.string.invalid_link, Toast.LENGTH_SHORT).show()
            return
        }

        // Intercept explicit download links (e.g., Google Drive ID card / notice downloads)
        if ((scheme == "http" || scheme == "https") && AppConfig.isDownloadUrl(uri)) {
            DownloadHelper.enqueueDownload(context, uri.toString(), userAgent)
            return
        }

        when {
            scheme == "tel" -> {
                launchIntent(
                    context,
                    Intent(Intent.ACTION_DIAL, uri),
                    R.string.no_dialer_app
                )
            }

            scheme == "mailto" -> {
                launchIntent(
                    context,
                    Intent(Intent.ACTION_SENDTO, uri),
                    R.string.no_email_app
                )
            }

            scheme == "sms" || scheme == "smsto" -> {
                launchIntent(
                    context,
                    Intent(Intent.ACTION_SENDTO, uri),
                    R.string.no_app_for_link
                )
            }

            AppConfig.isPaymentScheme(scheme) || scheme == "whatsapp" -> {
                launchIntent(
                    context,
                    Intent(Intent.ACTION_VIEW, uri),
                    R.string.no_app_for_link
                )
            }

            scheme == "intent" -> handleAndroidIntentUri(context, uri)

            scheme == "http" || scheme == "https" -> openWebLinkSmart(context, uri)

            else -> {
                launchIntent(
                    context,
                    Intent(Intent.ACTION_VIEW, uri),
                    R.string.no_app_for_link
                )
            }
        }
    }

    private fun openWebLinkSmart(context: Context, uri: Uri) {
        val host = uri.host?.lowercase(Locale.ROOT) ?: ""

        // Prefer native apps for Google Maps, WhatsApp, Facebook, Telegram if installed
        if (host.contains("maps.app.goo.gl") ||
            host.contains("maps.google.") ||
            host == "wa.me" ||
            host.contains("api.whatsapp.com") ||
            host == "t.me" ||
            host.contains("telegram.me")
        ) {
            val appIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(appIntent)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall through to Chrome Custom Tabs
            }
        }

        openInCustomTab(context, uri)
    }

    fun openInCustomTab(context: Context, uri: Uri) {
        try {
            val colorParams = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(ContextCompat.getColor(context, R.color.rghs_navy))
                .setNavigationBarColor(ContextCompat.getColor(context, R.color.rghs_surface))
                .build()

            val customTabsIntent = CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(colorParams)
                .setShowTitle(true)
                .setShareState(CustomTabsIntent.SHARE_STATE_ON)
                .setStartAnimations(context, android.R.anim.fade_in, android.R.anim.fade_out)
                .setExitAnimations(context, android.R.anim.fade_in, android.R.anim.fade_out)
                .build()

            customTabsIntent.launchUrl(context, uri)
        } catch (_: Exception) {
            launchIntent(
                context,
                Intent(Intent.ACTION_VIEW, uri),
                R.string.no_app_for_link
            )
        }
    }

    private fun handleAndroidIntentUri(context: Context, uri: Uri) {
        try {
            val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                val fallback = intent.getStringExtra("browser_fallback_url")
                if (!fallback.isNullOrBlank()) {
                    openInCustomTab(context, Uri.parse(fallback))
                } else {
                    Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
                }
            }
        } catch (_: Exception) {
            Toast.makeText(context, R.string.invalid_link, Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchIntent(context: Context, intent: Intent, errorResId: Int) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, errorResId, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, R.string.no_app_for_link, Toast.LENGTH_SHORT).show()
        }
    }
}
