package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.features.path.card.BareMomentPage
import app.pbbls.android.features.path.card.PebbleCard
import com.android.tools.screenshot.PreviewTest

/*
 * The held card (#1135) alone on a 412 dp phone, in Paper and Night; what the pebble carries besides is the page's, under
 * it (`PebbleDetailScreenshots`). Then the bare moment.
 */

/** F1: the photo field, five souls named, the leaf. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412)
@Composable
fun PebbleCardF1RectoLight() {
    PebblesTheme { CardOnGround(PebbleCardFixtures.f1, PebbleCardFixtures.ROOFTOP_RATIO) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleCardF1RectoNight() {
    PebblesTheme { CardOnGround(PebbleCardFixtures.f1, PebbleCardFixtures.ROOFTOP_RATIO) }
}

/** F1 in French: the locale's full dateline, "jeudi 8 octobre 2026 · 21:00". */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, locale = "fr")
@Composable
fun PebbleCardF1RectoFrenchLight() {
    PebblesTheme { CardOnGround(PebbleCardFixtures.f1, PebbleCardFixtures.ROOFTOP_RATIO) }
}

/** F3: no photo, so the slip carries the name; nobody with it. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412)
@Composable
fun PebbleCardF3RectoLight() {
    PebblesTheme { CardOnGround(PebbleCardFixtures.f3, ratio = null) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PebbleCardF3RectoNight() {
    PebblesTheme { CardOnGround(PebbleCardFixtures.f3, ratio = null) }
}

/** The card alone on the page's ground; the photo is unsigned, so the field shows its tint. */
@Composable
private fun CardOnGround(
    detail: MomentDetail,
    ratio: Float?,
) {
    val colors = PebblesTheme.spine.colors
    Box(Modifier.background(colors.ground).padding(vertical = 16.dp)) {
        PebbleCard(
            detail = detail,
            palette =
                detail.pebble
                    ?.emotion
                    ?.id
                    ?.let(PebbleCardFixtures.palettes::get),
            ratio = ratio,
            photoUrl = null,
            thumbUrl = null,
            soulsById = PebbleCardFixtures.soulsById,
            zone = PebbleCardFixtures.zone,
        )
    }
}

/** F4, a bare moment with words and no photo: its object, unsealed, then the words and the place. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412)
@Composable
fun BareMomentLight() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun BareMomentNight() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4) }
}

/** "Pas encore un galet", "En faire un galet". */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, locale = "fr")
@Composable
fun BareMomentFrench() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4) }
}

/** With a photo, on the proposed object; unsigned here, so it holds its bed. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412)
@Composable
fun BareMomentPhotoLight() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4Photo, PebbleCardFixtures.ROOFTOP_RATIO) }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 412, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun BareMomentPhotoNight() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4Photo, PebbleCardFixtures.ROOFTOP_RATIO) }
}

/** French at 2x on a 360 dp phone: the object keeps its frame and the place wraps its sentence. */
@PreviewTest
@Preview(showBackground = true, widthDp = 360, locale = "fr", fontScale = 2f)
@Composable
fun BareMomentLargeFontFrench() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4) }
}

/** The bare page of a moment whose Complete answers are kept on the device: "You started this", Continue (D14). */
@PreviewTest
@Preview(showBackground = true, widthDp = 360)
@Preview(name = "fr", showBackground = true, widthDp = 360, locale = "fr")
@Composable
fun BareMomentDraft() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4.copy(description = null), hasDraft = true) }
}

/** A moment with no words: "Add a few words" under the button (D14). */
@PreviewTest
@Preview(showBackground = true, widthDp = 360)
@Preview(name = "dark", showBackground = true, widthDp = 360, uiMode = UI_MODE_NIGHT_YES)
@PreviewLargeFont
@Composable
fun BareMomentWordsOffered() {
    PebblesTheme { BareOnGround(PebbleCardFixtures.f4.copy(description = null), onAddWords = {}) }
}

@Composable
private fun BareOnGround(
    detail: MomentDetail,
    ratio: Float? = null,
    hasDraft: Boolean = false,
    onAddWords: (() -> Unit)? = null,
) {
    val colors = PebblesTheme.spine.colors
    Box(Modifier.background(colors.ground).padding(vertical = 16.dp)) {
        BareMomentPage(
            detail = detail,
            ratio = ratio,
            soulsById = PebbleCardFixtures.soulsById,
            onComplete = {},
            hasDraft = hasDraft,
            onAddWords = onAddWords,
            voice = null,
        )
    }
}
