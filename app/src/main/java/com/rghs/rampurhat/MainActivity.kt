package com.rghs.rampurhat

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.messaging.FirebaseMessaging
import com.rghs.rampurhat.databinding.ActivityMainBinding
import com.rghs.rampurhat.databinding.BottomSheetQuickMenuBinding
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val mainHandler = Handler(Looper.getMainLooper())

    private var webView: WebView? = null
    private var activePrintWebView: WebView? = null
    private var appUserAgent: String = ""
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var lastBackPressedTime = 0L

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private var splashDismissed = false
    private var hasMainFrameError = false
    private var noticesTopicSubscribed = false
    private var pendingDownload: PendingDownload? = null

    private data class PendingDownload(
        val url: String,
        val userAgent: String?,
        val contentDisposition: String?,
        val mimeType: String?
    )

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            mainHandler.post {
                if (!noticesTopicSubscribed) {
                    subscribeToNoticesTopic()
                }
                if (hasMainFrameError) {
                    reloadAppPage(forceHome = false)
                }
            }
        }
    }

    private val foregroundNoticeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val title = intent?.getStringExtra(AppConfig.EXTRA_NOTICE_TITLE).orEmpty()
            val body = intent?.getStringExtra(AppConfig.EXTRA_NOTICE_BODY).orEmpty()
            val targetUrl = intent?.getStringExtra(AppConfig.EXTRA_NOTICE_URL)
            val text = if (body.isNotBlank()) "$title — $body" else title
            if (text.isNotBlank()) {
                Snackbar.make(binding.rootContainer, text, Snackbar.LENGTH_LONG)
                    .setBackgroundTint(ContextCompat.getColor(this@MainActivity, R.color.rghs_navy))
                    .setTextColor(ContextCompat.getColor(this@MainActivity, android.R.color.white))
                    .setActionTextColor(ContextCompat.getColor(this@MainActivity, R.color.rghs_amber))
                    .setAction("দেখুন") {
                        if (!targetUrl.isNullOrBlank()) {
                            handleDeepLinkUrl(targetUrl)
                        } else {
                            reloadAppPage(forceHome = false)
                        }
                    }
                    .show()
            }
        }
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(this, R.string.notif_permission_hint, Toast.LENGTH_LONG).show()
            }
        }

    private val storagePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val dl = pendingDownload
            pendingDownload = null
            if (granted && dl != null) {
                DownloadHelper.enqueueDownload(
                    this,
                    dl.url,
                    dl.userAgent,
                    dl.contentDisposition,
                    dl.mimeType
                )
            } else if (!granted) {
                Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
            }
        }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = filePathCallback ?: return@registerForActivityResult
            var results: Array<Uri>? = null

            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                when {
                    data?.clipData != null -> {
                        val count = data.clipData!!.itemCount
                        val list = ArrayList<Uri>(count)
                        for (i in 0 until count) {
                            list.add(data.clipData!!.getItemAt(i).uri)
                        }
                        results = list.toTypedArray()
                    }

                    data?.data != null -> {
                        results = arrayOf(data.data!!)
                    }

                    data?.dataString != null -> {
                        results = arrayOf(Uri.parse(data.dataString))
                    }

                    cameraPhotoUri != null -> {
                        results = arrayOf(cameraPhotoUri!!)
                    }
                }
            }

            callback.onReceiveValue(results)
            filePathCallback = null
            cameraPhotoUri = null
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()
        MyFirebaseMessagingService.ensureNotificationChannel(this)
        askNotificationPermissionIfNeeded()
        subscribeToNoticesTopic()
        registerNetworkMonitor()
        setupBackNavigation()
        setupErrorScreenActions()
        setupQuickMenuFab()
        setupWebView()
        scheduleSplashSafetyTimeout()

        val initialUrl = extractDeepLinkUrl(intent) ?: AppConfig.APP_URL
        if (isNetworkAvailable()) {
            webView?.loadUrl(initialUrl)
        } else {
            showOfflineError(isOffline = true)
            dismissSplashOverlay()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        if (intent.action == AppConfig.ACTION_REFRESH) {
            reloadAppPage(forceHome = false)
            return
        }

        val url = extractDeepLinkUrl(intent)
        if (!url.isNullOrBlank()) {
            handleDeepLinkUrl(url)
        }
    }

    private fun extractDeepLinkUrl(intent: Intent?): String? {
        return intent?.getStringExtra(AppConfig.EXTRA_NOTICE_URL)
            ?.takeIf { it.isNotBlank() }
    }

    private fun handleDeepLinkUrl(url: String) {
        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            return
        }
        if (AppConfig.isInternalAppUrl(uri)) {
            hasMainFrameError = false
            binding.errorLayout.visibility = View.GONE
            binding.webViewContainer.visibility = View.VISIBLE
            webView?.loadUrl(url)
        } else {
            UrlRouter.openExternal(this, uri, appUserAgent)
        }
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.rootContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.updatePadding(
                left = insets.left,
                top = insets.top,
                right = insets.right,
                bottom = insets.bottom
            )
            windowInsets
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val wv = binding.webView
        webView = wv

        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)

        val settings = wv.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.textZoom = 100
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportZoom(true)
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.cacheMode = if (isNetworkAvailable()) {
            WebSettings.LOAD_DEFAULT
        } else {
            WebSettings.LOAD_CACHE_ELSE_NETWORK
        }

        val defaultUa = settings.userAgentString
        appUserAgent = if (defaultUa.contains(AppConfig.USER_AGENT_MARKER)) {
            defaultUa
        } else {
            "$defaultUa ${AppConfig.USER_AGENT_MARKER}"
        }
        settings.userAgentString = appUserAgent

        // CRITICAL for Google Apps Script cross-origin iframe & Razorpay checkout cookies
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)

        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            requestSafeDownload(url, userAgent, contentDisposition, mimeType)
        }

        wv.webViewClient = createWebViewClient()
        wv.webChromeClient = createWebChromeClient()
        PrintBridgeHelper.attach(wv) { html, jobTitle ->
            printHtmlDocument(html, jobTitle)
        }
        UiPolishHelper.attach(wv)
    }

    private fun createWebViewClient(): WebViewClient = object : WebViewClient() {

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val uri = request?.url ?: return false
            return handleNavigation(uri, request.isForMainFrame, request.hasGesture())
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            if (url != null && !url.startsWith("about:blank")) {
                hasMainFrameError = false
                binding.progressBar.visibility = View.VISIBLE
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (!hasMainFrameError) {
                binding.errorLayout.visibility = View.GONE
                binding.webViewContainer.visibility = View.VISIBLE
            }
            binding.progressBar.visibility = View.GONE
            dismissSplashOverlay()
            CookieManager.getInstance().flush()
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            super.onReceivedError(view, request, error)
            // Only show full-screen error on main-frame failures, not third-party images/fonts
            if (request?.isForMainFrame == true) {
                val code = error?.errorCode ?: 0
                if (code != ERROR_UNKNOWN) {
                    showOfflineError(isOffline = !isNetworkAvailable())
                    dismissSplashOverlay()
                }
            }
        }

        override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?
        ): Boolean {
            // Gracefully recover on low-RAM Android devices instead of crashing
            try {
                binding.webViewContainer.removeAllViews()
                view?.destroy()
                webView = null
                val freshWebView = WebView(this@MainActivity).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    overScrollMode = View.OVER_SCROLL_NEVER
                }
                binding.webViewContainer.addView(freshWebView)
                reconfigureFreshWebView(freshWebView)
                Toast.makeText(
                    this@MainActivity,
                    "অ্যাপটি পুনরায় চালু করা হচ্ছে...",
                    Toast.LENGTH_SHORT
                ).show()
                freshWebView.loadUrl(AppConfig.APP_URL)
            } catch (_: Exception) {
                recreate()
            }
            return true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun reconfigureFreshWebView(wv: WebView) {
        webView = wv
        wv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            textZoom = 100
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            allowFileAccess = true
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(true)
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = appUserAgent
        }
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(wv, true)
        wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            requestSafeDownload(url, userAgent, contentDisposition, mimeType)
        }
        wv.webViewClient = createWebViewClient()
        wv.webChromeClient = createWebChromeClient()
        PrintBridgeHelper.attach(wv) { html, jobTitle ->
            printHtmlDocument(html, jobTitle)
        }
        UiPolishHelper.attach(wv)
    }

    private fun createWebChromeClient(): WebChromeClient = object : WebChromeClient() {

        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            binding.progressBar.setProgressCompat(newProgress, true)
            if (newProgress >= 95) {
                binding.progressBar.visibility = View.GONE
            } else if (newProgress > 5 && !hasMainFrameError) {
                binding.progressBar.visibility = View.VISIBLE
            }
            if (newProgress >= 85) {
                dismissSplashOverlay()
            }
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            this@MainActivity.filePathCallback?.onReceiveValue(null)
            this@MainActivity.filePathCallback = filePathCallback
            cameraPhotoUri = null

            val acceptTypes = fileChooserParams?.acceptTypes
                ?.filter { it.isNotBlank() }
                ?.map { it.lowercase(Locale.ROOT) }
                ?: emptyList()

            val wantsOnlyPdf = acceptTypes.isNotEmpty() &&
                acceptTypes.all { it.contains("pdf") }
            val wantsImages = acceptTypes.isEmpty() ||
                acceptTypes.any { it.contains("image") || it == "*/*" }

            val initialIntents = mutableListOf<Intent>()
            if (wantsImages && !wantsOnlyPdf) {
                createCameraCaptureIntent()?.let { initialIntents.add(it) }
            }

            if (fileChooserParams?.isCaptureEnabled == true && initialIntents.isNotEmpty()) {
                return launchChooserSafely(initialIntents.first())
            }

            val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = when {
                    acceptTypes.size == 1 -> acceptTypes.first()
                    wantsOnlyPdf -> "application/pdf"
                    else -> "*/*"
                }
                if (acceptTypes.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
                }
                putExtra(
                    Intent.EXTRA_ALLOW_MULTIPLE,
                    fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                )
            }

            val chooser = Intent(Intent.ACTION_CHOOSER).apply {
                putExtra(Intent.EXTRA_INTENT, contentIntent)
                putExtra(Intent.EXTRA_TITLE, getString(R.string.file_chooser_title))
                if (initialIntents.isNotEmpty()) {
                    putExtra(Intent.EXTRA_INITIAL_INTENTS, initialIntents.toTypedArray())
                }
            }

            return launchChooserSafely(chooser)
        }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?
        ): Boolean {
            // Fast path for standard <a target="_blank"> clicks
            val hitResult = view?.hitTestResult
            val extra = hitResult?.extra
            if (!extra.isNullOrBlank() &&
                (hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE)
            ) {
                routePopupUrl(Uri.parse(extra))
                return false
            }

            // Catch window.open(...) calls (e.g. Digital ID Card Drive download, Razorpay redirects)
            val tempWebView = WebView(this@MainActivity)
            tempWebView.settings.javaScriptEnabled = false
            tempWebView.webViewClient = object : WebViewClient() {
                private var handled = false

                override fun shouldOverrideUrlLoading(
                    v: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    if (!handled) {
                        handled = true
                        routePopupUrl(uri)
                        cleanupTempWebView(tempWebView)
                    }
                    return true
                }

                override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                    if (!handled && !url.isNullOrBlank() && !url.startsWith("about:")) {
                        handled = true
                        routePopupUrl(Uri.parse(url))
                        cleanupTempWebView(tempWebView)
                    }
                }
            }

            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            transport.webView = tempWebView
            resultMsg.sendToTarget()
            return true
        }

        override fun onJsAlert(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?
        ): Boolean {
            if (isFinishing || isDestroyed) {
                result?.cancel()
                return true
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.school_name_bn)
                .setMessage(message.orEmpty())
                .setPositiveButton("ঠিক আছে") { _, _ -> result?.confirm() }
                .setOnCancelListener { result?.cancel() }
                .show()
            return true
        }

        override fun onJsConfirm(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?
        ): Boolean {
            if (isFinishing || isDestroyed) {
                result?.cancel()
                return true
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.school_name_bn)
                .setMessage(message.orEmpty())
                .setPositiveButton("হ্যাঁ") { _, _ -> result?.confirm() }
                .setNegativeButton("না") { _, _ -> result?.cancel() }
                .setOnCancelListener { result?.cancel() }
                .show()
            return true
        }

        override fun onJsPrompt(
            view: WebView?,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: JsPromptResult?
        ): Boolean {
            if (isFinishing || isDestroyed) {
                result?.cancel()
                return true
            }
            val input = EditText(this@MainActivity).apply {
                setText(defaultValue.orEmpty())
                setPadding(48, 32, 48, 24)
            }
            MaterialAlertDialogBuilder(this@MainActivity)
                .setTitle(R.string.school_name_bn)
                .setMessage(message.orEmpty())
                .setView(input)
                .setPositiveButton("ঠিক আছে") { _, _ ->
                    result?.confirm(input.text?.toString().orEmpty())
                }
                .setNegativeButton("বাতিল") { _, _ -> result?.cancel() }
                .setOnCancelListener { result?.cancel() }
                .show()
            return true
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (customView != null) {
                callback?.onCustomViewHidden()
                return
            }
            customView = view
            customViewCallback = callback
            binding.fullscreenContainer.addView(view)
            binding.fullscreenContainer.visibility = View.VISIBLE
            binding.fabQuickMenu.visibility = View.GONE
        }

        override fun onHideCustomView() {
            val view = customView ?: return
            binding.fullscreenContainer.removeView(view)
            binding.fullscreenContainer.visibility = View.GONE
            binding.fabQuickMenu.visibility = View.VISIBLE
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
        }
    }

    private fun handleNavigation(uri: Uri, isForMainFrame: Boolean, hasGesture: Boolean): Boolean {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false

        if (scheme == "about" || scheme == "javascript") return false

        if (scheme == "data") {
            if (hasGesture) {
                DownloadHelper.saveDataUrl(this, uri.toString())
                return true
            }
            return false
        }

        if (scheme == "blob") return false

        if (scheme != "http" && scheme != "https") {
            UrlRouter.openExternal(this, uri, appUserAgent)
            return true
        }

        if (AppConfig.isDownloadUrl(uri)) {
            requestSafeDownload(uri.toString(), appUserAgent, null, null)
            return true
        }

        if (AppConfig.isInternalAppUrl(uri)) {
            return false
        }

        if (isForMainFrame || hasGesture) {
            UrlRouter.openExternal(this, uri, appUserAgent)
            return true
        }
        return false
    }

    private fun routePopupUrl(uri: Uri) {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return
        when {
            scheme == "data" -> DownloadHelper.saveDataUrl(this, uri.toString())
            (scheme == "http" || scheme == "https") && AppConfig.isDownloadUrl(uri) ->
                requestSafeDownload(uri.toString(), appUserAgent, null, null)
            AppConfig.isInternalAppUrl(uri) -> webView?.loadUrl(uri.toString())
            else -> UrlRouter.openExternal(this, uri, appUserAgent)
        }
    }

    private fun requestSafeDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?
    ) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingDownload = PendingDownload(url, userAgent, contentDisposition, mimeType)
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        DownloadHelper.enqueueDownload(this, url, userAgent, contentDisposition, mimeType)
    }

    private fun createCameraCaptureIntent(): Intent? {
        return try {
            val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            if (captureIntent.resolveActivity(packageManager) == null) return null

            val cameraDir = File(cacheDir, "camera").apply {
                if (!exists()) mkdirs()
                // Clean up stale temp photos older than 1 day
                val cutoff = System.currentTimeMillis() - 86_400_000L
                listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
            }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val photoFile = File.createTempFile("RGHS_${timestamp}_", ".jpg", cameraDir)
            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                photoFile
            )
            cameraPhotoUri = uri
            captureIntent.putExtra(MediaStore.EXTRA_OUTPUT, uri)
            captureIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            captureIntent
        } catch (_: Exception) {
            cameraPhotoUri = null
            null
        }
    }

    private fun launchChooserSafely(intent: Intent): Boolean {
        return try {
            fileChooserLauncher.launch(intent)
            true
        } catch (_: Exception) {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            cameraPhotoUri = null
            Toast.makeText(this, R.string.no_file_app, Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun cleanupTempWebView(temp: WebView) {
        temp.post {
            try {
                temp.stopLoading()
                temp.destroy()
            } catch (_: Exception) {
            }
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    webView?.webChromeClient?.onHideCustomView()
                    return
                }
                if (canGoBackSafely()) {
                    webView?.goBack()
                    return
                }
                val now = System.currentTimeMillis()
                if (now - lastBackPressedTime < 2200L) {
                    finish()
                } else {
                    lastBackPressedTime = now
                    Toast.makeText(
                        this@MainActivity,
                        R.string.exit_confirm_toast,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    private fun canGoBackSafely(): Boolean {
        val wv = webView ?: return false
        if (!wv.canGoBack()) return false
        val history = wv.copyBackForwardList()
        val prevIndex = history.currentIndex - 1
        if (prevIndex < 0) return false
        val prevUrl = history.getItemAtIndex(prevIndex)?.url ?: return false
        return prevUrl != "about:blank"
    }

    private fun setupErrorScreenActions() {
        binding.btnRetry.setOnClickListener {
            reloadAppPage(forceHome = false)
        }
        binding.btnErrorCall.setOnClickListener {
            UrlRouter.openExternal(this, Uri.parse("tel:${AppConfig.SCHOOL_HELPLINE}"))
        }
    }

    private fun showOfflineError(isOffline: Boolean) {
        hasMainFrameError = true
        binding.errorIcon.setImageResource(R.drawable.ic_wifi_off)
        binding.errorTitle.setText(if (isOffline) R.string.offline_title else R.string.error_title)
        binding.errorSubtitle.setText(
            if (isOffline) R.string.offline_subtitle else R.string.error_subtitle
        )
        binding.errorLayout.visibility = View.VISIBLE
        binding.webViewContainer.visibility = View.GONE
        binding.progressBar.visibility = View.GONE
    }

    private fun reloadAppPage(forceHome: Boolean) {
        if (!isNetworkAvailable()) {
            showOfflineError(isOffline = true)
            Toast.makeText(this, R.string.offline_title, Toast.LENGTH_SHORT).show()
            return
        }
        hasMainFrameError = false
        binding.errorLayout.visibility = View.GONE
        binding.webViewContainer.visibility = View.VISIBLE
        val wv = webView ?: return
        wv.settings.cacheMode = WebSettings.LOAD_DEFAULT
        if (forceHome || wv.url.isNullOrBlank() || wv.url == "about:blank") {
            wv.loadUrl(AppConfig.APP_URL)
        } else {
            wv.reload()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupQuickMenuFab() {
        val fab = binding.fabQuickMenu
        var downRawX = 0f
        var downRawY = 0f
        var dX = 0f
        var dY = 0f
        var isDragging = false
        val dragThreshold = 14f * resources.displayMetrics.density

        fab.setOnTouchListener { view, event ->
            val parent = binding.rootContainer
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dX = view.x - event.rawX
                    dY = view.y - event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!isDragging &&
                        (abs(event.rawX - downRawX) > dragThreshold ||
                            abs(event.rawY - downRawY) > dragThreshold)
                    ) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val margin = 12f * resources.displayMetrics.density
                        val newX = (event.rawX + dX)
                            .coerceIn(margin, (parent.width - view.width - margin).coerceAtLeast(margin))
                        val newY = (event.rawY + dY)
                            .coerceIn(margin, (parent.height - view.height - margin).coerceAtLeast(margin))
                        view.x = newX
                        view.y = newY
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (isDragging) {
                        // Gently snap to nearest side edge (left or right) like assistive bubble
                        val margin = 16f * resources.displayMetrics.density
                        val mid = parent.width / 2f
                        val targetX = if (view.x + view.width / 2f < mid) {
                            margin
                        } else {
                            (parent.width - view.width - margin).coerceAtLeast(margin)
                        }
                        view.animate().x(targetX).setDuration(180).start()
                    } else {
                        view.performClick()
                        showQuickActionsSheet()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun showQuickActionsSheet() {
        val dialog = BottomSheetDialog(this, R.style.Theme_RGHS_BottomSheet)
        val sheet = BottomSheetQuickMenuBinding.inflate(layoutInflater)
        sheet.tvSheetVersion.text = "v${BuildConfig.VERSION_NAME}"
        dialog.setContentView(sheet.root)

        sheet.actionHome.setOnClickListener {
            dialog.dismiss()
            reloadAppPage(forceHome = true)
        }
        sheet.actionRefresh.setOnClickListener {
            dialog.dismiss()
            reloadAppPage(forceHome = false)
        }
        sheet.actionPrint.setOnClickListener {
            dialog.dismiss()
            printCurrentPage()
        }
        sheet.actionShare.setOnClickListener {
            dialog.dismiss()
            shareApp()
        }
        sheet.actionCall.setOnClickListener {
            dialog.dismiss()
            UrlRouter.openExternal(this, Uri.parse("tel:${AppConfig.SCHOOL_HELPLINE}"))
        }
        sheet.actionEmail.setOnClickListener {
            dialog.dismiss()
            UrlRouter.openExternal(this, Uri.parse("mailto:${AppConfig.SCHOOL_EMAIL}"))
        }
        sheet.actionMaps.setOnClickListener {
            dialog.dismiss()
            UrlRouter.openExternal(this, Uri.parse(AppConfig.SCHOOL_MAPS_URL))
        }
        sheet.actionFacebook.setOnClickListener {
            dialog.dismiss()
            UrlRouter.openExternal(this, Uri.parse(AppConfig.SCHOOL_FACEBOOK_URL))
        }
        sheet.actionTelegram.setOnClickListener {
            dialog.dismiss()
            UrlRouter.openExternal(this, Uri.parse(AppConfig.SCHOOL_TELEGRAM_URL))
        }
        sheet.actionNotifications.setOnClickListener {
            dialog.dismiss()
            openNotificationSettings()
        }
        sheet.actionClearCache.setOnClickListener {
            dialog.dismiss()
            webView?.clearCache(true)
            Toast.makeText(this, "ক্যাশ পরিষ্কার হয়েছে, নতুন করে লোড হচ্ছে...", Toast.LENGTH_SHORT)
                .show()
            reloadAppPage(forceHome = true)
        }
        sheet.actionAbout.setOnClickListener {
            dialog.dismiss()
            showAboutDialog()
        }

        dialog.show()
    }

    private fun printCurrentPage() {
        val wv = webView ?: return
        try {
            val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
            val jobName = "${getString(R.string.print_job_name)}_${System.currentTimeMillis()}"
            val adapter = wv.createPrintDocumentAdapter(jobName)
            val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
            printManager.print(jobName, adapter, attrs)
        } catch (_: Exception) {
            Toast.makeText(this, "এই ডিভাইসে প্রিন্ট সুবিধা চালু করা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun printHtmlDocument(html: String, jobTitle: String) {
        mainHandler.post {
            if (isFinishing || isDestroyed) return@post
            try {
                Toast.makeText(this, R.string.print_preparing, Toast.LENGTH_SHORT).show()

                // Clean up previous print WebView only when starting a new print job
                activePrintWebView?.apply {
                    stopLoading()
                    destroy()
                }

                val printWv = WebView(this).apply {
                    settings.javaScriptEnabled = false
                    settings.domStorageEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.textZoom = 100
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    layout(0, 0, 1080, 1920)
                }
                activePrintWebView = printWv

                val safeJobName = jobTitle
                    .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                    .trim('_')
                    .ifBlank { getString(R.string.print_job_name) }

                var printLaunched = false
                printWv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (printLaunched) return
                        printLaunched = true
                        mainHandler.postDelayed({
                            if (isFinishing || isDestroyed || activePrintWebView !== printWv) {
                                return@postDelayed
                            }
                            try {
                                val printManager =
                                    getSystemService(Context.PRINT_SERVICE) as PrintManager
                                val adapter = printWv.createPrintDocumentAdapter(safeJobName)
                                val attrs = PrintAttributes.Builder()
                                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                                    .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                                    .build()
                                printManager.print(safeJobName, adapter, attrs)
                            } catch (_: Exception) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "এই ডিভাইসে প্রিন্ট সুবিধা চালু করা যায়নি",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }, 450L)
                    }
                }

                printWv.loadDataWithBaseURL(
                    "https://script.google.com/",
                    html,
                    "text/html",
                    "UTF-8",
                    null
                )
            } catch (_: Exception) {
                Toast.makeText(
                    this,
                    "প্রিন্ট / PDF তৈরি করা যায়নি। অনুগ্রহ করে আবার চেষ্টা করুন।",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun shareApp() {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.school_name_bn))
            putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text))
        }
        startActivity(Intent.createChooser(shareIntent, "অ্যাপ শেয়ার করুন"))
    }

    private fun openNotificationSettings() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                }
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "সেটিংস খোলা যায়নি", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAboutDialog() {
        val info = """
            ${getString(R.string.school_name_bn)}
            ${getString(R.string.school_name_en)}
            
            ভার্সন: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})
            UDISE+ Code: 19082400601
            WBBSE Index No.: I2-101
            WBCHSE Code: 115049
            হেল্পলাইন: ${AppConfig.SCHOOL_HELPLINE}
            ইমেল: ${AppConfig.SCHOOL_EMAIL}
            ঠিকানা: Rampurhat, Dist: Birbhum, West Bengal - 731224
        """.trimIndent()

        MaterialAlertDialogBuilder(this)
            .setTitle("অ্যাপ ও বিদ্যালয় সম্পর্কে")
            .setMessage(info)
            .setPositiveButton("ঠিক আছে", null)
            .setNeutralButton("শেয়ার করুন") { _, _ -> shareApp() }
            .show()
    }

    private fun scheduleSplashSafetyTimeout() {
        mainHandler.postDelayed({ dismissSplashOverlay() }, 6500L)
    }

    private fun dismissSplashOverlay() {
        if (splashDismissed) return
        splashDismissed = true
        binding.splashOverlay.animate()
            .alpha(0f)
            .setDuration(320L)
            .withEndAction {
                binding.splashOverlay.visibility = View.GONE
            }
            .start()
    }

    private fun askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun subscribeToNoticesTopic() {
        try {
            FirebaseMessaging.getInstance()
                .subscribeToTopic(AppConfig.FCM_TOPIC_NOTICES)
                .addOnCompleteListener { task ->
                    noticesTopicSubscribed = task.isSuccessful
                }
        } catch (_: Exception) {
            noticesTopicSubscribed = false
        }
    }

    private fun registerNetworkMonitor() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.registerDefaultNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
    }

    private fun isNetworkAvailable(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(AppConfig.ACTION_FOREGROUND_NOTICE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(foregroundNoticeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(foregroundNoticeReceiver, filter)
        }
    }

    override fun onStop() {
        try {
            unregisterReceiver(foregroundNoticeReceiver)
        } catch (_: Exception) {
        }
        CookieManager.getInstance().flush()
        super.onStop()
    }

    override fun onPause() {
        webView?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
        filePathCallback?.onReceiveValue(null)
        filePathCallback = null
        activePrintWebView?.apply {
            stopLoading()
            destroy()
        }
        activePrintWebView = null
        webView?.apply {
            stopLoading()
            destroy()
        }
        webView = null
        super.onDestroy()
    }
}
