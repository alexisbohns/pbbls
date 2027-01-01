package app.pbbls.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.LocalEmotionPaletteService
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.data.SupabaseService
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The Spine lab (#1122, plan Task 4.5): a debug-only launcher entry showing the
 * lit stones and the fixture week on a device before Part 6 wires the Spine into
 * the Path. No network: the brand scheme following the system's dark mode, ten tabs,
 * pressable stones. Hilt is here for the stones' pictures and the emotions' service. The Objects tab is the fixture week dressed for the moment objects; the Held tab is the
 * opened page for each model, the Fly tab opens them from the week with the load delayed. Edit and Success show the stone
 * of those two pages, Blank the moments that have none.
 */
@AndroidEntryPoint
class SpineLabActivity : ComponentActivity() {
    @Inject
    lateinit var stones: StonePicturing

    @Inject
    lateinit var supabase: SupabaseService

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val palettes = labPalettes(supabase)
        setContent {
            PebblesTheme {
                Surface(color = PebblesTheme.spine.colors.ground, modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalStonePictures provides stones,
                        LocalEmotionPaletteService provides palettes,
                    ) { SpineLab() }
                }
            }
        }
    }
}

/** The tabs that draw a week, and so the layout. */
private val LAYOUT_TABS = setOf(1, 2, 6)

private val TABS = listOf("Stones", "Week", "Objects", "Month", "Held", "Fly", "Dense", "Edit", "Success", "Blank")

@Composable
private fun SpineLab() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The Path's layout, as Settings offers it: the Week, Objects and Dense tabs draw it, switched here without a restart.
    var layout by rememberSaveable { mutableStateOf(PathLayout.OPEN) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
            TABS.forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        if (tab in LAYOUT_TABS) {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PathLayout.entries.forEach { option ->
                    FilterChip(selected = layout == option, onClick = { layout = option }, label = { Text(option.raw) })
                }
            }
        }
        when (tab) {
            0 ->
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    LitStoneGallery(pressable = true)
                    LitStoneSeeds(pressable = true)
                }
            1 -> SpineLabWeek(Modifier.fillMaxSize(), layout = layout)
            2 -> SpineLabWeek(Modifier.fillMaxSize(), entry = SpineFixtureObjects.entry, layout = layout)
            3 -> SpineLabMonth(Modifier.fillMaxSize())
            4 -> HeldLab(Modifier.fillMaxSize())
            5 -> FlyLab(Modifier.fillMaxSize())
            7 -> EditLab(Modifier.fillMaxSize())
            8 -> SuccessLab(Modifier.fillMaxSize())
            9 -> BlankLab(Modifier.fillMaxSize())
            else -> SpineLabWeek(Modifier.fillMaxSize(), entry = SpineFixtureDense.entry, layout = layout)
        }
    }
}
