package app.pbbls.android.features.path.objects

import android.icu.text.ListFormatter
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.min
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.CalendarLabels
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.ui.ReferenceStrings
import app.pbbls.android.core.ui.ReferenceType
import app.pbbls.android.core.ui.render.stone.BLANK_STONE_PALETTE
import app.pbbls.android.core.ui.render.stone.StoneTones
import app.pbbls.android.core.ui.render.stone.toStonePalette
import app.pbbls.android.features.path.card.CardLayout
import app.pbbls.android.features.path.card.CardSlip
import app.pbbls.android.features.path.objects.forms.rememberSignedSnapUrls
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.CARD_GLYPH_UNITS
import app.pbbls.android.features.path.spine.PeopleLine
import app.pbbls.android.features.path.spine.SpineCardFace
import app.pbbls.android.features.path.spine.U_MAX
import app.pbbls.android.features.path.spine.logic.CardSizes
import app.pbbls.android.features.path.spine.logic.PeopleLines
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import app.pbbls.android.features.path.spine.U_DIVISOR as PATH_U_DIVISOR

/**
 * `classic`: today's card, the model every moment draws until it chose another.
 * It draws [SpineCardFace] on the Path and on the opened page: the
 * Path form at `u = min(width / 70, 4.4)` with the voice mark in the rail, the
 * opened form at the held card's `u`, with [CardSlip] in place of a missing
 * photo and no voice mark (the page shows the player). The hosts keep the shell
 * ([MomentObjectSpec.wearsCardShell]), the sizing, the ratio's ease and the
 * accessibility containers: the face's own semantics (the title's heading, the
 * strip) are the page's to read, so `classic` does not collapse into one image
 * node as the other models do.
 *
 * A photo-less moment on the Path is not drawn here: the Path gives it its text
 * line.
 */
internal object ClassicObject : MomentObject {
    override val spec: MomentObjectSpec = MomentObjects.CLASSIC

    /**
     * The Spine card at its intensity's cap, width over height, from [CardSizes]
     * (its width rule and its approximate height: the chrome counted as 123 dp,
     * exact only at the card unit's cap). Not what the card measures once laid
     * out: the title and the people line add height that depends on their text.
     * No host sizes `classic` from this; the Spine sizes it with [CardSizes] at
     * its column, the held card at its width.
     */
    override fun aspect(snapshot: MomentObjectSnapshot): Float {
        val size = CardSizes.size(snapshot.valence.intensity, snapshot.photoRatio, Float.MAX_VALUE)
        return size.width / size.height
    }

    /** The card unit: capped on the Path (the Spine's), a uniform scale of the card on the opened page (the held card's). */
    fun u(
        width: Dp,
        form: MomentObjectForm,
    ): Dp =
        when (form) {
            MomentObjectForm.PATH -> min(width / PATH_U_DIVISOR, U_MAX)
            MomentObjectForm.OPENED -> width / CardLayout.U_DIVISOR
        }

