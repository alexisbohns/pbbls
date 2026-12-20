package app.pbbls.android.features.path.objects.forms

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Density

/**
 * An object's frame: the font scale pinned to 1, so the object keeps one size
 * whatever the user's text size (it is a picture with one TalkBack label, not
 * text to reflow). Content as given.
 */
@Composable
fun ObjectFrame(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val pinned = Density(density.density, fontScale = 1f)
    CompositionLocalProvider(LocalDensity provides pinned, content = content)
}

/** The object read as one picture: its parts cleared, [label] as its description, role Image. */
fun Modifier.objectImage(label: String): Modifier =
    clearAndSetSemantics {
        contentDescription = label
        role = Role.Image
    }
