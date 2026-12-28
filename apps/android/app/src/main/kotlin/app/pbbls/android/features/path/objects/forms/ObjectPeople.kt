package app.pbbls.android.features.path.objects.forms

import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pbbls.android.R
import app.pbbls.android.core.ui.SoulMark
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.spine.logic.PeopleLine
import app.pbbls.android.features.path.spine.logic.PeopleLines
import java.util.Locale

/** The line an object prints and reads: who is named, how the rest fold, and the names they are named by. */
data class ObjectPeopleLine(
    val line: PeopleLine,
    /** Soul id (lowercase) → name, the page's first, the snapshot's second. */
    val names: Map<String, String>,
)

/**
 * Who a moment was with, as an object prints it: each named soul as its mark and name, the rest folded into "& six
 * others". The same line ([line]) is what [ObjectSpeech] reads, so the picture and its one TalkBack label agree. Port of
 * iOS `ObjectPeople`.
 */
object ObjectPeople {
    private const val TAG = "objects"
    private val loggedUnnamed = HashSet<String>()

    /**
     * The people line an object prints and reads. Names come from [soulNames] (the page's) first, the snapshot's
     * second, so a renamed soul reads the same on an object and on today's card. A soul with no name is skipped, logged
     * once, so the picture never prints a bare mark and the label agrees. [namedInFull] is at least 3, [PeopleLines]'s
     * floor: past it the line names two and folds the rest.
     */
    fun line(
        snapshot: MomentObjectSnapshot,
        soulNames: Map<String, String>,
        order: List<String>,
        locale: Locale,
        namedInFull: Int,
    ): ObjectPeopleLine {
        val names = HashMap(soulNames)
        for (soul in snapshot.souls) {
            val key = soul.id.lowercase()
            if (names[key] == null) names[key] = soul.name
        }
        val named =
            snapshot.soulIds.filter { id ->
                val named = names[id].orEmpty().isNotBlank()
                if (!named && synchronized(loggedUnnamed) { loggedUnnamed.add(id) }) {
                    Log.w(TAG, "a soul with no name is left off a moment object")
                }
                named
            }
        return ObjectPeopleLine(PeopleLines.of(named, order, locale, namedInFull), names)
    }
}

/**
 * [context] as the people line reads it: the souls, their order, the count the line names in full and the form, and no
 * palette, no landing, no photos. The landing changes the context every frame ([MomentObjectContext.markLanding]), and a
 * line handed the whole context recomposes with it, once a frame; this one is the same instance until a soul, the order,
 * the count or the form changes, so the line is skipped. A model passes it to everything that does not draw the stone.
 */
@Composable
internal fun rememberSoulsOnly(context: MomentObjectContext): MomentObjectContext =
    remember(context.soulsById, context.soulOrder, context.namedInFull, context.form) {
        MomentObjectContext(
            palette = null,
            families = null,
            soulsById = context.soulsById,
            soulOrder = context.soulOrder,
            namedInFull = context.namedInFull,
            form = context.form,
        )
    }

/** How many times [ObjectPeopleLine] has composed, for a test to see that a landing's frames do not reach the line. */
internal object ObjectPeopleCompositions {
    @VisibleForTesting
    @JvmField
    var count: Int = 0
}

private const val MARK_PREFIX = "mark:"

/** What stands in for a mark in the plain text. */
private const val MARK_ALTERNATE = "\u200B"

/** How far a mark hangs under its line's baseline, in sides: iOS sets each with `baselineOffset(-0.18 × side)`. */
private const val MARK_DROP = 0.18f

/** The gap between a mark and its name, in ems of the names' size (iOS's thin space measures 0 to 0.1 em). */
private const val MARK_GAP = 0.07f

private const val OTHERS_ALPHA = 0.75f
private const val PLACEHOLDER_ALPHA = 0.5f

/** The dashed square a soul with no glyph keeps its slot with: the object's ink at half alpha, as iOS draws it. */
internal fun placeholderInk(ink: Color): Color = ink.copy(alpha = ink.alpha * PLACEHOLDER_ALPHA)

