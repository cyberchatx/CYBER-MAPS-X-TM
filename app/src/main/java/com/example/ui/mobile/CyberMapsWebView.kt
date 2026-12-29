package com.example.ui.mobile

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CyberMapsConfig
import kotlinx.coroutines.flow.SharedFlow

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CyberMapsWebView(
    commands: SharedFlow<WebViewCommand>,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: (onResult: (Boolean) -> Unit) -> Unit,
    onRequestFileChooser: (mimeType: String, callback: ValueCallback<Array<Uri>>) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onPageStarted: (String?) -> Unit,
    onPageFinished: (String?, Boolean) -> Unit,
    onPageError: (String?) -> Unit,
    onHistoryUpdated: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = MaterialTheme.colorScheme.background.toArgb()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val currentHasLocationPermission by rememberUpdatedState(hasLocationPermission)
    val currentOnRequestLocation by rememberUpdatedState(onRequestLocationPermission)
    val currentOnRequestFileChooser by rememberUpdatedState(onRequestFileChooser)

    LaunchedEffect(commands, webViewRef) {
        commands.collect { command ->
            val webView = webViewRef ?: return@collect
            when (command) {
                is WebViewCommand.Reload -> webView.reload()
                is WebViewCommand.LoadUrl -> webView.loadUrl(command.url)
                is WebViewCommand.ClearCacheAndReload -> {
                    webView.clearCache(true)
                    webView.reload()
                }
                is WebViewCommand.GoBack -> {
                    if (webView.canGoBack()) {
                        webView.goBack()
                        onHistoryUpdated(webView.canGoBack())
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }

    AndroidView(
        modifier = modifier.testTag("cyber_maps_webview"),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(backgroundColor)

                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    setGeolocationEnabled(true)
                    loadWithOverviewMode = true
                    useWideViewPort = true
                    builtInZoomControls = true
                    displayZoomControls = false
                    setSupportZoom(true)
                    mediaPlaybackRequiresUserGesture = false
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    allowFileAccess = false
                    allowContentAccess = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        safeBrowsingEnabled = true
                    }
                    javaScriptCanOpenWindowsAutomatically = false
                    userAgentString = "$userAgentString CyberMapsXAndroid/1.0"
                }

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val uri = request.url ?: return false
                        val scheme = uri.scheme?.lowercase() ?: return true

                        // Only allow HTTPS inside WebView; block insecure cleartext HTTP
                        if (scheme == "https") {
                            return false
                        }
                        if (scheme == "http") {
                            // Try upgrading or opening externally rather than rendering insecure HTTP
                            runCatching {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            return true
                        }
                        // Delegate tel:, mailto:, geo:, sms:, market:, etc. to system apps
                        if (scheme in setOf("tel", "mailto", "geo", "sms", "smsto", "market")) {
                            runCatching {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        return true
                    }

                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        onPageStarted(url)
                        onHistoryUpdated(view.canGoBack())
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        onPageFinished(url, view.canGoBack())
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError,
                    ) {
                        super.onReceivedError(view, request, error)
                        if (request.isForMainFrame) {
                            onPageError(error.description?.toString())
                        }
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        super.onProgressChanged(view, newProgress)
                        onProgressChanged(newProgress)
                    }

                    override fun onGeolocationPermissionsShowPrompt(
                        origin: String,
                        callback: GeolocationPermissions.Callback,
                    ) {
                        if (currentHasLocationPermission) {
                            callback.invoke(origin, true, false)
                        } else {
                            currentOnRequestLocation { granted ->
                                callback.invoke(origin, granted, false)
                            }
                        }
                    }

                    override fun onShowFileChooser(
                        webView: WebView,
                        filePathCallback: ValueCallback<Array<Uri>>,
                        fileChooserParams: FileChooserParams,
                    ): Boolean {
                        val accept = fileChooserParams.acceptTypes
                            .firstOrNull { it.isNotBlank() }
                            ?: "*/*"
                        currentOnRequestFileChooser(accept, filePathCallback)
                        return true
                    }
                }

                webViewRef = this
                loadUrl(CyberMapsConfig.BASE_URL)
            }
        },
        update = { webView ->
            webViewRef = webView
            webView.setBackgroundColor(backgroundColor)
        },
    )
}
