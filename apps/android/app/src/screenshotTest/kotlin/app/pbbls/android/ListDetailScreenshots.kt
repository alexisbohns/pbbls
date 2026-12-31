package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import app.pbbls.android.core.data.LocalReferenceDataService
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.readableWidth
import app.pbbls.android.core.model.Collection
import app.pbbls.android.core.model.CollectionMode
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.GlyphGridItem
import app.pbbls.android.core.model.GlyphStroke
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.ui.souls.SoulChooserMode
import app.pbbls.android.core.ui.souls.SoulChooserState
import app.pbbls.android.features.glyph.store.GlyphDetailDrawerContent
import app.pbbls.android.features.glyph.store.GlyphDetailSurface
import app.pbbls.android.features.glyph.store.GlyphTab
import app.pbbls.android.features.glyph.store.GlyphsListContent
import app.pbbls.android.features.glyph.store.GlyphsUiState
import app.pbbls.android.features.path.PathContent
import app.pbbls.android.features.path.PebbleDetailContent
import app.pbbls.android.features.path.PebbleDetailUiState
import app.pbbls.android.features.path.strip.PathPage
import app.pbbls.android.features.profile.CollectionDetailContent
import app.pbbls.android.features.profile.CollectionDetailUiState
import app.pbbls.android.features.profile.CollectionsListContent
import app.pbbls.android.features.profile.CollectionsListUiState
import app.pbbls.android.features.profile.SoulDetailContent
import app.pbbls.android.features.profile.SoulDetailUiState
import app.pbbls.android.features.profile.SoulsListContent
import app.pbbls.android.features.profile.SoulsListUiState
import app.pbbls.android.navigation.CollectionsPlaceholder
import app.pbbls.android.navigation.GlyphsPlaceholder
import app.pbbls.android.navigation.PebblesKey
import app.pbbls.android.navigation.SoulsPlaceholder
import com.android.tools.screenshot.PreviewTest
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Souls and collections beside their list on large screens (#940): the idle
 * state (list + the production [SoulsPlaceholder] / [CollectionsPlaceholder],
 * also in French) and the open state (list + the real
 * detail content, `showBack = false`) through [ListDetailPreviewFrame], at the
 * 840/1024 dp breakpoints plus a 1024 dp dark render. Fixtures are built the
 * same way [SoulsScreenshots], [CollectionsScreenshots] and
 * [PebbleDetailScreenshots] do — a private palette and small hand-built rows —
 * rather than reusing those files' `private` values.
 *
 * Path's pair is the exception: an open pebble beside Path (there is no idle
 * render, since idle Path stays full width) reuses the Path timeline and the
 * full pebble the Path and detail screenshots already render, so the pane
 * shows exactly what those do.
 *
 * The glyph store's pair renders the store's stateless content in its pane
 * layout (tabs at the bottom of the list pane) beside the production
 * [GlyphsPlaceholder], or beside the drawer body on the same page
 * `GlyphDetailScreen` draws, opened on [StoreScreenshots]' glyph.
 *
 * The strokes below are simple and in range (0..200), so each soul cell carves a
 * distinct mark.
 */
private val loopStroke =
    GlyphStroke(d = "M30,30 C60,10 140,10 170,30 S190,140 170,170 S60,190 30,170 S10,60 30,30", width = 6.0)
private val waveStroke = GlyphStroke(d = "M 20 120 Q 100 40 180 120", width = 6.0)
private val crossStrokes =
    listOf(
        GlyphStroke(d = "M 50 50 L 150 150", width = 6.0),
        GlyphStroke(d = "M 150 50 L 50 150", width = 6.0),
    )
private val peakStroke = GlyphStroke(d = "M 40 150 L 100 50 L 160 150", width = 6.0)

private fun soulFixture(
    id: String,
    name: String,
    strokes: List<GlyphStroke>,
    pebblesCount: Int,
): SoulWithGlyph =
    SoulWithGlyph(
        id = id,
        name = name,
        glyphId = "g-$id",
        glyph = Glyph(id = "g-$id", name = null, strokes = strokes, viewBox = "0 0 200 200"),
        pebblesCount = pebblesCount,
    )

