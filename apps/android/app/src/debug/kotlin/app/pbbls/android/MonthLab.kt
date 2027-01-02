package app.pbbls.android

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import app.pbbls.android.core.data.DayView
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.wrap.WrapLookups
import app.pbbls.android.features.path.wrap.intro.IntroLedger
import app.pbbls.android.features.path.wrap.month.MonthIntro
import app.pbbls.android.features.path.wrap.month.MonthPage
import kotlinx.coroutines.delay

/** How the real month page is opened: `am start … --es run month`, with these as extras. */
internal data class MonthLabState(
    val pebbles: Int = 24,
    val plain: Boolean = false,
    /** Milliseconds of empty screen before the page, for a measure to start on. */
    val hold: Long = 0,
    /** Milliseconds into the page when it loses the focus for a while, as the Path's pager would; 0, never. */
    val away: Long = 0,
)

/** How long the page is left for when [MonthLabState.away] takes its focus. */
private const val AWAY_MS = 1500L

/**
 * The real month page and its deck (#2012), over the fixtures' October with a made-up cover of [state]'s pebbles. No
 * network, no account, and no haptics. [night] is the lab's own light, whatever the phone is set to.
 */
@Composable
internal fun MonthLab(
    set: ClothLabSet,
    state: MonthLabState,
    night: Boolean,
    cloth: ClothPicturing,
    stones: StonePicturing,
) {
    val made = remember(state) { CoverMonth(set, CoverState(pebbles = state.pebbles)) }
    val fixture = SpineFixtureWeek.monthWrap
    val wrap = remember(made) { fixture.copy(cover = made.wrap.cover, pebbles = state.pebbles, people = made.wrap.people) }
    val lookups =
        remember(made) {
            val others = SpineFixtureWeek.lookups
            WrapLookups(
                moment = { made.lookups.moment(it) ?: others.moment(it) },
                soul = { made.lookups.soul(it) ?: others.soul(it) },
                family = others.family,
                domain = others.domain,
                paletteFor = others.paletteFor,
                familiesFor = { made.lookups.familiesFor(it) ?: others.familiesFor(it) },
                emotion = others.emotion,
            )
        }
    val intro = remember(state) { if (state.plain) null else MonthIntro(IntroLedger(), haptics = null) }
    var shown by remember(state) { mutableStateOf(state.hold == 0L) }
    var focused by remember(state) { mutableStateOf(true) }
    LaunchedEffect(state) {
        delay(state.hold)
        shown = true
        if (state.away > 0) {
            delay(state.away)
            focused = false
            delay(AWAY_MS)
            focused = true
        }
    }

    val configuration =
        Configuration(LocalConfiguration.current).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
    CompositionLocalProvider(
        LocalConfiguration provides configuration,
        LocalClothPictures provides cloth,
        LocalStonePictures provides stones,
    ) {
        PebblesTheme {
            Box(Modifier.fillMaxSize().background(PebblesTheme.spine.colors.ground)) {
                if (!shown) return@Box
                // As the Path does when a month's page opens.
                LaunchedEffect(Unit) { cloth.prepare() }
                MonthPage(
                    wrap = wrap,
                    lookups = lookups,
                    dayView = DayView.CIRCLE,
                    onDayView = {},
                    onWeek = {},
                    onOpen = {},
                    focused = focused,
                    modifier = Modifier.fillMaxSize(),
                    intro = intro,
                )
            }
        }
    }
}
