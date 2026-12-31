package app.pbbls.android.testing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo

/** [content] in a window that a sheet or a question takes the focus from: Robolectric leaves it where it was. */
@Composable
fun PageWindow(
    isFocused: Boolean,
    content: @Composable () -> Unit,
) {
    val real = LocalWindowInfo.current
    val focused by rememberUpdatedState(isFocused)
    val window =
        remember(real) {
            object : WindowInfo by real {
                override val isWindowFocused get() = focused
            }
        }
    CompositionLocalProvider(LocalWindowInfo provides window, content = content)
}
