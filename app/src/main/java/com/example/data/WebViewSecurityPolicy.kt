package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.WebSettings

sealed interface WebNavigationDecision {
    data object AllowInWebView : WebNavigationDecision
    data class OpenExternally(val uri: Uri) : WebNavigationDecision
    data object Block : WebNavigationDecision
}

/**
 * Shared hardened security configuration and URL navigation rules for both
 * the mobile WebView and the Android Auto Presentation WebView.
 */
object WebViewSecurityPolicy {

    private val externalSchemes = setOf("tel", "mailto", "geo", "sms", "smsto", "market")

    fun evaluateUrl(uri: Uri?, allowExternalSchemes: Boolean): WebNavigationDecision {
        if (uri == null) return WebNavigationDecision.Block
        val scheme = uri.scheme?.lowercase() ?: return WebNavigationDecision.Block

        return when {
            scheme == "https" -> WebNavigationDecision.AllowInWebView
            scheme == "http" && allowExternalSchemes -> WebNavigationDecision.OpenExternally(uri)
            scheme in externalSchemes && allowExternalSchemes -> WebNavigationDecision.OpenExternally(uri)
            else -> WebNavigationDecision.Block
        }
    }

    fun handleNavigationUrl(context: Context, uri: Uri?, allowExternalSchemes: Boolean): Boolean {
        return when (val decision = evaluateUrl(uri, allowExternalSchemes)) {
            WebNavigationDecision.AllowInWebView -> false
            is WebNavigationDecision.OpenExternally -> {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, decision.uri)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                true
            }
            WebNavigationDecision.Block -> true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun applyHardenedSettings(
        settings: WebSettings,
        allowContentAccess: Boolean,
        userAgentSuffix: String,
    ) {
        settings.apply {
            // Required for CesiumJS 3D WebGL engine and Base44 web application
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

            // Security hardening: no mixed HTTP content, no local file access, no popups
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            this.allowContentAccess = allowContentAccess
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }

            if (!userAgentString.contains(userAgentSuffix)) {
                userAgentString = "$userAgentString $userAgentSuffix"
            }
        }
    }
}
