package com.example.car

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.location.Location
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import com.example.R
import com.example.data.Destination
import com.example.data.LocationSnapshot
import com.example.data.bearingBetween
import java.util.Locale
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Adaptive layout profile chosen automatically from the connected Android Auto head unit's
 * safe drawable area and DPI (supports Coolwalk split-screen cards, compact 7" radios,
 * standard 16:9/4:3 displays, ultrawide cockpit strips, and portrait vertical screens).
 */
private enum class CarHudLayoutMode {
    MINI_DASHBOARD,
    COMPACT,
    WIDE_LANDSCAPE,
    PORTRAIT,
    STANDARD,
}

private data class HudPalette(
    val bg: Int,
    val primary: Int,
    val primarySoft: Int,
    val primaryGrid: Int,
    val glowCenter: Int,
    val routeAccent: Int,
    val textPrimary: Int,
    val textMuted: Int,
    val badgeBg: Int,
    val badgeBorder: Int,
    val vehicleOutline: Int,
)

/**
 * Fully adaptive Canvas SurfaceCallback renderer for Android Auto.
 * Automatically adjusts scale, density (DPI), Day/Night palette, typography sizes,
 * badge widths, radar proportions, and pan bounds for every car head unit.
 */
class CyberMapsSurfaceRenderer(
    private val carContext: CarContext,
) : SurfaceCallback {

    private var surface: Surface? = null
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    private var surfaceWidth: Int = 0
    private var surfaceHeight: Int = 0
    private var surfaceDpi: Int = 160

    private var panOffsetX = 0f
    private var panOffsetY = 0f
    private var zoomScale = 1.0f // 0.5f .. 3.0f

    private var latestLocation: LocationSnapshot? = null
    private var activeDestination: Destination? = null
    private var isPanMode = false

    private var logoBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(carContext.resources, R.drawable.ic_cyber_maps_banner)
    }.getOrNull()

    private val darkPalette = HudPalette(
        bg = Color.parseColor("#020C18"),
        primary = Color.parseColor("#00E5FF"),
        primarySoft = Color.parseColor("#5500E5FF"),
        primaryGrid = Color.parseColor("#1F00E5FF"),
        glowCenter = Color.parseColor("#2E00E5FF"),
        routeAccent = Color.parseColor("#00E676"),
        textPrimary = Color.parseColor("#EBF7FF"),
        textMuted = Color.parseColor("#8AA8C5"),
        badgeBg = Color.parseColor("#CC071525"),
        badgeBorder = Color.parseColor("#5500E5FF"),
        vehicleOutline = Color.parseColor("#EBF7FF"),
    )

    private val lightPalette = HudPalette(
        bg = Color.parseColor("#EAF3FA"),
        primary = Color.parseColor("#006E8A"),
        primarySoft = Color.parseColor("#66006E8A"),
        primaryGrid = Color.parseColor("#26006E8A"),
        glowCenter = Color.parseColor("#2200A6CC"),
        routeAccent = Color.parseColor("#008A4B"),
        textPrimary = Color.parseColor("#071A2E"),
        textMuted = Color.parseColor("#3E5872"),
        badgeBg = Color.parseColor("#E6FFFFFF"),
        badgeBorder = Color.parseColor("#66006E8A"),
        vehicleOutline = Color.parseColor("#FFFFFF"),
    )

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dashedRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val vehicleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val vehiclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val vehicleOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val targetLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val targetPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    private val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val badgeRect = RectF()
    private val logoDestRect = RectF()

    init {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
    }

    fun updateState(
        location: LocationSnapshot?,
        destination: Destination?,
        panMode: Boolean,
    ) {
        latestLocation = location
        activeDestination = destination
        isPanMode = panMode
        renderFrame()
    }

    fun refreshThemeAndRedraw() {
        renderFrame()
    }

    fun zoomIn() {
        zoomScale = (zoomScale * 1.25f).coerceIn(0.5f, 3.0f)
        renderFrame()
    }

    fun zoomOut() {
        zoomScale = (zoomScale / 1.25f).coerceIn(0.5f, 3.0f)
        renderFrame()
    }

    fun recenter() {
        panOffsetX = 0f
        panOffsetY = 0f
        zoomScale = 1.0f
        renderFrame()
    }

    fun release() {
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(null)
        }
        logoBitmap?.recycle()
        logoBitmap = null
        surface = null
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        surface = surfaceContainer.surface
        surfaceWidth = surfaceContainer.width
        surfaceHeight = surfaceContainer.height
        surfaceDpi = surfaceContainer.dpi.takeIf { it > 0 }
            ?: carContext.resources.displayMetrics.densityDpi.takeIf { it > 0 }
            ?: 160
        clampPanOffset()
        renderFrame()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        this.visibleArea = visibleArea
        clampPanOffset()
        renderFrame()
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        this.stableArea = stableArea
        clampPanOffset()
        renderFrame()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        surface = null
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        panOffsetX -= distanceX
        panOffsetY -= distanceY
        clampPanOffset()
        renderFrame()
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        zoomScale = (zoomScale * scaleFactor).coerceIn(0.5f, 3.0f)
        renderFrame()
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        panOffsetX += velocityX * 0.08f
        panOffsetY += velocityY * 0.08f
        clampPanOffset()
        renderFrame()
    }

    private fun currentSafeRect(): Rect {
        val raw = stableArea ?: visibleArea ?: Rect(0, 0, surfaceWidth, surfaceHeight)
        return if (raw.width() > 20 && raw.height() > 20) {
            raw
        } else {
            Rect(0, 0, surfaceWidth, surfaceHeight)
        }
    }

    private fun clampPanOffset() {
        val safe = currentSafeRect()
        val maxX = safe.width() * 0.42f
        val maxY = safe.height() * 0.36f
        panOffsetX = panOffsetX.coerceIn(-maxX, maxX)
        panOffsetY = panOffsetY.coerceIn(-maxY, maxY)
    }

    private fun dpToPx(dp: Float): Float = dp * (surfaceDpi / 160f)

    private fun chooseLayoutMode(safeRect: Rect): CarHudLayoutMode {
        val density = (surfaceDpi / 160f).coerceAtLeast(0.75f)
        val widthDp = safeRect.width() / density
        val heightDp = safeRect.height() / density
        val aspect = safeRect.width().toFloat() / safeRect.height().coerceAtLeast(1).toFloat()

        return when {
            widthDp < 320f || heightDp < 230f -> CarHudLayoutMode.MINI_DASHBOARD
            aspect < 0.92f -> CarHudLayoutMode.PORTRAIT
            aspect >= 1.95f -> CarHudLayoutMode.WIDE_LANDSCAPE
            widthDp < 520f || heightDp < 360f -> CarHudLayoutMode.COMPACT
            else -> CarHudLayoutMode.STANDARD
        }
    }

    private fun applyPalette(palette: HudPalette, scaleFactor: Float) {
        gridPaint.color = palette.primaryGrid
        gridPaint.strokeWidth = dpToPx(1.0f * scaleFactor).coerceAtLeast(1.2f)

        ringPaint.color = palette.primarySoft
        ringPaint.strokeWidth = dpToPx(1.6f * scaleFactor).coerceAtLeast(1.8f)

        dashedRingPaint.color = palette.primaryGrid
        dashedRingPaint.strokeWidth = dpToPx(1.2f * scaleFactor).coerceAtLeast(1.4f)
        dashedRingPaint.pathEffect = DashPathEffect(
            floatArrayOf(dpToPx(7f * scaleFactor), dpToPx(6f * scaleFactor)),
            0f,
        )

        vehiclePaint.color = palette.primary
        vehicleOutlinePaint.color = palette.vehicleOutline
        vehicleOutlinePaint.strokeWidth = dpToPx(1.8f * scaleFactor).coerceAtLeast(2f)

        targetLinePaint.color = palette.routeAccent
        targetLinePaint.strokeWidth = dpToPx(2.8f * scaleFactor).coerceAtLeast(3f)
        targetLinePaint.pathEffect = DashPathEffect(
            floatArrayOf(dpToPx(10f * scaleFactor), dpToPx(6f * scaleFactor)),
            0f,
        )

        targetPinPaint.color = palette.routeAccent
        badgePaint.color = palette.badgeBg
        badgeBorderPaint.color = palette.badgeBorder
        badgeBorderPaint.strokeWidth = dpToPx(1.2f * scaleFactor).coerceAtLeast(1.4f)

        titlePaint.color = palette.textPrimary
        bodyPaint.color = palette.primary
        mutedPaint.color = palette.textMuted
    }

    fun renderFrame() {
        val currentSurface = surface ?: return
        if (!currentSurface.isValid || surfaceWidth <= 0 || surfaceHeight <= 0) return

        val canvas = runCatching { currentSurface.lockCanvas(null) }.getOrNull() ?: return
        try {
            drawHud(canvas)
        } finally {
            runCatching { currentSurface.unlockCanvasAndPost(canvas) }
        }
    }

    private fun drawHud(canvas: Canvas) {
        val palette = if (carContext.isDarkMode) darkPalette else lightPalette
        val safeRect = currentSafeRect()
        val mode = chooseLayoutMode(safeRect)

        // Adaptive typography & stroke scale relative to actual available space
        val minSafe = min(safeRect.width(), safeRect.height()).toFloat()
        val adaptiveUnit = (minSafe / dpToPx(360f)).coerceIn(0.68f, 1.38f)
        applyPalette(palette, adaptiveUnit)

        titlePaint.textSize = dpToPx(20f * adaptiveUnit)
        bodyPaint.textSize = dpToPx(14f * adaptiveUnit)
        mutedPaint.textSize = dpToPx(11.5f * adaptiveUnit)

        val badgeReserveBottom = when (mode) {
            CarHudLayoutMode.MINI_DASHBOARD -> dpToPx(36f * adaptiveUnit)
            CarHudLayoutMode.PORTRAIT -> dpToPx(74f * adaptiveUnit)
            CarHudLayoutMode.COMPACT -> dpToPx(56f * adaptiveUnit)
            else -> dpToPx(68f * adaptiveUnit)
        }

        // Keep radar focal point centered within unobstructed portion of safeRect
        val effectiveHeight = (safeRect.height() - badgeReserveBottom * 0.65f).coerceAtLeast(safeRect.height() * 0.6f)
        val cx = safeRect.exactCenterX() + panOffsetX
        val cy = safeRect.top + effectiveHeight * 0.5f + panOffsetY

        val radiusFactor = when (mode) {
            CarHudLayoutMode.MINI_DASHBOARD -> 0.40f
            CarHudLayoutMode.WIDE_LANDSCAPE -> 0.39f
            CarHudLayoutMode.PORTRAIT -> 0.36f
            else -> 0.37f
        }
        val baseRadius = (min(safeRect.width().toFloat(), effectiveHeight) * radiusFactor * zoomScale)
            .coerceAtLeast(dpToPx(40f))

        // 1. Day/Night background
        canvas.drawColor(palette.bg)

        // 2. Adaptive tactical grid
        val gridStep = (dpToPx(44f * adaptiveUnit) * zoomScale).coerceAtLeast(dpToPx(24f))
        var gx = ((cx % gridStep) + gridStep) % gridStep
        while (gx < surfaceWidth) {
            canvas.drawLine(gx, 0f, gx, surfaceHeight.toFloat(), gridPaint)
            gx += gridStep
        }
        var gy = ((cy % gridStep) + gridStep) % gridStep
        while (gy < surfaceHeight) {
            canvas.drawLine(0f, gy, surfaceWidth.toFloat(), gy, gridPaint)
            gy += gridStep
        }

        // 3. Center radial ambient glow
        val glowRadius = baseRadius.coerceAtLeast(dpToPx(44f))
        vehicleGlowPaint.shader = RadialGradient(
            cx,
            cy,
            glowRadius,
            palette.glowCenter,
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, glowRadius, vehicleGlowPaint)

        // 4. Radar rings & crosshairs
        canvas.drawCircle(cx, cy, baseRadius, ringPaint)
        canvas.drawCircle(cx, cy, baseRadius * 0.66f, dashedRingPaint)
        if (mode != CarHudLayoutMode.MINI_DASHBOARD) {
            canvas.drawCircle(cx, cy, baseRadius * 0.33f, dashedRingPaint)
        }
        val crossExtent = baseRadius * 1.12f
        canvas.drawLine(cx - crossExtent, cy, cx + crossExtent, cy, gridPaint)
        canvas.drawLine(cx, cy - crossExtent, cx, cy + crossExtent, gridPaint)

        // 5. Compass labels rotated by real GPS heading (hidden on tiny Coolwalk card to prevent clutter)
        val loc = latestLocation
        val heading = loc?.takeIf { it.hasBearing }?.bearingDeg ?: 0f
        if (mode != CarHudLayoutMode.MINI_DASHBOARD) {
            val compassOffset = dpToPx(16f * adaptiveUnit)
            val cardinals = listOf("N" to 0f, "O" to 90f, "S" to 180f, "W" to 270f)
            mutedPaint.textAlign = Paint.Align.CENTER
            for ((label, deg) in cardinals) {
                val rad = Math.toRadians((deg - heading - 90f).toDouble())
                val lx = cx + cos(rad).toFloat() * (baseRadius + compassOffset)
                val ly = cy + sin(rad).toFloat() * (baseRadius + compassOffset) + mutedPaint.textSize * 0.35f
                if (lx > safeRect.left + dpToPx(8f) && lx < safeRect.right - dpToPx(8f) &&
                    ly > safeRect.top + dpToPx(12f) && ly < safeRect.bottom - dpToPx(8f)
                ) {
                    canvas.drawText(label, lx, ly, mutedPaint)
                }
            }
        }

        // 6. Active destination bearing vector & beacon
        val dest = activeDestination
        if (dest != null && loc != null) {
            val results = FloatArray(1)
            Location.distanceBetween(loc.latitude, loc.longitude, dest.latitude, dest.longitude, results)
            val distanceMeters = results[0]
            val bearingToDest = bearingBetween(loc.latitude, loc.longitude, dest.latitude, dest.longitude)
            val relRad = Math.toRadians((bearingToDest - heading - 90f).toDouble())
            val clampedDist = (baseRadius * 0.90f).coerceAtLeast(dpToPx(28f))
            val tx = cx + cos(relRad).toFloat() * clampedDist
            val ty = cy + sin(relRad).toFloat() * clampedDist

            canvas.drawLine(cx, cy, tx, ty, targetLinePaint)
            canvas.drawCircle(tx, ty, dpToPx(7f * adaptiveUnit), targetPinPaint)
            canvas.drawCircle(tx, ty, dpToPx(13f * adaptiveUnit), ringPaint)

            if (mode != CarHudLayoutMode.MINI_DASHBOARD) {
                val distText = if (distanceMeters >= 1000f) {
                    String.format(Locale.GERMANY, "%.1f km", distanceMeters / 1000f)
                } else {
                    String.format(Locale.GERMANY, "%.0f m", distanceMeters)
                }
                bodyPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(distText, tx, ty - dpToPx(19f * adaptiveUnit), bodyPaint)
            }
        }

        // 7. Center vehicle chevron scaled to viewport
        val arrowSize = dpToPx(15f * adaptiveUnit).coerceIn(dpToPx(10f), dpToPx(26f))
        val path = Path().apply {
            moveTo(cx, cy - arrowSize * 1.25f)
            lineTo(cx + arrowSize * 0.85f, cy + arrowSize)
            lineTo(cx, cy + arrowSize * 0.45f)
            lineTo(cx - arrowSize * 0.85f, cy + arrowSize)
            close()
        }
        canvas.drawPath(path, vehiclePaint)
        canvas.drawPath(path, vehicleOutlinePaint)

        // 8. Adaptive telemetry & user logo badges measured against actual text width
        drawAdaptiveBadges(canvas, safeRect, mode, adaptiveUnit, loc, dest)
    }

    private fun drawAdaptiveBadges(
        canvas: Canvas,
        safeRect: Rect,
        mode: CarHudLayoutMode,
        unit: Float,
        loc: LocationSnapshot?,
        dest: Destination?,
    ) {
        val margin = dpToPx(12f * unit)
        val padH = dpToPx(12f * unit)
        val padV = dpToPx(8f * unit)
        val radius = dpToPx(12f * unit)

        val speedStr = if (loc != null) {
            String.format(Locale.GERMANY, "%.0f km/h", loc.speedKmh)
        } else {
            "-- km/h"
        }

        if (mode == CarHudLayoutMode.MINI_DASHBOARD) {
            // Single compact pill centered at the bottom for Coolwalk split-screen cards
            bodyPaint.textAlign = Paint.Align.CENTER
            val pillW = (bodyPaint.measureText(speedStr) + padH * 2f).coerceAtMost(safeRect.width() - margin * 2f)
            val pillH = bodyPaint.textSize + padV * 1.5f
            val left = safeRect.exactCenterX() - pillW * 0.5f
            val top = safeRect.bottom - pillH - margin * 0.7f
            badgeRect.set(left, top, left + pillW, top + pillH)
            canvas.drawRoundRect(badgeRect, pillH * 0.5f, pillH * 0.5f, badgePaint)
            canvas.drawRoundRect(badgeRect, pillH * 0.5f, pillH * 0.5f, badgeBorderPaint)
            canvas.drawText(
                speedStr,
                badgeRect.centerX(),
                badgeRect.centerY() + bodyPaint.textSize * 0.35f,
                bodyPaint,
            )
            return
        }

        val subLabel = when {
            isPanMode -> "Verschieben"
            loc != null -> String.format(Locale.GERMANY, "±%.0f m • %.0f°", loc.accuracyMeters, loc.bearingDeg)
            else -> "Warte auf GPS"
        }

        val speedW = maxOf(titlePaint.measureText(speedStr), mutedPaint.measureText(subLabel)) + padH * 2f
        val badgeH = titlePaint.textSize + mutedPaint.textSize + padV * 2.2f
        val blLeft = safeRect.left + margin
        val blTop = safeRect.bottom - badgeH - margin
        val maxLeftW = (safeRect.width() - margin * 2f).coerceAtLeast(dpToPx(90f))
        val clampedSpeedW = speedW.coerceAtMost(maxLeftW)

        if (blTop > safeRect.top + dpToPx(20f)) {
            badgeRect.set(blLeft, blTop, blLeft + clampedSpeedW, blTop + badgeH)
            canvas.drawRoundRect(badgeRect, radius, radius, badgePaint)
            canvas.drawRoundRect(badgeRect, radius, radius, badgeBorderPaint)

            titlePaint.textAlign = Paint.Align.LEFT
            mutedPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(speedStr, blLeft + padH, blTop + padV + titlePaint.textSize * 0.85f, titlePaint)
            canvas.drawText(subLabel, blLeft + padH, blTop + badgeH - padV * 0.85f, mutedPaint)
        }

        // Secondary brand / destination badge with user's uploaded Cyber Maps X logo (only if ample room)
        val gap = dpToPx(12f * unit)
        val availableRightW = safeRect.right - (blLeft + clampedSpeedW + gap) - margin
        val brandStatus = dest?.name?.take(18) ?: String.format(Locale.GERMANY, "Zoom %.1fx", zoomScale)
        val logo = logoBitmap
        val logoAspect = if (logo != null && logo.height > 0) logo.width.toFloat() / logo.height.toFloat() else 1.8f
        val targetLogoH = (badgeH - padV * 1.8f).coerceAtLeast(dpToPx(18f))
        val targetLogoW = targetLogoH * logoAspect
        val textColW = mutedPaint.measureText(brandStatus)
        val desiredRightW = padH + targetLogoW + dpToPx(10f * unit) + textColW + padH

        if (mode != CarHudLayoutMode.PORTRAIT && availableRightW >= desiredRightW.coerceAtMost(dpToPx(170f)) &&
            blTop > safeRect.top + dpToPx(20f)
        ) {
            val brW = desiredRightW.coerceAtMost(availableRightW)
            val brLeft = safeRect.right - brW - margin
            badgeRect.set(brLeft, blTop, brLeft + brW, blTop + badgeH)
            canvas.drawRoundRect(badgeRect, radius, radius, badgePaint)
            canvas.drawRoundRect(badgeRect, radius, radius, badgeBorderPaint)

            var textStartX = brLeft + padH
            if (logo != null) {
                val logoLeft = brLeft + padH
                val logoTop = blTop + (badgeH - targetLogoH) * 0.5f
                logoDestRect.set(logoLeft, logoTop, logoLeft + targetLogoW, logoTop + targetLogoH)
                canvas.drawBitmap(logo, null, logoDestRect, bitmapPaint)
                textStartX = logoLeft + targetLogoW + dpToPx(10f * unit)
            }

            if (brLeft + brW - textStartX > dpToPx(40f)) {
                mutedPaint.textAlign = Paint.Align.LEFT
                canvas.drawText(
                    brandStatus,
                    textStartX,
                    badgeRect.centerY() + mutedPaint.textSize * 0.35f,
                    mutedPaint,
                )
            }
        }
    }
}