private val previewSouls =
    listOf(
        soulFixture("s1", "Molly", listOf(loopStroke), pebblesCount = 12),
        soulFixture("s2", "Alex", listOf(waveStroke), pebblesCount = 9),
        soulFixture("s3", "Sam", crossStrokes, pebblesCount = 3),
        soulFixture("s4", "Wren", listOf(peakStroke), pebblesCount = 1),
    )

private fun momentFixture(
    id: String,
    name: String,
    daysAgo: Long,
    valence: Valence,
): PathMoment =
    MomentPreviewFixtures.pathMoment(
        id = id,
        name = name,
        happenedAt = OffsetDateTime.parse("2026-07-08T14:23:00+00:00").minusDays(daysAgo),
        pebble = MomentPreviewFixtures.pathPebble(valence = valence),
    )

private val soulPebbles =
    listOf(
        momentFixture("p1", "Morning walk", daysAgo = 0, Valence.NEUTRAL_MEDIUM),
        momentFixture("p2", "Studio session", daysAgo = 3, Valence.HIGHLIGHT_LARGE),
        momentFixture("p3", "Quiet afternoon", daysAgo = 7, Valence.HIGHLIGHT_SMALL),
        // Not a pebble yet: a person's page lists the moments they were at (#1871).
        momentFixture("m4", "Coffee by the canal", daysAgo = 9, Valence.NEUTRAL_MEDIUM).copy(pebble = null),
    )

private val previewCollections =
    listOf(
        Collection(id = "c1", name = "Wins", mode = CollectionMode.STACK, pebbleCount = 14),
        Collection(id = "c2", name = "Travel", mode = CollectionMode.PACK, pebbleCount = 6),
        Collection(id = "c3", name = "Growth", mode = CollectionMode.TRACK, pebbleCount = 2),
    )

private val collectionPebbles =
    listOf(
        momentFixture("p4", "Beach sunset", daysAgo = 1, Valence.HIGHLIGHT_LARGE),
        momentFixture("p5", "New job offer", daysAgo = 40, Valence.HIGHLIGHT_MEDIUM),
    )

private val previewZone: ZoneId = ZoneId.of("UTC")

