package app.pbbls.android.features.path.wrap

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.wrap.MonthWrapDto
import app.pbbls.android.core.model.wrap.WrapJson
import app.pbbls.android.core.model.wrap.toModel
import app.pbbls.android.features.path.wrap.copy.WrapCopy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The week's sentences over the real `strings.xml` (#1207, spec §9): English. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en")
class WrapCopyTest {
    private val copy = WrapCopy(ApplicationProvider.getApplicationContext<Application>().resources, Locale.ENGLISH)

    @Test
    fun `the cover is spoken as its month and counts, its band as its names`() {
        assertEquals("With Mara, Elio and Jules", copy.withPeople(listOf("Mara", "Elio", "Jules")))
        assertEquals("With Mara", copy.withPeople(listOf("Mara")))
        assertEquals("October 2026. Twenty-four pebbles, six people.", copy.coverSpoken(fullMonth()))
    }

    @Test
    fun `the line counts in words, says so far for the live week, and reads an empty week`() {
        assertEquals("Eleven pebbles, five people.", copy.line(11, 5, live = false, hasMoments = true))
        assertEquals("Thirteen pebbles, fourteen people so far.", copy.line(13, 14, live = true, hasMoments = true))
        assertEquals("One pebble.", copy.line(1, 0, live = false, hasMoments = true))
        assertEquals("No pebble yet.", copy.line(0, 0, live = true, hasMoments = true))
        assertEquals("Nothing yet.", copy.line(0, 0, live = true, hasMoments = false))
    }

    @Test
    fun `the leads arrange names the server ranked`() {
        assertEquals("Mostly joy, then peace.", copy.emotionsLead(listOf("Joy", "Peace", "Pride")))
        assertEquals("Mostly anger.", copy.emotionsLead(listOf("Anger")))
        assertEquals("Friends first, then identity and family.", copy.domainsLead(listOf("Friends", "Identity", "Family", "Travel")))
        assertEquals("Six bright, four even, three heavy.", copy.weightLead(6, 4, 3))
        // The JDK's short time puts a narrow no-break space before the day period.
        assertEquals("From 8:02\u202FAM to 10:30\u202FPM.", copy.hoursLead(8.04, 22.5))
    }

    @Test
    fun `the invitation names the week's own moments`() {
        assertEquals(
            "Was someone there for Flag march, Rent or Couldn’t sleep?",
            copy.invitation(listOf("Flag march", "Rent", "Couldn’t sleep"), long = false),
        )
        assertEquals(
            "Was someone there for Flag march? Name a soul once; it joins every moment you link.",
            copy.invitation(listOf("Flag march"), long = true),
        )
    }

    @Test
    fun `kept counts photos and cards`() {
        assertEquals("six photos", copy.photos(6))
        assertEquals("one card written", copy.cards(1))
        assertEquals("2 cards", copy.cardsShort(2))
    }

    @Test
    fun `the month's cover, sections and sheet read in English`() {
        val october = java.time.YearMonth.of(2026, 10)
        assertEquals("part the tenth", copy.monthKicker(october))
        assertEquals("October", copy.monthName(october))
        assertEquals(
            "Printed in joy, peace & pride, with anger, sadness & fear, on family, identity & friends.",
            copy.colophon(listOf("joy", "peace", "pride", "anger", "sadness", "fear"), listOf("family", "identity", "friends")),
        )
        assertEquals("five weeks", copy.weeksHeader(5))
        assertEquals("October by week", copy.weeksHint(october))
        assertEquals("one milestone", copy.milestonesHeader(1))
        assertEquals("all six persons", copy.morePersons(6))
        assertEquals("the persons, in detail", copy.morePersons(4))
        assertEquals("5–11 Oct", copy.range(october, 4, 10))
        assertEquals("Mon 5 Oct", copy.dateline(java.time.LocalDate.of(2026, 10, 5)))
        // A week column's month under its Monday: the range's abbreviation, the Monday's own month.
        assertEquals("Sep", copy.weekColumnMonth(java.time.LocalDate.of(2026, 9, 28)))
        assertEquals("new since September", copy.newSince(october.minusMonths(1)))
        assertEquals(
            "Mara five times, Nadia once. Inès and Jules new since September.",
            copy.personsLead(listOf("Mara" to 5, "Nadia" to 1), listOf("Inès", "Jules"), october.minusMonths(1)),
        )
        assertEquals("Eleven emotions in six families, weighed by intensity.", copy.emotionsLead(11, 6))
        assertEquals("Seven domains; family in seven pebbles.", copy.domainsLead(7, "Family", 7))
    }

    @Test
    fun `the gem's lead reads the server's order and zeros`() {
        assertEquals(
            "Joy first, then peace; nothing in shame.",
            copy.gemLead(listOf("joy", "peace", "pride"), listOf("shame"), level = false),
        )
        assertEquals("Joy and peace level.", copy.gemLead(listOf("joy", "peace"), emptyList(), level = true))
        assertEquals("Only anger; nothing in the other six.", copy.gemLead(listOf("anger"), List(6) { "x$it" }, level = false))
        assertEquals(
            "Joy first, then fear; nothing in shame or pride.",
            copy.gemLead(listOf("joy", "fear"), listOf("shame", "pride"), level = false),
        )
        assertEquals("all eleven emotions", copy.moreEmotions(11))
        assertEquals("the emotions, in detail", copy.moreEmotions(3))
        assertEquals("pebbles", copy.gemPebbles(13))
    }

    @Test
    fun `the insights read the server's verdict and window`() {
        assertEquals(
            "Bright outweighed heavy more than two to one; it opened bright and closed even.",
            copy.toneLine(
                app.pbbls.android.core.model.wrap.ToneVerdict.BRIGHT_MORE_THAN_TWO_TO_ONE,
                app.pbbls.android.core.model.ValencePolarity.HIGHLIGHT,
                app.pbbls.android.core.model.ValencePolarity.NEUTRAL,
            ),
        )
        assertEquals("Everything even this month.", copy.toneLine(app.pbbls.android.core.model.wrap.ToneVerdict.ALL_EVEN, null, null))
        assertEquals(
            "It opened heavy and closed bright.",
            copy.toneLine(
                app.pbbls.android.core.model.wrap.ToneVerdict.UNKNOWN,
                app.pbbls.android.core.model.ValencePolarity.LOWLIGHT,
                app.pbbls.android.core.model.ValencePolarity.HIGHLIGHT,
            ),
        )
        assertEquals("8:00\u202FPM – midnight", copy.hoursWindow(20))
        assertEquals("of 24 collected", copy.hoursOf(24))
    }

    @Test
    fun `a past week without a pebble says so`() {
        assertEquals("No pebble.", copy.emptyWeek())
    }

    @Test
    fun `the end card replays the month`() {
        assertEquals("Replay the month", copy.replayMonth())
    }

    private fun fullMonth() = WrapJson.decodeFromString<MonthWrapDto>(javaClass.getResource("/month-full.json")!!.readText()).toModel()
}
