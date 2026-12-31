package app.pbbls.android.testing

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [PIXEL_TEST_SDK], application = android.app.Application::class)
class TopWindowFocusTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a sheet takes the focus from its page, and gives it back`() {
        compose.registerIdlingResource(TopWindowFocus())
        var hasSheet by mutableStateOf(false)
        var page: WindowInfo? = null
        var sheet: WindowInfo? = null
        compose.setContent {
            page = LocalWindowInfo.current
            if (hasSheet) ModalBottomSheet(onDismissRequest = {}) { sheet = LocalWindowInfo.current }
        }

        fun focused() = compose.runOnIdle { page?.isWindowFocused to sheet?.isWindowFocused }
        assertEquals(true to null, focused())
        hasSheet = true
        assertEquals(false to true, focused())
        hasSheet = false
        assertEquals(true, focused().first)
    }
}
