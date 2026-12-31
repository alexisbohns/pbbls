package app.pbbls.android.navigation

import app.pbbls.android.core.model.AuthMode
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphGridItem
import app.pbbls.android.core.model.GlyphShelf
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.ReportTarget
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

/**
 * Every key must survive a serialization round-trip, because that is exactly
 * what `rememberNavBackStack` does to restore a stack after process death. A
 * key that throws here is a screen that does not come back.
 */
class PebblesKeysTest {
    private val json = Json

    private val sampleItem =
        GlyphGridItem(
            glyph = Glyph(id = "g1", name = "Wave", strokes = emptyList(), viewBox = "0 0 200 200", userId = "u1"),
            price = 12,
            owned = false,
            createdAt = OffsetDateTime.parse("2026-09-01T10:00:00Z"),
            acquiredAt = null,
        )

    /** A real stroke, and an acquisition time with sub-seconds and a non-UTC offset. */
    private val ownedItem =
        GlyphGridItem(
            glyph =
                Glyph(
                    id = "g2",
                    strokes = listOf(GlyphStroke(d = "M30,100 Q70,40 100,100 Q130,160 170,100", width = 6.0)),
                    viewBox = "0 0 200 200",
                ),
            price = 7,
            owned = true,
            createdAt = null,
            acquiredAt = OffsetDateTime.parse("2026-09-01T10:00:00.123456+02:00"),
        )

    private fun roundTrip(key: PebblesKey): PebblesKey =
        json.decodeFromString(PebblesKey.serializer(), json.encodeToString(PebblesKey.serializer(), key))

    @Test
    fun `every key round-trips through the polymorphic serializer`() {
        val keys: List<PebblesKey> =
            listOf(
                PebblesKey.Home,
                PebblesKey.Path,
                PebblesKey.People,
                PebblesKey.Collections,
                PebblesKey.You,
                PebblesKey.SoulDetail("soul-1"),
                PebblesKey.CollectionDetail("col-1"),
                PebblesKey.Connections,
                PebblesKey.ConnectionDetail("conn-1"),
                PebblesKey.Report(ReportTarget.Moment("m-1")),
                PebblesKey.Glyphs(),
                PebblesKey.Glyphs(GlyphShelf.OWNED),
                PebblesKey.Glyphs(GlyphShelf.COMMU),
                PebblesKey.Achievements,
                PebblesKey.Lab,
                PebblesKey.LabAnnouncement("log-1"),
                PebblesKey.LabLogList("announcements"),
                PebblesKey.Capture(),
                PebblesKey.Capture(chainsComplete = true),
                PebblesKey.Kept("m-1", CompleteOrigin.QUICK_MOMENT, keptAtOnce = true),
                PebblesKey.Capture(startsAtMomentPage = true, promptReason = "remember"),
                PebblesKey.Batch(),
                PebblesKey.Batch(keepsPage = true),
                PebblesKey.QuickMoment(),
                PebblesKey.QuickMoment(promptReason = "remember"),
                PebblesKey.PebbleDetail(momentId = "m-1"),
                PebblesKey.GlyphDetail(sampleItem),
                PebblesKey.GlyphDetail(ownedItem),
                PebblesKey.HomeWrap("2026-10"),
                PebblesKey.Guide("stones"),
                PebblesKey.EditPebble(momentId = "m-1"),
                PebblesKey.EditMoment(momentId = "m-1"),
                PebblesKey.CompletePebble(momentId = "m-1"),
                PebblesKey.CompletePebble(momentId = "m-1", origin = CompleteOrigin.QUICK_MOMENT),
                PebblesKey.Settings,
                PebblesKey.CrisisResources,
                PebblesKey.SoulForm(soulId = null),
                PebblesKey.SoulForm(soulId = "soul-1"),
                PebblesKey.CollectionForm(collectionId = null),
                PebblesKey.CollectionForm(collectionId = "col-1"),
                PebblesKey.Invite,
                PebblesKey.AcceptInvite("token-1"),
                PebblesKey.GlyphCarve,
                PebblesKey.Onboarding,
                PebblesKey.Welcome,
                PebblesKey.Auth(AuthMode.LOGIN),
                PebblesKey.Auth(AuthMode.SIGNUP),
            )

        keys.forEach { assertEquals(it, roundTrip(it)) }
    }

    @Test
    fun `a back stack saved before the split still decodes`() {
        val saved = """{"type":"app.pbbls.android.navigation.PebblesKey.PebbleDetail","pebbleId":"m-1"}"""
        val key = Json.decodeFromString(PebblesKey.serializer(), saved)
        assertEquals(PebblesKey.PebbleDetail(momentId = "m-1"), key)
    }

