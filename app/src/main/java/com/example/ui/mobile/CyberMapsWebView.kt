package com.example.ui.mobile

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.CyberMapsConfig
import com.example.data.WebViewSecurityPolicy
import kotlinx.coroutines.flow.SharedFlow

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
    onRendererGone: () -> Unit,
    onHistoryUpdated: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backgroundColor = MaterialTheme.colorScheme.background.toArgb()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val currentHasLocationPermission by rememberUpdatedState(hasLocationPermission)
    val currentOnRequestLocation by rememberUpdatedState(onRequestLocationPermission)
    val currentOnRequestFileChooser by rememberUpdatedState(onRequestFileChooser)
    val currentOnRendererGone by rememberUpdatedState(onRendererGone)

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
                (parent as? ViewGroup)?.removeView(this)
                removeAllViews()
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
                // Explicit hardware acceleration for CesiumJS 3D WebGL
                setLayerType(View.LAYER_TYPE_HARDWARE, null)

                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                WebViewSecurityPolicy.applyHardenedSettings(
                    settings = settings,
                    allowContentAccess = true,
                    userAgentSuffix = "CyberMapsXAndroid/1.0",
                )

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        return WebViewSecurityPolicy.handleNavigationUrl(
                            context = ctx,
                            uri = request.url,
                            allowExternalSchemes = true,
                        )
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

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        Log.e(
                            "CyberMapsWebView",
                            "Mobile WebView renderer gone (didCrash=${
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail.didCrash() else "unknown"
                            })",
                        )
                        (view.parent as? ViewGroup)?.removeView(view)
                        view.destroy()
                        if (webViewRef === view) {
                            webViewRef = null
                        }
                        currentOnRendererGone()
                        return true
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
