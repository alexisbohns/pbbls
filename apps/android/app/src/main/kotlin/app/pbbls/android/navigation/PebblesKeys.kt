package app.pbbls.android.navigation

import androidx.navigation3.runtime.NavKey
import app.pbbls.android.core.model.AuthMode
import app.pbbls.android.core.model.GlyphGridItem
import app.pbbls.android.core.model.GlyphShelf
import app.pbbls.android.core.model.ReportTarget
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Every navigable destination in the app (#852, supersedes M38 D5).
 *
 * The two marker interfaces below are the whole trick: bar visibility and
 * tab-ness are properties OF THE KEY, read straight off the stack, rather than
 * a second list somewhere that can disagree with the first. A new modal key is
 * safe by default because it simply is not a [BarKey].
 *
 * Keys are `@Serializable` because `rememberNavBackStack` persists them across
 * process death — that persistence is the whole reason the covers are being
 * promoted, so a key that cannot serialize defeats the migration.
 */
@Serializable
sealed interface PebblesKey : NavKey {
    // ---- Top level: the five tabs (D2; Home since #1383) ----

    /** Where a signed-in launch lands (#1383 D1): the greeting and the sections the later parts add. */
    @Serializable
    data object Home : PebblesKey, TopLevelKey

    @Serializable
    data object Path : PebblesKey, TopLevelKey

    @Serializable
    data object People : PebblesKey, TopLevelKey

    @Serializable
    data object Collections : PebblesKey, TopLevelKey

    @Serializable
    data object You : PebblesKey, TopLevelKey

    // ---- Browse pushes: the bar stays up ----

    @Serializable
    data class SoulDetail(
        val soulId: String,
    ) : PebblesKey,
        BarKey

    @Serializable
    data class CollectionDetail(
        val collectionId: String,
    ) : PebblesKey,
        BarKey

    @Serializable
    data object Connections : PebblesKey, BarKey

    /** One connected person and the moments they share (#1852). */
    @Serializable
    data class ConnectionDetail(
        val connectionId: String,
    ) : PebblesKey,
        BarKey

    /**
     * The glyph store, opened on [tab] (#1383 D17: You's three glyph rows each open
     * their shelf). Defaulted so a stack saved while this was an object still
     * decodes, on Mine.
     */
    @Serializable
    data class Glyphs(
        val tab: GlyphShelf = GlyphShelf.MINE,
    ) : PebblesKey,
        BarKey

    /**
     * One glyph's swap/owned panel (#940): a docked sheet on phones, a pane
     * beside the store on large screens. Carries the grid item itself — there
     * is no by-id read, and opening from the grid must be instant.
     */
    @Serializable
    data class GlyphDetail(
        val item: GlyphGridItem,
    ) : PebblesKey,
        BarKey

    /**
     * One month's wrap from Home (#1383 D12): a docked sheet over Home, folded or revealed. [month] is the
     * month's `YearMonth` text ("2026-10"), so the key stays a plain string across process death.
     */
    @Serializable
    data class HomeWrap(
        val month: String,
    ) : PebblesKey,
        BarKey

    /** One About Pebbles reading from Home (#1383 D13): a page, the bar kept. [slug] is the `guides` row's slug. */
    @Serializable
    data class Guide(
        val slug: String,
    ) : PebblesKey,
        BarKey

    @Serializable
    data object Achievements : PebblesKey, BarKey

    @Serializable
    data object Lab : PebblesKey, BarKey

    @Serializable
    data class LabAnnouncement(
        val logId: String,
    ) : PebblesKey,
        BarKey

    @Serializable
    data class LabLogList(
        val mode: String,
    ) : PebblesKey,
        BarKey

    /**
     * A page on phones (#1135, the held card needs the height and the container
     * transform), a pane beside Path on large screens (#940); never a modal, so
     * the bar stays. Opened from a soul or a collection, it is a page of its
     * own at either width: its pane pair is Path's. D6 still holds because
     * this is no longer a modal; [EditPebble], opened from it, still is.
     */
    @Serializable
    data class PebbleDetail(
        /** A moment id. Serialized under its pre-split name so a restored back stack still decodes. */
        @SerialName("pebbleId")
        val momentId: String,
        /** The app landed here by itself, after "Looks good": nobody asked to read the moment. */
        val isLanding: Boolean = false,
    ) : PebblesKey,
        BarKey

    // ---- Modal: full-screen, the bar is covered ----

    /** What the quick moment was before it became [Capture]'s moment page: kept so a stack saved then still opens it. */
    @Serializable
    data class QuickMoment(
        val promptReason: String? = null,
    ) : PebblesKey {
        val asCapture: Capture get() = Capture(startsAtMomentPage = true, promptReason = promptReason)
    }

    /**
     * Capture: the start page, then the moment page (#1048, #1515). What New pebble opens.
     * Keeping the moment opens [Kept] in its place. [chainsComplete] is Home's New pebble (#1383 D7) and only says where
     * the flow started ([CompleteOrigin.HOME_NEW_PEBBLE]). Defaulted, so a stack saved while this was a `data object`
     * still decodes.
     */
    @Serializable
    data class Capture(
        val chainsComplete: Boolean = false,
        /** Quick moment (D13): opened on the moment page, with no start page behind it. */
        val startsAtMomentPage: Boolean = false,
        /** The onboarding hand-off's reason, a stable slug: picks the name field's prompt (#1510 D9). */
        val promptReason: String? = null,
    ) : PebblesKey

    /**
     * Several photos at once (F6), over [Capture]'s start page. The photos are not in the key: they are handed over in
     * memory, so a restored batch finds none and closes. [keepsPage]: the page under it holds a moment not kept yet,
     * and stays. [id] tells a batch from the one before it, whose finished ViewModel is still there while it slides away.
     */
    @Serializable
    data class Batch(
        val keepsPage: Boolean = false,
        val id: String = "",
    ) : PebblesKey

    /**
     * The page of a moment just kept, over the screen its flow started from. [origin] is that flow, for the pebble made
     * from here; [keptAtOnce] is a shot or a voice kept with no page before it: its fields are here. A share that failed is
     * not in the key: names and ids of people never go to saved state.
     */
    @Serializable
    data class Kept(
        val momentId: String,
        val origin: CompleteOrigin = CompleteOrigin.CAPTURE,
        val keptAtOnce: Boolean = false,
    ) : PebblesKey

    /** Edit pebble: the pebble fields of [momentId]'s pebble, written with `complete_pebble` (R5). */
    @Serializable
    data class EditPebble(
        /** A moment id; see [PebbleDetail]. */
        @SerialName("pebbleId")
        val momentId: String,
    ) : PebblesKey

    /** Edit moment: when, name, description, photo, written with `save_moment` (R5). */
    @Serializable
    data class EditMoment(
        val momentId: String,
    ) : PebblesKey

    /**
     * The Complete flow for one moment (#1048). Full-screen, like the edit forms. [origin] is defaulted so a
     * stack saved before it existed still decodes, as a card.
     */
    @Serializable
    data class CompletePebble(
        val momentId: String,
        val origin: CompleteOrigin = CompleteOrigin.CARD,
    ) : PebblesKey

    @Serializable
    data object Settings : PebblesKey

    /** Helplines by country (#1461), from Settings and from a high-distress pebble's success step. A modal. */
    @Serializable
    data object CrisisResources : PebblesKey

    /** [soulId] null means "create". */
    @Serializable
    data class SoulForm(
        val soulId: String? = null,
    ) : PebblesKey

    /** [collectionId] null means "create". */
    @Serializable
    data class CollectionForm(
        val collectionId: String? = null,
    ) : PebblesKey

    @Serializable
    data object Invite : PebblesKey

    @Serializable
    data class AcceptInvite(
        val token: String,
    ) : PebblesKey

    /** Report a person or a glyph (#839). A modal: neither a tab nor a bar key. */
    @Serializable
    data class Report(
        val target: ReportTarget,
    ) : PebblesKey

    @Serializable
    data object GlyphCarve : PebblesKey

    @Serializable
    data object Onboarding : PebblesKey

    // ---- Unauthenticated funnel (Part 5 makes these reachable) ----

    @Serializable
    data object Welcome : PebblesKey

    /**
     * [mode] is a typed enum, not a route string. This is what deletes
     * `AuthMode.fromRoute`'s silent `LOGIN` default: a malformed mode is now a
     * deserialization failure, not a user silently landing on the wrong tab.
     */
    @Serializable
    data class Auth(
        val mode: AuthMode,
    ) : PebblesKey

    companion object {
        /** Bar order, left to right. Also the tab set [NavigationState] keys on. */
        val tabs: List<PebblesKey> = listOf(Home, Path, People, Collections, You)
    }
}

/** Where a Complete flow came from: says where it lands and how Record another restarts (D12). */
@Serializable
enum class CompleteOrigin {
    CARD,
    CAPTURE,
    HOME_NEW_PEBBLE,
    QUICK_MOMENT,

    /** Home's pebble task: a moment saved earlier. */
    HOME_TASK,
    ;

    /** Landing opens the moment's page through the Path; the held card's flow pops back to the page it came from. */
    val landsOnPath: Boolean
        get() =
            when (this) {
                CARD -> false
                CAPTURE, HOME_NEW_PEBBLE, QUICK_MOMENT, HOME_TASK -> true
            }

    /**
     * What "Record another" opens on the end screen: a fresh capture of the kind that started this one. A
     * pebble made from the held card has no capture behind it, so it offers none.
     */
    fun restart(): PebblesKey? =
        when (this) {
            CARD -> null
            CAPTURE -> PebblesKey.Capture()
            HOME_NEW_PEBBLE -> PebblesKey.Capture(chainsComplete = true)
            QUICK_MOMENT -> PebblesKey.Capture(startsAtMomentPage = true)
            HOME_TASK -> null
        }
}

/** A key that is one of the five bar destinations. Always also a [BarKey]. */
sealed interface TopLevelKey : BarKey

/**
 * A key that renders the [NavigationBar]. Everything else is modal and covers
 * it (D5).
 *
 * **Load-bearing invariant (D6):** tab switching is only reachable from a
 * `BarKey`, which is what guarantees a non-current tab's stack never has a
 * modal on top of it. Making the bar visible over a modal breaks the flattened
 * stack and must be rejected on those grounds.
 */
sealed interface BarKey