    /** Glyphs was an object until it took a shelf (#1383 D17); a stack saved then reopens on Mine. */
    @Test
    fun `a Glyphs key saved before shelves decodes on Mine`() {
        val saved = """{"type":"app.pbbls.android.navigation.PebblesKey.Glyphs"}"""
        assertEquals(PebblesKey.Glyphs(GlyphShelf.MINE), Json.decodeFromString(PebblesKey.serializer(), saved))
    }

    /** A stack saved while the key carried the card's face and its press count restores the page at rest. */
    @Test
    fun `a detail key saved with a face still decodes`() {
        val saved = """{"type":"app.pbbls.android.navigation.PebblesKey.PebbleDetail","pebbleId":"m1","face":"VERSO","request":2}"""
        val tolerant = Json { ignoreUnknownKeys = true }
        assertEquals(PebblesKey.PebbleDetail("m1"), tolerant.decodeFromString(PebblesKey.serializer(), saved))
    }

    @Test
    fun `a capture saved while Capture was an object decodes as the plain capture`() {
        // What `rememberNavBackStack` wrote for the `data object` before #1383 D7: the type alone.
        val saved = """{"type":"app.pbbls.android.navigation.PebblesKey.Capture"}"""
        assertEquals(PebblesKey.Capture(chainsComplete = false), Json.decodeFromString(PebblesKey.serializer(), saved))
    }

    @Test
    fun `a stack saved before the record flow redesign decodes with its defaults`() {
        val capture = """{"type":"app.pbbls.android.navigation.PebblesKey.Capture","chainsComplete":true}"""
        assertEquals(PebblesKey.Capture(chainsComplete = true), Json.decodeFromString(PebblesKey.serializer(), capture))
        val complete = """{"type":"app.pbbls.android.navigation.PebblesKey.CompletePebble","momentId":"m1"}"""
        assertEquals(
            PebblesKey.CompletePebble("m1", CompleteOrigin.CARD),
            Json.decodeFromString(PebblesKey.serializer(), complete),
        )
    }

    @Test
    fun `the five tabs, Home first, are TopLevelKeys and every TopLevelKey is a BarKey`() {
        val tabs = listOf(PebblesKey.Home, PebblesKey.Path, PebblesKey.People, PebblesKey.Collections, PebblesKey.You)
        tabs.forEach {
            assertTrue("$it should be a TopLevelKey", it is TopLevelKey)
            assertTrue("$it should be a BarKey", it is BarKey)
        }
        assertEquals(tabs, PebblesKey.tabs)
    }

    @Test
    fun `modal keys are not BarKeys`() {
        val modals: List<PebblesKey> =
            listOf(
                PebblesKey.Capture(),
                PebblesKey.Capture(chainsComplete = true),
                PebblesKey.Batch(),
                PebblesKey.Kept("m-1", CompleteOrigin.QUICK_MOMENT, keptAtOnce = true),
                PebblesKey.EditPebble(momentId = "m-1"),
                PebblesKey.EditMoment(momentId = "m-1"),
                PebblesKey.CompletePebble(momentId = "m-1"),
                PebblesKey.Settings,
                PebblesKey.CrisisResources,
                PebblesKey.SoulForm(null),
                PebblesKey.CollectionForm(null),
                PebblesKey.Invite,
                PebblesKey.AcceptInvite("t"),
                PebblesKey.GlyphCarve,
                PebblesKey.Onboarding,
                PebblesKey.Welcome,
                PebblesKey.Auth(AuthMode.LOGIN),
            )
        modals.forEach { assertTrue("$it must not render the bar", it !is BarKey) }
    }

    @Test
    fun `browse pushes render the bar but are not tabs`() {
        val pushes: List<PebblesKey> =
            listOf(
                PebblesKey.SoulDetail("s"),
                PebblesKey.CollectionDetail("c"),
                PebblesKey.Connections,
                PebblesKey.Glyphs(),
                PebblesKey.Achievements,
                PebblesKey.Lab,
                PebblesKey.LabAnnouncement("l"),
                PebblesKey.LabLogList("m"),
                PebblesKey.PebbleDetail("p"),
                PebblesKey.GlyphDetail(sampleItem),
                PebblesKey.HomeWrap("2026-10"),
                PebblesKey.Guide("stones"),
            )
        pushes.forEach {
            assertTrue("$it should render the bar", it is BarKey)
            assertTrue("$it must not be a tab", it !is TopLevelKey)
        }
    }

    @Test
    fun `a quick moment saved while it was a sheet opens the moment page, its prompt kept`() {
        val restored = Json.decodeFromString<PebblesKey.QuickMoment>("""{"promptReason":"remember"}""")
        assertEquals(PebblesKey.Capture(startsAtMomentPage = true, promptReason = "remember"), restored.asCapture)
    }
}
