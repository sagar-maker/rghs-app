package com.rghs.rampurhat

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

object DownloadHelper {

    fun enqueueDownload(
        context: Context,
        url: String,
        userAgent: String? = null,
        contentDisposition: String? = null,
        mimeType: String? = null
    ) {
        if (url.startsWith("data:", ignoreCase = true)) {
            saveDataUrl(context, url, mimeType)
            return
        }

        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            Toast.makeText(context, R.string.invalid_link, Toast.LENGTH_SHORT).show()
            return
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val resolvedMime = resolveMimeType(url, mimeType)
            var fileName = guessSafeFileName(url, contentDisposition, resolvedMime)

            val request = DownloadManager.Request(uri).apply {
                setTitle(fileName)
                setDescription(context.getString(R.string.school_name_bn))
                if (!resolvedMime.isNullOrBlank()) {
                    setMimeType(resolvedMime)
                }
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)

                // Forward cookies & UA so Google Drive / authenticated assets succeed
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookies)
                }
                if (!userAgent.isNullOrBlank()) {
                    addRequestHeader("User-Agent", userAgent)
                }

                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "RGHS/$fileName"
                )
            }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)

            val msg = "${context.getString(R.string.download_started)} $fileName"
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun saveDataUrl(context: Context, dataUrl: String, fallbackMime: String? = null) {
        try {
            val commaIndex = dataUrl.indexOf(',')
            if (commaIndex == -1) {
                Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
                return
            }
            val header = dataUrl.substring(5, commaIndex)
            val base64Part = dataUrl.substring(commaIndex + 1)
            val detectedMime = header.substringBefore(';').ifBlank { fallbackMime ?: "image/jpeg" }
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(detectedMime) ?: "jpg"
            val fileName = "RGHS_${System.currentTimeMillis()}.$ext"
            val bytes = Base64.decode(base64Part, Base64.DEFAULT)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, detectedMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/RGHS")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (itemUri != null) {
                    resolver.openOutputStream(itemUri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(itemUri, values, null, null)
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "RGHS"
                )
                if (!dir.exists()) dir.mkdirs()
                FileOutputStream(File(dir, fileName)).use { it.write(bytes) }
            }

            Toast.makeText(
                context,
                "${context.getString(R.string.download_started)} $fileName",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveMimeType(url: String, mimeType: String?): String? {
        if (!mimeType.isNullOrBlank() && mimeType != "application/octet-stream") {
            return mimeType
        }
        val ext = MimeTypeMap.getFileExtensionFromUrl(url)?.lowercase(Locale.ROOT)
        return if (!ext.isNullOrBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: mimeType
        } else {
            mimeType
        }
    }

    private fun guessSafeFileName(
        url: String,
        contentDisposition: String?,
        mimeType: String?
    ): String {
        val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
            .replace(Regex("[^a-zA-Z0-9._\\-() ]"), "_")
            .trim()

        if (guessed.isBlank() || guessed.equals("download", ignoreCase = true) ||
            guessed.equals("download.bin", ignoreCase = true)
        ) {
            val ext = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "pdf"
            return "RGHS_File_${System.currentTimeMillis()}.$ext"
        }
        return guessed
    }
}
