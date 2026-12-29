package com.example

import android.app.Application
import android.content.Context
import androidx.car.app.SessionInfo
import androidx.test.core.app.ApplicationProvider
import com.example.car.CyberMapsCarAppService
import com.example.car.CyberMapsCarSession
import com.example.data.CyberMapsConfig
import com.example.ui.mobile.CyberMapsViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `create CyberMapsViewModel safely without crashing`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = CyberMapsViewModel(app)
    assertNotNull(viewModel)
    assertEquals(CyberMapsConfig.BASE_URL, viewModel.uiState.value.currentUrl)
  }

  @Test
  fun `CyberMapsCarAppService returns session for default display`() {
    val service = Robolectric.buildService(CyberMapsCarAppService::class.java).create().get()
    val session = service.onCreateSession(SessionInfo.DEFAULT_SESSION_INFO)
    assertTrue(session is CyberMapsCarSession)
  }
}
