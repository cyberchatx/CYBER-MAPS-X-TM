package com.example.car

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.LocationTracker
import com.example.data.MapRenderState
import com.example.data.WebViewSecurityPolicy
import kotlin.math.hypot

/**
 * Renders the ORIGINAL Cyber Maps X CesiumJS 3D web application (https://cybermaps-x.base44.app)
 * directly onto the Android Auto Surface via Android's officially supported
 * VirtualDisplay + Presentation + hardware-accelerated WebView architecture.
 *
 * No 2D Canvas replacement map or simulated rendering is used.
 */
class CyberMapsSurfaceRenderer(
    private val carContext: CarContext,
    private val locationTracker: LocationTracker,
) : SurfaceCallback {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val displayManager =
        carContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private var virtualDisplay: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var webView: WebView? = null

    private var surfaceWidth: Int = 0
    private var surfaceHeight: Int = 0
    private var surfaceDpi: Int = 160
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    private var isResumed: Boolean = false
    private var isReleased: Boolean = false
    private var lastLoadedUrl: String? = null
    private var pageLoaded: Boolean = false

    internal val hasVirtualDisplay: Boolean
        get() = virtualDisplay != null

    internal val hasPresentation: Boolean
        get() = presentation != null

    internal val hasWebView: Boolean
        get() = webView != null

    internal val currentVisibleArea: Rect?
        get() = visibleArea

    internal val currentStableArea: Rect?
        get() = stableArea

    internal val currentSurfaceWidth: Int
        get() = surfaceWidth

    internal val currentSurfaceHeight: Int
        get() = surfaceHeight

    init {
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
        }.onFailure { error ->
            Log.w(TAG, "Unable to attach SurfaceCallback: ${error.message}")
            CyberMapsNavigationState.updateCarMapState(MapRenderState.ERROR, error.message)
        }
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        if (isReleased) return
        val targetSurface = surfaceContainer.surface
        val w = surfaceContainer.width
        val h = surfaceContainer.height
        val dpi = surfaceContainer.dpi.takeIf { it > 0 }
            ?: carContext.resources.displayMetrics.densityDpi.takeIf { it > 0 }
            ?: 160

        if (targetSurface == null || !targetSurface.isValid || w <= 0 || h <= 0) {
            Log.w(TAG, "Received invalid SurfaceContainer (${w}x$h @ ${dpi}dpi)")
            CyberMapsNavigationState.updateCarMapState(
                MapRenderState.NO_SURFACE,
                "Invalid car surface",
            )
            return
        }

        val sizeChanged = w != surfaceWidth || h != surfaceHeight || dpi != surfaceDpi
        surfaceWidth = w
        surfaceHeight = h
        surfaceDpi = dpi

        runOnMain {
            if (isReleased) return@runOnMain
            try {
                val existingDisplay = virtualDisplay
                if (existingDisplay != null) {
                    existingDisplay.setSurface(targetSurface)
                    if (sizeChanged) {
                        existingDisplay.resize(w, h, dpi)
                    }
                    if (presentation?.isShowing != true) {
                        attachPresentation(existingDisplay)
                    }
                    applySafeAreaAndTheme()
                    return@runOnMain
                }

                val manager = displayManager
                    ?: throw IllegalStateException("DisplayManager unavailable")

                val createdDisplay = manager.createVirtualDisplay(
                    VIRTUAL_DISPLAY_NAME,
                    w,
                    h,
                    dpi,
                    targetSurface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
                ) ?: throw IllegalStateException("createVirtualDisplay returned null")

                virtualDisplay = createdDisplay
                attachPresentation(createdDisplay)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to bind VirtualDisplay/Presentation for Cesium WebView", t)
                tearDownSurfaceOnly()
                CyberMapsNavigationState.updateCarMapState(
                    MapRenderState.ERROR,
                    t.message ?: t.javaClass.simpleName,
                )
            }
        }
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        if (visibleArea.isEmpty) return
        this.visibleArea = Rect(visibleArea)
        applySafeAreaAndTheme()
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        if (stableArea.isEmpty) return
        this.stableArea = Rect(stableArea)
        applySafeAreaAndTheme()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        runOnMain {
            tearDownSurfaceOnly()
        }
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        val target = webView ?: return
        if (!distanceX.isFinite() || !distanceY.isFinite()) return
        val rect = activeGestureRect()
        val startX = rect.exactCenterX()
        val startY = rect.exactCenterY()
        val endX = (startX - distanceX).coerceIn(rect.left.toFloat(), rect.right.toFloat())
        val endY = (startY - distanceY).coerceIn(rect.top.toFloat(), rect.bottom.toFloat())
        dispatchDragGesture(target, startX, startY, endX, endY, durationMs = 60L)
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        val target = webView ?: return
        if (!velocityX.isFinite() || !velocityY.isFinite()) return
        val rect = activeGestureRect()
        val startX = rect.exactCenterX()
        val startY = rect.exactCenterY()
        val deltaX = (velocityX * 0.08f).coerceIn(-rect.width() * 0.35f, rect.width() * 0.35f)
        val deltaY = (velocityY * 0.08f).coerceIn(-rect.height() * 0.35f, rect.height() * 0.35f)
        val endX = (startX + deltaX).coerceIn(rect.left.toFloat(), rect.right.toFloat())
        val endY = (startY + deltaY).coerceIn(rect.top.toFloat(), rect.bottom.toFloat())
        dispatchDragGesture(target, startX, startY, endX, endY, durationMs = 120L)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        val target = webView ?: return
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return
        val rect = activeGestureRect()
        val cx = if (focusX.isFinite() && focusX in rect.left.toFloat()..rect.right.toFloat()) {
            focusX
        } else {
            rect.exactCenterX()
        }
        val cy = if (focusY.isFinite() && focusY in rect.top.toFloat()..rect.bottom.toFloat()) {
            focusY
        } else {
            rect.exactCenterY()
        }
        dispatchPinchGesture(target, cx, cy, scaleFactor.coerceIn(0.6f, 1.8f))
    }

    override fun onClick(x: Float, y: Float) {
        val target = webView ?: return
        if (!x.isFinite() || !y.isFinite()) return
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 40L, MotionEvent.ACTION_UP, x, y, 0)
        try {
            down.source = InputDevice.SOURCE_TOUCHSCREEN
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            target.dispatchTouchEvent(down)
            target.dispatchTouchEvent(up)
        } finally {
            down.recycle()
            up.recycle()
        }
    }

    fun zoomIn() {
        val target = webView ?: return
        val rect = activeGestureRect()
        dispatchPinchGesture(target, rect.exactCenterX(), rect.exactCenterY(), 1.35f)
    }

    fun zoomOut() {
        val target = webView ?: return
        val rect = activeGestureRect()
        dispatchPinchGesture(target, rect.exactCenterX(), rect.exactCenterY(), 0.72f)
    }

    fun reload() {
        runOnMain {
            if (isReleased) return@runOnMain
            val existing = webView
            if (existing != null) {
                pageLoaded = false
                CyberMapsNavigationState.updateCarMapState(MapRenderState.LOADING)
                existing.reload()
            } else {
                val display = virtualDisplay ?: return@runOnMain
                attachPresentation(display)
            }
        }
    }

    fun onHostResume() {
        isResumed = true
        runOnMain {
            webView?.onResume()
            webView?.resumeTimers()
        }
    }

    fun onHostPause() {
        isResumed = false
        runOnMain {
            webView?.onPause()
        }
    }

    fun refreshTheme() {
        runOnMain {
            val bg = if (carContext.isDarkMode) DARK_BG else LIGHT_BG
            webView?.setBackgroundColor(bg)
            applySafeAreaAndTheme()
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        }
        runOnMain {
            tearDownSurfaceOnly()
        }
    }

    private fun attachPresentation(display: VirtualDisplay) {
        val bgColor = if (carContext.isDarkMode) DARK_BG else LIGHT_BG
        val newPresentation = Presentation(carContext, display.display)
        val newWebView = createCesiumWebView(newPresentation.context, bgColor)

        newPresentation.setContentView(
            newWebView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        newPresentation.show()

        presentation = newPresentation
        webView = newWebView

        if (isResumed) {
            newWebView.onResume()
        }

        val targetUrl = lastLoadedUrl?.takeIf { it.startsWith("https://") }
            ?: CyberMapsConfig.BASE_URL
        pageLoaded = false
        CyberMapsNavigationState.updateCarMapState(MapRenderState.LOADING)
        newWebView.loadUrl(targetUrl)
    }

    private fun createCesiumWebView(context: Context, bgColor: Int): WebView {
        return WebView(context).apply {
            setBackgroundColor(bgColor)
            // Explicit hardware acceleration for CesiumJS WebGL 3D terrain & buildings
            setLayerType(View.LAYER_TYPE_HARDWARE, null)

            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            WebViewSecurityPolicy.applyHardenedSettings(
                settings = settings,
                allowContentAccess = false,
                userAgentSuffix = "CyberMapsXAndroidAuto/1.0",
            )

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    // On Android Auto never launch external phone activities unexpectedly
                    return WebViewSecurityPolicy.handleNavigationUrl(
                        context = context,
                        uri = request.url,
                        allowExternalSchemes = false,
                    )
                }

                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    lastLoadedUrl = url?.takeIf { it.startsWith("https://") } ?: lastLoadedUrl
                    pageLoaded = true
                    CyberMapsNavigationState.updateCarMapState(MapRenderState.READY)
                    applySafeAreaAndTheme()
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError,
                ) {
                    super.onReceivedError(view, request, error)
                    if (request.isForMainFrame) {
                        pageLoaded = false
                        CyberMapsNavigationState.updateCarMapState(
                            MapRenderState.ERROR,
                            error.description?.toString(),
                        )
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean {
                    Log.e(
                        TAG,
                        "Car WebView renderer gone (didCrash=${
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail.didCrash() else "unknown"
                        })",
                    )
                    destroyWebViewSafely()
                    CyberMapsNavigationState.updateCarMapState(
                        MapRenderState.RENDER_PROCESS_GONE,
                        "WebGL renderer terminated",
                    )
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onGeolocationPermissionsShowPrompt(
                    origin: String,
                    callback: GeolocationPermissions.Callback,
                ) {
                    // Grant geolocation strictly when the Android runtime permission is actually held
                    val granted = locationTracker.checkLocationPermission()
                    callback.invoke(origin, granted, false)
                }
            }
        }
    }

    /**
     * Exposes Android Auto host safe-area insets and Day/Night preference to the loaded web app
     * via standard CSS custom properties without altering or replacing the CesiumJS 3D scene.
     */
    private fun applySafeAreaAndTheme() {
        val currentWebView = webView ?: return
        if (!pageLoaded) return
        val rect = stableArea ?: visibleArea ?: return
        val density = (surfaceDpi / 160f).coerceAtLeast(1f)
        val topDp = (rect.top / density).toInt().coerceAtLeast(0)
        val leftDp = (rect.left / density).toInt().coerceAtLeast(0)
        val rightDp = ((surfaceWidth - rect.right) / density).toInt().coerceAtLeast(0)
        val bottomDp = ((surfaceHeight - rect.bottom) / density).toInt().coerceAtLeast(0)
        val scheme = if (carContext.isDarkMode) "dark" else "light"

        val js = """
            (function() {
              var r = document.documentElement;
              if (!r) return;
              r.style.setProperty('--aa-safe-top', '${topDp}px');
              r.style.setProperty('--aa-safe-left', '${leftDp}px');
              r.style.setProperty('--aa-safe-right', '${rightDp}px');
              r.style.setProperty('--aa-safe-bottom', '${bottomDp}px');
              r.style.setProperty('--aa-color-scheme', '$scheme');
              r.setAttribute('data-android-auto', 'true');
            })();
        """.trimIndent()
        runCatching { currentWebView.evaluateJavascript(js, null) }
    }

    private fun activeGestureRect(): Rect {
        val candidate = stableArea ?: visibleArea
        return if (candidate != null && !candidate.isEmpty) {
            candidate
        } else {
            Rect(0, 0, surfaceWidth.coerceAtLeast(1), surfaceHeight.coerceAtLeast(1))
        }
    }

    private fun dispatchDragGesture(
        target: WebView,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMs: Long,
    ) {
        val dist = hypot(endX - startX, endY - startY)
        if (dist < 1f) return
        val downTime = SystemClock.uptimeMillis()
        val steps = 4
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, startY, 0)
        down.source = InputDevice.SOURCE_TOUCHSCREEN
        try {
            target.dispatchTouchEvent(down)
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                val mx = startX + (endX - startX) * t
                val my = startY + (endY - startY) * t
                val eventTime = downTime + (durationMs * t).toLong()
                val move = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_MOVE, mx, my, 0)
                move.source = InputDevice.SOURCE_TOUCHSCREEN
                try {
                    target.dispatchTouchEvent(move)
                } finally {
                    move.recycle()
                }
            }
            val up = MotionEvent.obtain(downTime, downTime + durationMs, MotionEvent.ACTION_UP, endX, endY, 0)
            up.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                target.dispatchTouchEvent(up)
            } finally {
                up.recycle()
            }
        } finally {
            down.recycle()
        }
    }

    private fun dispatchPinchGesture(
        target: WebView,
        cx: Float,
        cy: Float,
        scaleFactor: Float,
    ) {
        val baseSpan = (minOf(surfaceWidth, surfaceHeight) * 0.16f).coerceIn(48f, 180f)
        val endSpan = (baseSpan * scaleFactor).coerceIn(24f, 360f)
        val downTime = SystemClock.uptimeMillis()

        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
            MotionEvent.PointerProperties().apply {
                id = 1
                toolType = MotionEvent.TOOL_TYPE_FINGER
            },
        )
        fun coords(span: Float): Array<MotionEvent.PointerCoords> = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = cx - span
                y = cy
                pressure = 1f
                size = 1f
            },
            MotionEvent.PointerCoords().apply {
                x = cx + span
                y = cy
                pressure = 1f
                size = 1f
            },
        )

        val events = listOf(
            MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 1, props.copyOfRange(0, 1), coords(baseSpan).copyOfRange(0, 1), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0),
            MotionEvent.obtain(downTime, downTime + 10L, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, props, coords(baseSpan), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0),
            MotionEvent.obtain(downTime, downTime + 35L, MotionEvent.ACTION_MOVE, 2, props, coords((baseSpan + endSpan) * 0.5f), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0),
            MotionEvent.obtain(downTime, downTime + 60L, MotionEvent.ACTION_MOVE, 2, props, coords(endSpan), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0),
            MotionEvent.obtain(downTime, downTime + 75L, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, props, coords(endSpan), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0),
            MotionEvent.obtain(downTime, downTime + 90L, MotionEvent.ACTION_UP, 1, props.copyOfRange(0, 1), coords(endSpan).copyOfRange(0, 1), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0),
        )
        try {
            events.forEach { target.dispatchTouchEvent(it) }
        } finally {
            events.forEach { it.recycle() }
        }
    }

    private fun destroyWebViewSafely() {
        val current = webView ?: return
        webView = null
        pageLoaded = false
        runCatching {
            current.stopLoading()
            (current.parent as? ViewGroup)?.removeView(current)
            current.clearHistory()
            current.removeAllViews()
            current.destroy()
        }
    }

    private fun tearDownSurfaceOnly() {
        destroyWebViewSafely()
        runCatching { presentation?.dismiss() }
        presentation = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        CyberMapsNavigationState.updateCarMapState(MapRenderState.NO_SURFACE)
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val TAG = "CyberMapsSurface"
        private const val VIRTUAL_DISPLAY_NAME = "CyberMapsXCarDisplay"
        private val DARK_BG = Color.parseColor("#020C18")
        private val LIGHT_BG = Color.parseColor("#EAF3FA")
    }
}