    @Composable
    override fun Draw(
        snapshot: MomentObjectSnapshot,
        width: Dp,
        context: MomentObjectContext,
        modifier: Modifier,
    ) {
        val colors = PebblesTheme.spine.colors
        val type = PebblesTheme.spine.type
        val density = LocalDensity.current
        val locale = LocalConfiguration.current.locales[0]
        val zone = remember { ZoneId.systemDefault() }
        val opened = context.form == MomentObjectForm.OPENED
        val u = u(width, context.form)
        val moment = remember(snapshot) { snapshot.toCardMoment() }

        val zoned = remember(snapshot.happenedAt, zone) { snapshot.happenedAt.atZone(zone) }
        val time = remember(zoned, locale) { zoned.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)) }
        val weekday = remember(zoned, locale) { CalendarLabels.shortWeekday(zoned.dayOfWeek, locale) }
        val emotionName =
            snapshot.emotion?.let { ReferenceStrings.referenceName(ReferenceType.EMOTION, it.slug, it.name) } ?: ""

        val line =
            remember(snapshot.soulIds, context.soulOrder, context.namedInFull, locale) {
                PeopleLines.of(snapshot.soulIds, context.soulOrder, locale, context.namedInFull)
            }
        // The context's names win over the snapshot's, as iOS's `soulNames` do.
        val namesById =
            remember(snapshot.souls, context.soulsById) {
                snapshot.souls.associate { it.id.lowercase() to it.name } + context.soulsById.mapValues { it.value.name }
            }

        val stone = remember(context.palette) { context.palette?.toStonePalette() ?: BLANK_STONE_PALETTE }
        val spot = StoneTones.spot(stone, colors.isNight)
        val untitled = stringResource(R.string.path_spine_untitled)
        val name = snapshot.name?.takeIf { it.isNotBlank() } ?: untitled

        val photo = rememberSignedSnapUrls(snapshot.photoPath)

        // Everyone, once, as the locale lists them: opened, the strip is read as one stop, not name by name.
        val everyone =
            if (opened) {
                remember(snapshot.souls, namesById, locale) {
                    ListFormatter.getInstance(locale).format(snapshot.souls.map { namesById[it.id.lowercase()] ?: it.name })
                }
            } else {
                null
            }
        // Opened, the face is one traversal group, so the strip can come after the title. The Path clears it all into
        // its button.
        val grouped = if (opened) Modifier.semantics { isTraversalGroup = true } else Modifier

        // Opened, the photo is a stop of its own, and a card with no title says it is untitled (iOS `SpineCardFace`):
        // with no name and nobody, the card would else be silent.
        val photoLabel = if (opened) stringResource(R.string.photo_label) else null

        SpineCardFace(
            moment = moment,
            palette = context.palette,
            u = u,
            ratio = snapshot.photoRatio ?: CardSizes.PENDING_RATIO,
            photoUrl = photo?.original,
            thumbUrl = photo?.thumb,
            weekday = weekday,
            time = time,
            emotionName = emotionName,
            zone = zone,
            marksVoice = !opened,
            photoLabel = photoLabel,
            untitledLabel = untitled.takeIf { opened && snapshot.hasPhoto && snapshot.name.isNullOrBlank() },
            modifier = modifier.width(width).then(grouped),
            people =
                if (line.named.isEmpty()) {
                    null
                } else {
                    { cardU: Dp ->
                        val uSp = with(density) { cardU.toSp().value }
                        PeopleLine(
                            line = line,
                            namesById = namesById,
                            soulsById = context.soulsById,
                            style = type.cardMore(uSp),
                            glyphSize = with(density) { (cardU * CARD_GLYPH_UNITS).toSp() },
                            asStrip = true,
                            nameStyle = type.cardSoul(uSp),
                            moreStyle = type.cardMore(uSp),
                            othersStyle = type.cardOthers(uSp),
                            glyphInk = colors.ink,
                            // One merged stop: a traversal index on the strip's plain FlowRow would be ignored.
                            modifier =
                                if (everyone != null) {
                                    Modifier.clearAndSetSemantics {
                                        contentDescription = everyone
                                        traversalIndex = PEOPLE_LAST
                                    }
                                } else {
                                    Modifier
                                },
                        )
                    }
                },
            slip =
                if (opened && !snapshot.hasPhoto) {
                    { cardU -> CardSlip(name = name, valence = snapshot.valence, spot = spot, u = cardU) }
                } else {
                    null
                },
        )
    }
}

/** The opened card's late stop: the people come after the title. */
private const val PEOPLE_LAST = 1f

/**
 * The snapshot as the Spine's card takes a moment: ids, name, the instant at UTC,
 * the photo's path and the voice, and the pebble's valence, emotions and glyph when
 * there is one. The souls stay empty: the people strip is passed in, from the
 * snapshot's ids.
 */
internal fun MomentObjectSnapshot.toCardMoment(): PathMoment {
    val at = OffsetDateTime.ofInstant(happenedAt, ZoneOffset.UTC)
    return PathMoment(
        id = momentId,
        name = name,
        happenedAt = at,
        createdAt = at,
        firstSnapPath = photoPath,
        pebble =
            pebbleId?.let {
                PathPebble(
                    id = it,
                    intensity = intensity,
                    positiveness = positiveness,
                    emotion = emotion,
                    secondaryEmotion = secondaryEmotion,
                    glyph = glyph,
                )
            },
        hasVoice = hasVoice,
        excerpt = excerpt,
    )
}
