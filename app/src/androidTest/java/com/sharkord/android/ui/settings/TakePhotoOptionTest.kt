package com.sharkord.android.ui.settings

import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.platform.app.InstrumentationRegistry
import com.sharkord.android.data.network.SharkordClient
import com.sharkord.android.ui.theme.SharkordTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TakePhotoOptionTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun restoredProfilePickerKeepsBannerTarget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.runOnUiThread { SharkordClient.initialize(context) }
        val restorer = StateRestorationTester(rule)
        restorer.setContent {
            SharkordTheme {
                Column {
                    ProfileTabContent(viewModel(), Color.White, Color.Black, Color.Black, Color.Blue) {}
                }
            }
        }
        rule.onNodeWithContentDescription("Change Banner").performClick()
        rule.onNodeWithText("Update Banner").assertExists()
        restorer.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Update Banner").assertExists()
    }

    @Test
    fun restoredCaptureDeliversOriginalUriOnce() = restoreCapture(success = true)

    @Test
    fun cancelledCaptureAfterRestoreDoesNotDeliverUri() = restoreCapture(success = false)

    private fun restoreCapture(success: Boolean) {
        val camera = TestCamera()
        val received = mutableListOf<Uri>()
        lateinit var launch: () -> Unit
        val restorer = StateRestorationTester(rule)
        restorer.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides camera) {
                launch = rememberTakePhotoLauncher { received.add(it) }
            }
        }

        rule.runOnIdle { launch() }
        val output = camera.output
        try {
            restorer.emulateSavedInstanceStateRestore()
            rule.runOnIdle { camera.finish(success) }
            restorer.emulateSavedInstanceStateRestore()
            rule.runOnIdle {
                assertEquals(if (success) listOf(output) else emptyList<Uri>(), received)
            }
        } finally {
            InstrumentationRegistry.getInstrumentation().targetContext.contentResolver.delete(output, null, null)
        }
    }

    /** Hold the camera result across restoration without opening another app or requiring hardware. */
    private class TestCamera : ActivityResultRegistry(), ActivityResultRegistryOwner {
        override val activityResultRegistry: ActivityResultRegistry get() = this
        lateinit var output: Uri
        private var captureCode = 0

        override fun <I, O> onLaunch(
            requestCode: Int,
            contract: ActivityResultContract<I, O>,
            input: I,
            options: ActivityOptionsCompat?
        ) {
            when (contract) {
                is ActivityResultContracts.RequestPermission -> dispatchResult(requestCode, true)
                is ActivityResultContracts.TakePicture -> {
                    captureCode = requestCode
                    output = input as Uri
                }
                else -> error("Unexpected activity result contract")
            }
        }

        fun finish(success: Boolean) {
            check(dispatchResult(captureCode, success))
        }
    }
}