/** A person noted nowhere yet: one line, the iOS words. */
@PreviewTest
@Preview(showBackground = true, widthDp = 412, heightDp = 600, locale = "fr")
@Preview(showBackground = true, widthDp = 412, heightDp = 600, fontScale = 2f, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SoulDetail_NoMoments() {
    PebblesTheme {
        SoulDetailContent(
            hapticsOn = true,
            uiState = SoulDetailUiState.Content(soul = previewSouls.first(), moments = emptyList()),
            onBack = {},
            onEditSoul = {},
            onRetry = {},
            onOpenMoment = {},
            onDeletePebble = {},
            familiesFor = { listOf("joy") },
        )
    }
}

@PreviewTest
@PreviewWideTall
// French at 840 dp rather than @PreviewFrench: that one has no width, and a
// phone-width window never gets two panes, so it would only squeeze the pair.
@Preview(name = "fr", showBackground = true, locale = "fr", widthDp = 840, heightDp = 720)
@Composable
fun SoulsListDetailIdle() {
    PebblesTheme {
        ListDetailPreviewFrame(
            tab = PebblesKey.People,
            list = {
                SoulsListContent(
                    hapticsOn = true,
                    uiState = SoulsListUiState.Content(souls = previewSouls),
                    chooser = remember { SoulChooserState(SoulChooserMode.Browse, previewSouls) },
                    onOpenSoul = {},
                    onCreate = {},
                    onOpenCircle = {},
                    onRetry = {},
                    onDeleteSoul = {},
                )
            },
            detail = {
                SoulsPlaceholder()
            },
        )
    }
}

@PreviewTest
@PreviewWideTall
@Composable
fun SoulsListDetailOpen() {
    PebblesTheme {
        ListDetailPreviewFrame(
            tab = PebblesKey.People,
            list = {
                SoulsListContent(
                    hapticsOn = true,
                    uiState = SoulsListUiState.Content(souls = previewSouls),
                    chooser = remember { SoulChooserState(SoulChooserMode.Browse, previewSouls) },
                    onOpenSoul = {},
                    onCreate = {},
                    onOpenCircle = {},
                    onRetry = {},
                    onDeleteSoul = {},
                )
            },
            detail = {
                SoulDetailContent(
                    hapticsOn = true,
                    uiState = SoulDetailUiState.Content(soul = previewSouls.first(), moments = soulPebbles),
                    onBack = {},
                    onEditSoul = {},
                    onRetry = {},
                    onOpenMoment = {},
                    onDeletePebble = {},
                    familiesFor = { listOf("joy") },
                    showBack = false,
                )
            },
        )
    }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 1024, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SoulsListDetailOpenDark() {
    PebblesTheme {
        ListDetailPreviewFrame(
            tab = PebblesKey.People,
            list = {
                SoulsListContent(
                    hapticsOn = true,
                    uiState = SoulsListUiState.Content(souls = previewSouls),
                    chooser = remember { SoulChooserState(SoulChooserMode.Browse, previewSouls) },
                    onOpenSoul = {},
                    onCreate = {},
                    onOpenCircle = {},
                    onRetry = {},
                    onDeleteSoul = {},
                )
            },
            detail = {
                SoulDetailContent(
                    hapticsOn = true,
                    uiState = SoulDetailUiState.Content(soul = previewSouls.first(), moments = soulPebbles),
                    onBack = {},
                    onEditSoul = {},
                    onRetry = {},
                    onOpenMoment = {},
                    onDeletePebble = {},
                    familiesFor = { listOf("joy") },
                    showBack = false,
                )
            },
        )
    }
}

@PreviewTest
@PreviewWideTall
// French at 840 dp rather than @PreviewFrench: that one has no width, and a
// phone-width window never gets two panes, so it would only squeeze the pair.
@Preview(name = "fr", showBackground = true, locale = "fr", widthDp = 840, heightDp = 720)
@Composable
fun CollectionsListDetailIdle() {
    PebblesTheme {
        ListDetailPreviewFrame(
            tab = PebblesKey.Collections,
            list = {
                CollectionsListContent(
                    hapticsOn = true,
                    uiState = CollectionsListUiState.Content(collections = previewCollections),
                    onBack = {},
                    onOpenCollection = {},
                    onCreateCollection = {},
                    onRetry = {},
                    onRefresh = {},
                    onDeleteCollection = {},
                )
            },
            detail = {
                CollectionsPlaceholder()
            },
        )
    }
}

@PreviewTest
@PreviewWideTall
@Composable
fun CollectionsListDetailOpen() {
    PebblesTheme {
        ListDetailPreviewFrame(
            tab = PebblesKey.Collections,
            list = {
                CollectionsListContent(
                    hapticsOn = true,
                    uiState = CollectionsListUiState.Content(collections = previewCollections),
                    onBack = {},
                    onOpenCollection = {},
                    onCreateCollection = {},
                    onRetry = {},
                    onRefresh = {},
                    onDeleteCollection = {},
                )
            },
            detail = {
                CollectionDetailContent(
                    hapticsOn = true,
                    uiState =
                        CollectionDetailUiState.Content(
                            collection = previewCollections.first(),
                            moments = collectionPebbles,
                            zone = previewZone,
                        ),
                    onBack = {},
                    onEditCollection = {},
                    onRetry = {},
                    onOpenMoment = {},
                    onDeletePebble = {},
                    familiesFor = { listOf("joy") },
                    showBack = false,
                )
            },
        )
    }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 1024, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun CollectionsListDetailOpenDark() {
    PebblesTheme {
        ListDetailPreviewFrame(
            tab = PebblesKey.Collections,
            list = {
                CollectionsListContent(
                    hapticsOn = true,
                    uiState = CollectionsListUiState.Content(collections = previewCollections),
                    onBack = {},
                    onOpenCollection = {},
                    onCreateCollection = {},
                    onRetry = {},
                    onRefresh = {},
                    onDeleteCollection = {},
                )
            },
            detail = {
                CollectionDetailContent(
                    hapticsOn = true,
                    uiState =
                        CollectionDetailUiState.Content(
                            collection = previewCollections.first(),
                            moments = collectionPebbles,
                            zone = previewZone,
                        ),
                    onBack = {},
                    onEditCollection = {},
                    onRetry = {},
                    onOpenMoment = {},
                    onDeletePebble = {},
                    familiesFor = { listOf("joy") },
                    showBack = false,
                )
            },
        )
    }
}

@Composable
private fun PathPebblePair() {
    ListDetailPreviewFrame(
        tab = PebblesKey.Path,
        list = {
            val focused = populatedEntries.last().weekStart
            PathContent(
                hapticsOn = { true },
                entries = populatedEntries,
                stripItems = previewStripItems(populatedEntries),
                focus = PathPage.Week(focused),
                weekWraps = previewWeekWraps(populatedEntries),
                lookups = SpineFixtureWeek.lookups,
                today = pathPreviewToday,
                soulsById = SpineFixtureWeek.soulsById,
                onFocusChange = {},
                paletteFor = SpineFixtureWeek.palettes,
                ratioOverride = SpineFixtureWeek.ratios::get,
                // Mirrors PathScreen: the timeline is the readable column.
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .readableWidth(),
            )
        },
        detail = {
            CompositionLocalProvider(LocalReferenceDataService provides detailPreviewRefs) {
                // The held card beside Path (#1135): F1, its photo unsigned so the field shows its tint.
                PebbleDetailContent(
                    uiState = PebbleDetailUiState.Content(PebbleCardFixtures.f1),
                    palette = PebbleCardFixtures.joyPalette,
                    families = listOf("joy"),
                    onEditMoment = {},
                    onEditPebble = {},
                    onDelete = {},
                    onRetry = {},
                    ratio = PebbleCardFixtures.ROOFTOP_RATIO,
                    soulsById = PebbleCardFixtures.soulsById,
                    domains = PebbleCardFixtures.domains,
                    // Beside its list, as the entry decides (#940): the list is the way back.
                    showBack = false,
                    onBack = {},
                    zone = PebbleCardFixtures.zone,
                )
            }
        },
    )
}

@PreviewTest
@PreviewWideTall
@Composable
fun PathPebbleListDetailOpen() {
    PebblesTheme { PathPebblePair() }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 1024, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun PathPebbleListDetailOpenDark() {
    PebblesTheme { PathPebblePair() }
}

private val storeItems: List<GlyphGridItem> =
    listOf(
        previewItem,
        GlyphGridItem(
            glyph = Glyph(id = "g2", name = "Loop", strokes = listOf(loopStroke), viewBox = "0 0 200 200", userId = "u2"),
            price = 7,
            owned = false,
            createdAt = null,
            acquiredAt = null,
        ),
        GlyphGridItem(
            glyph = Glyph(id = "g3", name = "Cross", strokes = crossStrokes, viewBox = "0 0 200 200", userId = "u3"),
            price = 9,
            owned = false,
            createdAt = null,
            acquiredAt = null,
        ),
        GlyphGridItem(
            glyph = Glyph(id = "g4", name = "Peak", strokes = listOf(peakStroke), viewBox = "0 0 200 200", userId = "u4"),
            price = 5,
            owned = false,
            createdAt = null,
            acquiredAt = null,
        ),
    )

@Composable
private fun GlyphsPair(detail: @Composable () -> Unit) {
    ListDetailPreviewFrame(
        tab = PebblesKey.You,
        list = {
            GlyphsListContent(
                uiState = GlyphsUiState.Content(tab = GlyphTab.COMMU, items = storeItems, karma = 21, isLoadingTab = false),
                didRenameFail = false,
                // A list pane: the tabs sit at the bottom of the pane, not the window's edge.
                toolbarOnEndEdge = false,
                onBack = {},
                onCarve = {},
                onSelectTab = {},
                onOpenGlyph = {},
                onRename = {},
            )
        },
        detail = detail,
    )
}

@Composable
private fun GlyphDetailPane() {
    GlyphDetailSurface {
        GlyphDetailDrawerContent(
            hapticsOn = true,
            item = previewItem,
            isOwned = false,
            acquiredAt = null,
            currentBalance = 21,
            isBuying = false,
            errorRes = null,
            onConfirm = { true },
        )
    }
}

@PreviewTest
@PreviewWideTall
@Composable
fun GlyphsListDetailIdle() {
    PebblesTheme { GlyphsPair { GlyphsPlaceholder() } }
}

@PreviewTest
@PreviewWideTall
@Composable
fun GlyphsListDetailOpen() {
    PebblesTheme { GlyphsPair { GlyphDetailPane() } }
}

@PreviewTest
@Preview(showBackground = true, widthDp = 1024, heightDp = 720, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun GlyphsListDetailOpenDark() {
    PebblesTheme { GlyphsPair { GlyphDetailPane() } }
}
