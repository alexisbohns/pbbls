package app.pbbls.android

import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.designsystem.ContrastLevel
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineColors
import app.pbbls.android.core.designsystem.pebblesColorScheme
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * The cloth lab (#2012): a debug-only launcher entry that shows what the cloth engine draws and times it on a real
 * phone. No network, no account, nobody's data.
 *
 * `am start -S -n <app>/app.pbbls.android.ClothLabActivity --es run <name>`: `clear`, `pictures`, `timings`, `memory`,
 * or `look --es page sand` to open a page. It writes `<name>.json` and its pictures in the app's external files
 * (`cloth-lab/`), and ends with one log line, tag `cloth-lab`: `<name> done` or `<name> failed: <why>`.
 *
 * `clear` forgets every kept program, the app's and the driver's, and ends its process: the next run builds from
 * nothing. Extras of `timings`: `--ei times 20`, `--es first sand`, and `--ez urgent true`, which leaves the drawing
 * thread at the screen's priority and not at the one the app gives its cloth.
 */
class ClothLabActivity : ComponentActivity() {
    private var said by mutableStateOf("")
    private var report by mutableStateOf("")
    private var page by mutableStateOf<ClothLabPage?>(null)
    private var shown by mutableStateOf<List<Pair<ClothLabPicture, ClothLabDrawn>>>(emptyList())
    private var running = false

    private lateinit var lab: ClothLab
    private lateinit var thread: ExecutorCoroutineDispatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val priority =
            if (intent.getBooleanExtra("urgent", false)) Process.THREAD_PRIORITY_DEFAULT else Process.THREAD_PRIORITY_BACKGROUND
        thread =
            Executors
                .newSingleThreadExecutor { work ->
                    Thread({
                        Process.setThreadPriority(priority)
                        work.run()
                    }, CLOTH_LAB_TAG)
                }.asCoroutineDispatcher()
        val folder = File(getExternalFilesDir(null), "cloth-lab").apply { mkdirs() }
        lab = ClothLab(applicationContext, folder, thread) { said = it }
        setContent {
            PebblesTheme {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) { Lab() }
            }
        }
        if (savedInstanceState == null) start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        start()
    }

    override fun onDestroy() {
        thread.close()
        super.onDestroy()
    }

    private fun start() {
        when (val name = intent.getStringExtra("run")) {
            null -> Unit
            "look" -> open(ClothLabPage.valueOf((intent.getStringExtra("page") ?: "bands").uppercase()))
            else -> run(name)
        }
    }

    private fun open(next: ClothLabPage) {
        page = next
        run("look")
    }

    private fun run(name: String) {
        if (running) {
            Log.w(CLOTH_LAB_TAG, "$name failed: another run is not over")
            return
        }
        running = true
        said = "$name, wait"
        report = ""
        lifecycleScope.launch {
            runCatchingCancellable {
                val found =
                    when (name) {
                        "clear" -> lab.clear()
                        "pictures" -> lab.pictures(::paper)
                        "timings" ->
                            lab.timings(intent.getIntExtra("times", 20), intent.getStringExtra("first") == "sand")
                        "memory" -> lab.memory()
                        "look" -> {
                            shown = lab.look(checkNotNull(page))
                            JSONObject().put("shown", shown.size)
                        }
                        else -> error("no run $name")
                    }
                report = found.toString(1)
                val suffix = listOf(found.optString("programs"), found.optString("first")).filter { name == "timings" }
                File(lab.folder, (listOf(name) + suffix).joinToString("-") + ".json").writeText(report)
            }.onSuccess {
                said = "$name done"
                lab.log("$name done")
            }.onFailure {
                said = "$name failed: $it"
                Log.e(CLOTH_LAB_TAG, "$name failed", it)
            }
            running = false
            if (name == "clear") {
                // What this process holds must not be written back.
                finishAndRemoveTask()
                Process.killProcess(Process.myPid())
            }
        }
    }

    /** The brand's paper, and the same from the phone's wallpaper. */
    private fun paper(paper: ClothPaper): Int {
        val night = paper == ClothPaper.NIGHT || paper == ClothPaper.WALLPAPER_NIGHT
        val scheme =
            when (paper) {
                ClothPaper.DAY, ClothPaper.NIGHT -> pebblesColorScheme(night, ContrastLevel.STANDARD)
                ClothPaper.WALLPAPER_DAY -> dynamicLightColorScheme(this)
                ClothPaper.WALLPAPER_NIGHT -> dynamicDarkColorScheme(this)
            }
        return SpineColors.from(scheme, night).stock.toArgb()
    }

    @Composable
    private fun Lab() {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            ) {
                ClothLabPage.entries.forEach {
                    FilterChip(selected = page == it, onClick = { open(it) }, label = { Text(it.title) })
                }
            }
            Text(said, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                items(shown) { (picture, drawn) -> Picture(picture, drawn) }
                item { Text(report, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp)) }
            }
        }
    }

    @Composable
    private fun Picture(
        picture: ClothLabPicture,
        drawn: ClothLabDrawn,
    ) {
        val density = LocalDensity.current
        Column(Modifier.fillMaxWidth().background(Color(paper(picture.paper))).padding(vertical = 4.dp)) {
            Text(
                picture.name,
                style = MaterialTheme.typography.labelSmall,
                color = if (picture.night) Color.White else Color.Black,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                // Pixel for pixel: the picture is as large as it was drawn.
                Image(
                    bitmap = drawn.cloth.asImageBitmap(),
                    contentDescription = picture.name,
                    contentScale = ContentScale.FillBounds,
                    modifier = with(density) { Modifier.requiredSize(drawn.cloth.width.toDp(), drawn.cloth.height.toDp()) },
                )
                val patch = drawn.patch ?: return@Box
                Image(
                    bitmap = patch.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier =
                        with(density) {
                            Modifier
                                .offset(y = (picture.patchAt + CLOTH_LAB_PAD).dp - (patch.height / 2).toDp())
                                .requiredSize(patch.width.toDp(), patch.height.toDp())
                        },
                )
            }
        }
    }
}
