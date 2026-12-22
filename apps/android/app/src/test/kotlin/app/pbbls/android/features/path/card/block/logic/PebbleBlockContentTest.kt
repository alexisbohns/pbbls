package app.pbbls.android.features.path.card.block.logic

import android.app.Application
import android.content.res.Resources
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Locale

/** Port of iOS `PebbleBlockContentTests`, plus the English reading. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "fr")
class PebbleBlockContentTest {
    private val fr = Locale.FRANCE
    private val res: Resources get() = RuntimeEnvironment.getApplication().resources

    private fun pebble(
        polarity: ValencePolarity = ValencePolarity.NEUTRAL,
        size: ValenceSizeGroup = ValenceSizeGroup.SMALL,
        domains: Int = 0,
        refs: List<DomainRef> = (0 until domains).map { DomainRef("d$it", "domain-$it", "Domain $it") },
    ) = MomentPebble(
        id = "p1",
        intensity =
            when (size) {
                ValenceSizeGroup.SMALL -> 1
                ValenceSizeGroup.MEDIUM -> 2
                ValenceSizeGroup.LARGE -> 3
            },
        positiveness =
            when (polarity) {
                ValencePolarity.LOWLIGHT -> -1
                ValencePolarity.NEUTRAL -> 0
                ValencePolarity.HIGHLIGHT -> 1
            },
        visibility = Visibility.PRIVATE,
        emotion = EmotionRef("e1", "angry", "Angry"),
        domains = refs,
    )

    private fun value(
        cell: PebbleBlockCell,
        content: PebbleBlockContent,
        locale: Locale = fr,
    ) = PebbleBlockWords.value(cell, content, res, locale)

    private fun label(
        cell: PebbleBlockCell,
        content: PebbleBlockContent,
        locale: Locale = fr,
    ) = PebbleBlockWords.accessibilityLabel(cell, content, res, locale)

    @Test
    fun filledWords() {
        val content = PebbleBlockContent.of(pebble(ValencePolarity.HIGHLIGHT, ValenceSizeGroup.MEDIUM))
        assertEquals("positif", value(PebbleBlockCell.POLARITY, content))
        assertEquals("de la semaine", value(PebbleBlockCell.INTENSITY, content))
        assertEquals("colère", value(PebbleBlockCell.EMOTION, content))
        assertNull(value(PebbleBlockCell.STONE, content))
    }

    @Test
    fun anUnmappedEmotionKeepsItsNameInLowercase() {
        val content =
            PebbleBlockContent.of(pebble().copy(emotion = EmotionRef("e2", "not-mapped", "Émerveillement")))
        assertEquals("émerveillement", value(PebbleBlockCell.EMOTION, content))
    }

    @Test
    fun intensityKeepsDayWeekMonth() {
        val words =
            ValenceSizeGroup.entries.map {
                value(PebbleBlockCell.INTENSITY, PebbleBlockContent.of(pebble(size = it)))
            }
        assertEquals(listOf("du jour", "de la semaine", "du mois"), words)
    }

    @Test
    fun emptyAsks() {
        assertEquals(
            listOf("une pierre", "laquelle ?", "lesquels ?", "quel sens ?", "de quand ?"),
            PebbleBlockCell.entries.map { value(it, PebbleBlockContent.EMPTY) },
        )
    }

    @Test
    fun threeDomainsAtMost() {
        val domains = PebbleBlockContent.of(pebble(domains = 5)).domains
        assertEquals(listOf("d0", "d1", "d2"), domains.map { it.id })
    }

    @Test
    fun pebbleWithoutDomainsAsksNothing() {
        val content = PebbleBlockContent.of(pebble(domains = 0))
        assertNull(value(PebbleBlockCell.DOMAINS, content))
        assertEquals("Domaines", label(PebbleBlockCell.DOMAINS, content))
    }

    @Test
    fun cellReadsLabelThenValue() {
        val content = PebbleBlockContent.of(pebble(ValencePolarity.HIGHLIGHT, ValenceSizeGroup.SMALL))
        assertEquals("Polarité, positif", label(PebbleBlockCell.POLARITY, content))
    }

    @Test
    fun figures() {
        assertEquals(ValencePolarity.HIGHLIGHT, BlockFigures.POLARITY_STACK.first())
        assertEquals(
            listOf(ValencePolarity.NEUTRAL),
            BlockFigures.POLARITY_STACK.filter { BlockFigures.inks(it, ValencePolarity.NEUTRAL) },
        )
        assertEquals(ValenceSizeGroup.entries.toList(), BlockFigures.INTENSITY_ROW)
        assertFalse(BlockFigures.INTENSITY_ROW.any { BlockFigures.inks(it, null) })
    }

    @Test
    fun nilPebbleIsEmpty() {
        assertEquals(PebbleBlockContent.EMPTY, PebbleBlockContent.of(null))
        assertTrue(PebbleBlockContent.EMPTY.isEmpty)
        assertNull(PebbleBlockContent.EMPTY.polarity)
        assertNull(PebbleBlockContent.EMPTY.intensity)
        assertFalse(PebbleBlockContent.of(pebble()).isEmpty)
    }

    @Test
    fun emptyStoneReadsAsAuthored() {
        assertEquals("Une pierre", label(PebbleBlockCell.STONE, PebbleBlockContent.EMPTY))
        assertNull(PebbleBlockWords.labelRes(PebbleBlockCell.STONE))
        assertNotNull(PebbleBlockWords.labelRes(PebbleBlockCell.POLARITY))
    }

    @Test
    fun filledStoneReadsItsKind() {
        val content = PebbleBlockContent.of(pebble(ValencePolarity.HIGHLIGHT, ValenceSizeGroup.LARGE))
        assertEquals("Grande gemme", label(PebbleBlockCell.STONE, content))
    }

    @Test
    fun domainNamesJoinInTheLocalesList() {
        val unmapped = PebbleBlockContent.of(pebble(domains = 2))
        assertEquals(
            listOf("domain 0", "domain 1"),
            unmapped.domains.map { PebbleBlockWords.domainName(it, res, fr) },
        )
        assertEquals("Domaines, domain 0 et domain 1", label(PebbleBlockCell.DOMAINS, unmapped))

        val mapped =
            PebbleBlockContent.of(
                pebble(refs = listOf(DomainRef("a", "friends", "Friends"), DomainRef("b", "work", "Work"))),
            )
        assertEquals("Domaines, amis et travail", label(PebbleBlockCell.DOMAINS, mapped))
    }

    @Test
    fun emptyAccessibilityLabelsCarryTheQuestion() {
        assertEquals("Émotion, laquelle ?", label(PebbleBlockCell.EMOTION, PebbleBlockContent.EMPTY))
        assertEquals("Domaines, lesquels ?", label(PebbleBlockCell.DOMAINS, PebbleBlockContent.EMPTY))
    }

    @Test
    @Config(qualifiers = "en")
    fun englishReadsTheSame() {
        val content = PebbleBlockContent.of(pebble(ValencePolarity.NEUTRAL, ValenceSizeGroup.LARGE))
        assertEquals("Intensity, of the month", label(PebbleBlockCell.INTENSITY, content, Locale.UK))
        assertEquals("which way?", value(PebbleBlockCell.POLARITY, PebbleBlockContent.EMPTY, Locale.UK))
    }
}
