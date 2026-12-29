package com.example

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.HandshakeInfo
import androidx.car.app.SessionInfo
import androidx.car.app.SurfaceContainer
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.testing.TestCarContext
import androidx.car.app.testing.TestAppManager
import androidx.car.app.versioning.CarAppApiLevels
import androidx.test.core.app.ApplicationProvider
import com.example.car.CyberMapsCarAppService
import com.example.car.CyberMapsCarNavigationScreen
import com.example.car.CyberMapsCarSession
import com.example.car.CyberMapsSurfaceRenderer
import com.example.data.CyberMapsConfig
import com.example.data.CyberMapsNavigationState
import com.example.data.Destination
import com.example.data.LocationSnapshot
import com.example.data.LocationStatus
import com.example.data.LocationTracker
import com.example.data.MapRenderState
import com.example.data.WebNavigationDecision
import com.example.data.WebViewSecurityPolicy
import com.example.ui.mobile.CyberMapsViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CyberMapsAndroidAutoTest {

    private lateinit var app: Application
    private lateinit var locationTracker: LocationTracker

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        CyberMapsNavigationState.resetForTests()
        LocationTracker.resetInstanceForTests()
        locationTracker = LocationTracker.getInstance(app)
    }

    @After
    fun tearDown() {
        LocationTracker.resetInstanceForTests()
        CyberMapsNavigationState.resetForTests()
    }

    @Test
    fun `manifest declares CyberMapsCarAppService permissions and automotive descriptor`() {
        val pm = app.packageManager
        val pkgName = app.packageName

        val pkgInfo = pm.getPackageInfo(
            pkgName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_META_DATA or PackageManager.GET_SERVICES,
        )
        val requestedPermissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "Missing NAVIGATION_TEMPLATES permission",
            requestedPermissions.contains("androidx.car.app.NAVIGATION_TEMPLATES"),
        )
        assertTrue(
            "Missing ACCESS_SURFACE permission",
            requestedPermissions.contains("androidx.car.app.ACCESS_SURFACE"),
        )
        assertTrue(
            "Missing ACCESS_FINE_LOCATION permission",
            requestedPermissions.contains(Manifest.permission.ACCESS_FINE_LOCATION),
        )
        assertTrue(
            "Missing INTERNET permission",
            requestedPermissions.contains(Manifest.permission.INTERNET),
        )

        val appMeta = pm.getApplicationInfo(pkgName, PackageManager.GET_META_DATA).metaData
        assertNotNull("Application metadata must exist", appMeta)
        val autoDescRes = appMeta.getInt("com.google.android.gms.car.application", 0)
        assertTrue("automotive_app_desc metadata resource must be configured", autoDescRes != 0)
        assertEquals(R.xml.automotive_app_desc, autoDescRes)
        assertTrue(
            "minCarApiLevel must be >= 1",
            appMeta.getInt("androidx.car.app.minCarApiLevel", 0) >= 1,
        )

        val serviceIntent = Intent(CarAppService.SERVICE_INTERFACE).apply {
            setPackage(pkgName)
            addCategory("androidx.car.app.category.NAVIGATION")
        }
        val resolved = pm.queryIntentServices(serviceIntent, PackageManager.GET_META_DATA)
        assertTrue(
            "CyberMapsCarAppService must resolve for CarAppService + NAVIGATION category",
            resolved.any { it.serviceInfo.name == CyberMapsCarAppService::class.java.name },
        )

        val serviceInfo = pm.getServiceInfo(
            ComponentName(pkgName, CyberMapsCarAppService::class.java.name),
            0,
        )
        assertTrue("CyberMapsCarAppService must be exported", serviceInfo.exported)
    }

    @Test
    fun `CyberMapsCarAppService creates session and host validator`() {
        val service = Robolectric.buildService(CyberMapsCarAppService::class.java).create().get()
        val validator = service.createHostValidator()
        assertNotNull(validator)

        val session = service.onCreateSession(SessionInfo.DEFAULT_SESSION_INFO)
        assertTrue(session is CyberMapsCarSession)
    }

    @Test
    fun `LocationTracker prevents duplicate listeners across phone and car consumers`() {
        shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        locationTracker.startUpdates(LocationTracker.CONSUMER_PHONE)
        locationTracker.startUpdates(LocationTracker.CONSUMER_PHONE)
        locationTracker.startUpdates(LocationTracker.CONSUMER_CAR)

        assertEquals(2, locationTracker.activeConsumerCount())
        assertTrue(locationTracker.isListenerRegistered())
        assertEquals(1, locationTracker.registrationCountForTests)

        locationTracker.stopUpdates(LocationTracker.CONSUMER_PHONE)
        assertEquals(1, locationTracker.activeConsumerCount())
        assertTrue("Listener must remain active while car consumer is active", locationTracker.isListenerRegistered())

        locationTracker.stopUpdates(LocationTracker.CONSUMER_CAR)
        assertEquals(0, locationTracker.activeConsumerCount())
        assertFalse("Listener must be unregistered when no consumers remain", locationTracker.isListenerRegistered())
    }

    @Test
    fun `LocationTracker reports PERMISSION_DENIED when runtime permission missing`() {
        shadowOf(app).denyPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        locationTracker.startUpdates(LocationTracker.CONSUMER_CAR)
        assertEquals(LocationStatus.PERMISSION_DENIED, locationTracker.status.value)
        assertFalse(locationTracker.isListenerRegistered())
    }

    @Test
    fun `CyberMapsNavigationState synchronizes destination query and map states`() {
        val dest = Destination(
            name = "Berlin Hbf",
            address = "Europaplatz 1, Berlin",
            latitude = 52.5251,
            longitude = 13.3694,
        )
        CyberMapsNavigationState.setPendingSearchQuery("Berlin Hbf")
        assertEquals("Berlin Hbf", CyberMapsNavigationState.pendingSearchQuery.value)

        CyberMapsNavigationState.setDestination(dest)
        assertEquals(dest, CyberMapsNavigationState.activeDestination.value)
        assertNull(CyberMapsNavigationState.pendingSearchQuery.value)

        CyberMapsNavigationState.updateCarMapState(MapRenderState.ERROR, "Network lost")
        assertEquals(MapRenderState.ERROR, CyberMapsNavigationState.carMapState.value)
        assertEquals("Network lost", CyberMapsNavigationState.carMapError.value)

        CyberMapsNavigationState.updateCarMapState(MapRenderState.READY)
        assertEquals(MapRenderState.READY, CyberMapsNavigationState.carMapState.value)
        assertNull(CyberMapsNavigationState.carMapError.value)

        CyberMapsNavigationState.updatePhoneMapState(MapRenderState.READY)
        assertEquals(MapRenderState.READY, CyberMapsNavigationState.phoneMapState.value)

        CyberMapsNavigationState.clearDestination()
        assertNull(CyberMapsNavigationState.activeDestination.value)
    }

    @Test
    fun `WebViewSecurityPolicy enforces HTTPS and scheme restrictions`() {
        val baseUri = Uri.parse(CyberMapsConfig.BASE_URL)
        assertEquals(
            WebNavigationDecision.AllowInWebView,
            WebViewSecurityPolicy.evaluateUrl(baseUri, allowExternalSchemes = false),
        )
        assertEquals(
            WebNavigationDecision.AllowInWebView,
            WebViewSecurityPolicy.evaluateUrl(baseUri, allowExternalSchemes = true),
        )

        val httpUri = Uri.parse("http://cybermaps-x.base44.app")
        assertEquals(
            WebNavigationDecision.Block,
            WebViewSecurityPolicy.evaluateUrl(httpUri, allowExternalSchemes = false),
        )
        assertTrue(
            WebViewSecurityPolicy.evaluateUrl(httpUri, allowExternalSchemes = true) is WebNavigationDecision.OpenExternally,
        )

        val geoUri = Uri.parse("geo:52.5200,13.4050?q=Berlin")
        assertEquals(
            WebNavigationDecision.Block,
            WebViewSecurityPolicy.evaluateUrl(geoUri, allowExternalSchemes = false),
        )
        assertTrue(
            WebViewSecurityPolicy.evaluateUrl(geoUri, allowExternalSchemes = true) is WebNavigationDecision.OpenExternally,
        )

        for (blocked in listOf("file:///etc/passwd", "javascript:alert(1)", "content://media/1", "data:text/html,hi")) {
            val uri = Uri.parse(blocked)
            assertEquals(
                "Expected $blocked to be blocked on phone",
                WebNavigationDecision.Block,
                WebViewSecurityPolicy.evaluateUrl(uri, allowExternalSchemes = true),
            )
            assertEquals(
                "Expected $blocked to be blocked on car",
                WebNavigationDecision.Block,
                WebViewSecurityPolicy.evaluateUrl(uri, allowExternalSchemes = false),
            )
        }
    }

    @Test
    fun `CyberMapsSurfaceRenderer handles invalid surface areas gestures and idempotent release`() {
        val testCarContext = TestCarContext.createCarContext(app)
        val renderer = CyberMapsSurfaceRenderer(testCarContext, locationTracker)
        val testAppManager = testCarContext.getCarService(AppManager::class.java) as TestAppManager
        assertNotNull("SurfaceCallback must be registered on AppManager", testAppManager.surfaceCallback)

        val visible = Rect(16, 80, 784, 464)
        val stable = Rect(32, 96, 768, 448)
        renderer.onVisibleAreaChanged(visible)
        renderer.onStableAreaChanged(stable)
        assertEquals(visible, renderer.currentVisibleArea)
        assertEquals(stable, renderer.currentStableArea)

        val invalidContainer = SurfaceContainer(null, 0, 0, 0)
        renderer.onSurfaceAvailable(invalidContainer)
        assertEquals(MapRenderState.NO_SURFACE, CyberMapsNavigationState.carMapState.value)
        assertFalse(renderer.hasVirtualDisplay)
        assertFalse(renderer.hasPresentation)
        assertFalse(renderer.hasWebView)

        // Gestures without attached WebView must be safe no-ops
        renderer.onScroll(10f, -12f)
        renderer.onFling(100f, -80f)
        renderer.onScale(400f, 240f, 1.25f)
        renderer.onClick(400f, 240f)
        renderer.zoomIn()
        renderer.zoomOut()

        renderer.onSurfaceDestroyed(invalidContainer)
        assertEquals(MapRenderState.NO_SURFACE, CyberMapsNavigationState.carMapState.value)

        renderer.release()
        renderer.release() // Idempotent
        assertNull("SurfaceCallback must be cleared on release", testAppManager.surfaceCallback)
    }

    @Test
    fun `CyberMapsCarNavigationScreen returns valid NavigationTemplate without fake ETA`() {
        val testCarContext = TestCarContext.createCarContext(app).apply {
            updateHandshakeInfo(HandshakeInfo("com.google.android.projection.gearhead", CarAppApiLevels.LEVEL_2))
        }
        val renderer = CyberMapsSurfaceRenderer(testCarContext, locationTracker)
        val screen = CyberMapsCarNavigationScreen(testCarContext, renderer, locationTracker)

        // Seed real stationary GPS fix (no speed -> ETA must stay UNKNOWN, not fabricated)
        val dest = Destination(
            name = "Brandenburger Tor",
            address = "Pariser Platz, Berlin",
            latitude = 52.5163,
            longitude = 13.3777,
        )
        CyberMapsNavigationState.setDestination(dest)

        val baseTemplate = screen.onGetTemplate() as NavigationTemplate
        assertNotNull("API Level 2+ should expose mapActionStrip", baseTemplate.mapActionStrip)

        // Simulate real location without speed on LocationTracker via location provider
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val locationManager = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locationManager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
        val fix = Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 52.5200
            longitude = 13.4050
            time = System.currentTimeMillis()
            accuracy = 5f
            // Deliberately do NOT set speed
        }
        locationTracker.startUpdates(LocationTracker.CONSUMER_CAR)
        shadowOf(locationManager).simulateLocation(fix)
        shadowOf(Looper.getMainLooper()).idle()

        val snapshot: LocationSnapshot? = locationTracker.location.value
        assertNotNull(snapshot)
        assertFalse(snapshot!!.hasSpeed)

        // Recreate screen so initial state picks up the stationary GPS fix
        val navScreen = CyberMapsCarNavigationScreen(testCarContext, renderer, locationTracker)
        val navTemplate = navScreen.onGetTemplate() as NavigationTemplate
        val estimate = navTemplate.destinationTravelEstimate
        assertNotNull("TravelEstimate should be built when destination and GPS fix exist", estimate)
        assertEquals(
            "Stationary/no-speed GPS fix must report REMAINING_TIME_UNKNOWN instead of fake ETA",
            TravelEstimate.REMAINING_TIME_UNKNOWN,
            estimate!!.remainingTimeSeconds,
        )

        // Verify uninitialized API level falls back cleanly to API level 1 without throwing
        val uninitializedContext = TestCarContext.createCarContext(app)
        val fallbackRenderer = CyberMapsSurfaceRenderer(uninitializedContext, locationTracker)
        val fallbackScreen = CyberMapsCarNavigationScreen(uninitializedContext, fallbackRenderer, locationTracker)
        val fallbackTemplate = fallbackScreen.onGetTemplate() as NavigationTemplate
        assertNull("API Level 1 fallback should omit mapActionStrip", fallbackTemplate.mapActionStrip)

        fallbackRenderer.release()
        renderer.release()
    }

    @Test
    fun `CyberMapsViewModel handles geo intent and renderer crash safely`() {
        val viewModel = CyberMapsViewModel(app)
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:48.1372,11.5756?q=Marienplatz"))
        viewModel.handleIncomingIntent(geoIntent)
        val dest = viewModel.uiState.value.activeDestination
        assertNotNull(dest)
        assertEquals(48.1372, dest!!.latitude, 0.0001)
        assertEquals(11.5756, dest.longitude, 0.0001)

        viewModel.onRendererGone("WebGL renderer terminated")
        assertTrue(viewModel.uiState.value.isPageError)
        assertEquals(MapRenderState.RENDER_PROCESS_GONE, CyberMapsNavigationState.phoneMapState.value)

        viewModel.syncCarMapState(MapRenderState.READY)
        assertEquals(MapRenderState.READY, viewModel.uiState.value.carMapState)
    }
}
