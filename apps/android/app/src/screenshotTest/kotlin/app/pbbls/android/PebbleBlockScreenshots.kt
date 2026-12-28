package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.card.block.PebbleBlock
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import com.android.tools.screenshot.PreviewTest

/*
 * The pebble block alone at the card's width on the page ground of a 393 dp phone, at 2x, so each render stands beside
 * its iOS picture (`PebbleBlockReferences`): the filled box, the empty one, the three kinds in another ink, long domain
 * names, a payload with five domains, no reference domains yet, and right to left.
 */

private const val PHONE = "spec:width=393dp,height=640dp,dpi=320"

private val JOY = EmotionRef("3ffd6ca6-e033-6926-fa1f-ddf8f90bfd8c", "joyful", "Joy")
private val FEAR = EmotionRef("8b2993f3-4043-7bdf-388d-c0e3d5c96f02", "scared", "Fear")

private val friends = DomainRef(PebbleCardFixtures.friends.id, "friends", "Friends")
private val work = DomainRef(PebbleCardFixtures.work.id, "work", "Work")

private val longNames =
    listOf(
        DomainRef(PebbleCardFixtures.friends.id, "custom-1", "développement personnel"),
        DomainRef(PebbleCardFixtures.work.id, "custom-2", "santé mentale"),
        DomainRef(PebbleCardFixtures.community.id, "custom-3", "vie de famille"),
    )

private val wave = PebbleGlyph("glyph", strokes = listOf(GlyphStroke("M 20,100 Q 100,20 180,100", 6.0)), viewBox = "0 0 200 200")

private fun pebble(
    valence: Valence = Valence.HIGHLIGHT_MEDIUM,
    emotion: EmotionRef = JOY,
    domains: List<DomainRef> = listOf(friends, work),
) = MomentPebble(
    id = "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a01",
    intensity = valence.intensity,
    positiveness = valence.positiveness,
    visibility = Visibility.PRIVATE,
    emotion = emotion,
    glyph = wave,
    domains = domains,
)

@Composable
private fun Block(
    pebble: MomentPebble?,
    palette: EmotionPalette? = PebbleCardFixtures.joyPalette,
    domains: List<Domain> = PebbleCardFixtures.domains,
) {
    PebblesTheme {
        Box(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            PebbleBlock(PebbleBlockContent.of(pebble), pebble, palette, listOf("joy"), domains, CardLayout.cardWidth(393.dp))
        }
    }
}

/** Paper and Night. */
@Preview(name = "paper", device = PHONE, showBackground = true)
@Preview(name = "night", device = PHONE, showBackground = true, uiMode = UI_MODE_NIGHT_YES)
private annotation class PaperAndNight

@PreviewTest
@PaperAndNight
@Composable
fun BlockFilled() {
    Block(pebble())
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockEmpty() {
    Block(pebble = null, palette = null)
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockHighlightSmall() {
    Block(pebble(Valence.HIGHLIGHT_SMALL, FEAR), PebbleCardFixtures.fearPalette)
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockNeutralMedium() {
    Block(pebble(Valence.NEUTRAL_MEDIUM, FEAR), PebbleCardFixtures.fearPalette)
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockLowlightLarge() {
    Block(pebble(Valence.LOWLIGHT_LARGE, FEAR), PebbleCardFixtures.fearPalette)
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockLongDomainNames() {
    Block(pebble(Valence.HIGHLIGHT_LARGE, domains = longNames))
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockFiveDomains() {
    Block(pebble(domains = longNames.take(1) + listOf(friends, work) + longNames.drop(1)))
}

@PreviewTest
@PaperAndNight
@Composable
fun BlockNoReferenceDomains() {
    Block(pebble(), domains = emptyList())
}

@PreviewTest
@Preview(name = "fs2", device = PHONE, showBackground = true, fontScale = 2f)
@Composable
fun BlockLargeFont() {
    Block(pebble(Valence.HIGHLIGHT_LARGE, domains = longNames))
}

@PreviewTest
@Preview(name = "fs2", device = PHONE, showBackground = true, fontScale = 2f)
@Composable
fun BlockEmptyLargeFont() {
    Block(pebble = null, palette = null)
}

@PreviewTest
@Preview(name = "fr", device = PHONE, showBackground = true, locale = "fr")
@Composable
fun BlockFrench() {
    Block(pebble())
}

@PreviewTest
@Preview(name = "fr-long", device = PHONE, showBackground = true, locale = "fr")
@Composable
fun BlockFrenchLongNames() {
    Block(pebble(domains = longNames))
}

@PreviewTest
@Preview(name = "rtl", device = PHONE, showBackground = true)
@Composable
fun BlockRightToLeft() {
    PebblesTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { Block(pebble()) }
    }
}