/**
 * The people line an object prints: each named soul's glyph and name, then "& N others", as one wrapping text in the
 * object's ink. Never scales with font scale (it pins it, as [ObjectFrame] does), separators and marks included, and is
 * hidden from TalkBack: the object reads as one picture, and its label reads everyone, from the same [ObjectPeople.line].
 * Names are set in capitals when [uppercase] (the caps rank), in the app's language. The line has no vertical bound: a
 * model with a fixed-height area passes [maxLines]; a line cut by it ends in an ellipsis, as iOS truncates it.
 *
 * The marks sit as iOS sets them: each is counted whole in the line's ascent and hangs 0.18 of its side under the
 * baseline (`baselineOffset(-0.18 × side)`), so a mark taller than the type sets the line's height above the baseline:
 * the names' baseline is one mark side under the line's top, as iOS's was measured. The line's descent stays the font's.
 *
 * A soul with no glyph in the context keeps its slot as [SoulMark]'s dashed placeholder, in the object's ink at half alpha.
 */
@Composable
fun ObjectPeopleLine(
    snapshot: MomentObjectSnapshot,
    context: MomentObjectContext,
    namedInFull: Int,
    markSide: Dp,
    nameStyle: TextStyle,
    ink: Color,
    modifier: Modifier = Modifier,
    uppercase: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    ObjectPeopleCompositions.count++
    ObjectFrame {
        val locale = LocalConfiguration.current.locales[0]
        val soulNames = remember(context.soulsById) { context.soulsById.mapValues { it.value.name } }
        val people =
            remember(snapshot.souls, soulNames, context.soulOrder, locale, namedInFull) {
                ObjectPeople.line(snapshot, soulNames, context.soulOrder, locale, namedInFull)
            }
        if (people.line.named.isEmpty()) return@ObjectFrame
        val others =
            if (people.line.others > 0) {
                pluralStringResource(R.plurals.path_spine_others, people.line.others, people.line.othersWords)
            } else {
                ""
            }
        val text =
            remember(people, others, uppercase, locale, ink) {
                buildAnnotatedString {
                    people.line.named.forEachIndexed { index, id ->
                        // iOS's en space sets a touch tighter than the font's own: two hundredths of an em.
                        if (index > 0) withStyle(SpanStyle(letterSpacing = EN_SPACE_TRACKING.em)) { append(EN_SPACE) }
                        appendInlineContent(MARK_PREFIX + id, MARK_ALTERNATE)
                        val name = people.names[id].orEmpty()
                        append(if (uppercase) name.uppercase(locale) else name)
                    }
                    if (others.isNotEmpty()) {
                        append(' ')
                        withStyle(SpanStyle(color = ink.copy(alpha = ink.alpha * OTHERS_ALPHA))) { append(unbroken(others)) }
                    }
                }
            }
        val side = with(LocalDensity.current) { markSide.toSp() }
        // iOS sets a thin space (U+2009) between a mark and its name that measures 0 to 0.1 em there; Inclusive Sans has no
        // such glyph and the fallback font's is about 0.3 em wide. The gap is the placeholder's own: the mark's side plus
        // [MARK_GAP] of the names' size, so it is the same in every font and no space character is set.
        val slot = (side.value + nameStyle.fontSize.value * MARK_GAP).sp
        // iOS counts a mark's whole side in its line's ascent and then lowers the mark by [MARK_DROP] of its side: the
        // line is as tall above the baseline as the mark, and the mark's last [MARK_DROP] falls under the baseline.
        val inline =
            remember(people.line.named, context.soulsById, slot, side, markSide, ink) {
                people.line.named.associate { id ->
                    MARK_PREFIX + id to
                        InlineTextContent(Placeholder(slot, side, PlaceholderVerticalAlign.AboveBaseline)) {
                            Box(Modifier.fillMaxSize()) {
                                SoulMark(
                                    context.soulsById[id]?.glyph,
                                    ink,
                                    Modifier.size(markSide).offset(y = markSide * MARK_DROP),
                                    placeholder = placeholderInk(ink),
                                )
                            }
                        }
                }
            }
        Text(
            text = text,
            modifier = modifier.clearAndSetSemantics { },
            // The line reads in its names' own order (marks before names, as iOS sets it), not in the layout's.
            style = nameStyle.merge(TextStyle(textDirection = TextDirection.Content)),
            color = ink,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            inlineContent = inline,
            onTextLayout = onTextLayout,
        )
    }
}

private const val EN_SPACE = '\u2002'
private const val EN_SPACE_TRACKING = -0.02f

private const val NO_BREAK_SPACE = '\u00A0'

/**
 * The "& N others" phrase as it is drawn: its words bound with no-break spaces, so the line breaks after the "&" and keeps
 * "two others" whole, as iOS's does. The ordinary space after the "&" stays (a resource that starts with "& "); the spoken
 * label reads the plain phrase.
 */
internal fun unbroken(others: String): String {
    val head = if (others.startsWith("& ")) "& " else ""
    return head + others.substring(head.length).replace(' ', NO_BREAK_SPACE)
}
