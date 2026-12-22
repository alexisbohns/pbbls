package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.render.stone.LitStone
import app.pbbls.android.core.ui.render.stone.rememberStonePressState
import com.android.tools.screenshot.PreviewTest

/**
 * The lit stone and its seal (#1122 Part 3): the gallery and the four seeds from
 * `SpineLabStones` (debug sources, shared with the Spine lab), at rest: nothing is
 * pressed, so the glint and the ripple draw nothing.
 */
@PreviewTest
@Preview(showBackground = true)
@Composable
fun LitStoneGalleryLight() {
    PebblesTheme { LitStoneGallery(pressable = false) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun LitStoneGalleryDark() {
    PebblesTheme { LitStoneGallery(pressable = false) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun LitStoneSeedsLight() {
    PebblesTheme { LitStoneSeeds(pressable = false) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun LitStoneSeedsDark() {
    PebblesTheme { LitStoneSeeds(pressable = false) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun LitStoneQuietRingsLight() {
    PebblesTheme { LitStoneQuietRings() }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun LitStoneQuietRingsNight() {
    PebblesTheme { LitStoneQuietRings() }
}

/** The real joy category palette, as `SpineFixtureWeek` carries it. */
private val joyPalette: EmotionPalette =
    requireNotNull(
        EmotionPalette.fromHex(
            primaryHex = "#A15C08FF",
            secondaryHex = "#CF8C39FF",
            lightHex = "#FAF6EAFF",
            surfaceHex = "#A15C081A",
            darkHex = "#201202FF",
            shadedHex = "#714006FF",
        ),
    )

/** A month milestone's stone: rings at 0.45, drawn past the stone's box rather than clipped to it. */
@Composable
private fun LitStoneQuietRings() {
    Column(
        modifier = Modifier.background(PebblesTheme.spine.colors.ground).padding(56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LitStone(
            valence = Valence.HIGHLIGHT_LARGE,
            palette = joyPalette,
            glyph = MomentPreviewFixtures.pebbleGlyph(),
            seed = UuidHash.fnv1a("0e9d8c7b-6a5f-4e3d-8c2b-1a0f9e8d7c6b"),
            press = rememberStonePressState(),
            width = 90.dp,
            rings = 0.45f,
        )
    }
}
