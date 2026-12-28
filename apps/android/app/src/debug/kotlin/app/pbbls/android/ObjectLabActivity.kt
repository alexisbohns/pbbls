package app.pbbls.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.di.DefaultDispatcher
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.MomentObjectForm
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles
import app.pbbls.android.features.path.objects.logic.MomentObjects
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The object lab (#1744): a debug-only launcher entry showing every drawn moment object over the fixtures, and the card picker over three of them, on a
 * device, at both sizes, on paper and at night, at font scale 1 and 2, left to right and right to left. No services and
 * no network: the photos are drawn in code ([ObjectLabPhotos]) and the chrome follows the system, like the Spine lab.
 * Hilt is here for the dispatcher the grain tiles are warmed on, and for the stones' pictures.
 */
@AndroidEntryPoint
class ObjectLabActivity : ComponentActivity() {
    @Inject
    @DefaultDispatcher
    lateinit var defaultDispatcher: CoroutineDispatcher

    @Inject
    lateinit var stones: StonePicturing

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PebblesTheme {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalStonePictures provides stones) { ObjectLab(defaultDispatcher, lifecycleScope) }
                }
            }
        }
    }
}

@Composable
private fun ObjectLab(
    defaultDispatcher: CoroutineDispatcher,
    scope: CoroutineScope,
) {
    // The tiles the drawn models ask for, made off the main thread; a model that draws first makes its own, once.
    LaunchedEffect(Unit) {
        val kinds =
            MomentObjects.all
                .filter { MomentObjectDrawings.of(it) != null }
                .flatMap { it.grains }
                .toSet()
        withContext(defaultDispatcher) { ObjectGrainTiles.prewarm(kinds) }
    }
    var night by rememberSaveable { mutableStateOf(false) }
    var large by rememberSaveable { mutableStateOf(false) }
    var opened by rememberSaveable { mutableStateOf(false) }
    var rtl by rememberSaveable { mutableStateOf(false) }
    var picker by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = night, onClick = { night = !night }, label = { Text(if (night) "Night" else "Paper") })
            FilterChip(selected = large, onClick = { large = !large }, label = { Text(if (large) "Font 2" else "Font 1") })
            FilterChip(selected = opened, onClick = { opened = !opened }, label = { Text(if (opened) "Opened" else "Path") })
            FilterChip(selected = rtl, onClick = { rtl = !rtl }, label = { Text(if (rtl) "RTL" else "LTR") })
            FilterChip(selected = picker, onClick = { picker = !picker }, label = { Text("Picker") })
        }
        ObjectLabContent(
            night = night,
            fontScale = if (large) 2f else 1f,
            form = if (opened) MomentObjectForm.OPENED else MomentObjectForm.PATH,
            modifier = Modifier.weight(1f),
            rtl = rtl,
            picker = if (picker) ({ ObjectLabPicker(scope) }) else null,
        )
    }
}
