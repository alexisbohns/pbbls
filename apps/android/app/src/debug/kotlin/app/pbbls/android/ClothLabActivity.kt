package app.pbbls.android

import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.cloth.ClothPictureStoring
import app.pbbls.android.core.data.cloth.ClothPicturing
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.ContrastLevel
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.designsystem.SpineColors
import app.pbbls.android.core.designsystem.pebblesColorScheme
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject

/** Where the app keeps its drawn pictures, under `cacheDir`. */
private val KEPT_PICTURES = listOf("cloth-pictures", "stone-pictures")

/**
 * The cloth lab (#2012): a debug-only launcher entry that shows what the cloth engine draws and times it on a real
 * phone. No network, no account, nobody's data.
 *
 * `am start -S -n <app>/app.pbbls.android.ClothLabActivity --es run <name>`: `clear`, `pictures`, `timings`, `memory`,
 * `look --es page sand` to open a page, `cover --es state <name>` to open one state of the month's cover, or `covers` to
 * save a screenshot of every state of it in `cloth-lab/cover/`.
 *
 * `month` opens the real month page and its deck ([MonthLabState]: `--ei pebbles`, `--ez plain`, `--ei hold`,
 * `--ei away`, `--ez night`, and `--ez fresh`, which first drops every kept picture). `theme`, sent without `-S`, changes
 * the page's light. `prepared` times the first pictures asked for some seconds after `prepare()` (`--es first sand`), and
 * `disk` a picture read back from the store. `--ez alone true` times `prepared` past the queue and the store. It writes `<name>.json` and its pictures in the app's external files
 * (`cloth-lab/`), and ends with one log line, tag `cloth-lab`: `<name> done` or `<name> failed: <why>`.
 *
 * `clear` forgets every kept program, the app's and the driver's, and ends its process: the next run builds from
 * nothing. Extras of `timings`: `--ei times 20`, `--es first sand`, and `--ez urgent true`, which leaves the drawing
 * thread at the screen's priority and not at the one the app gives its cloth.
 */
@AndroidEntryPoint
class ClothLabActivity : ComponentActivity() {
    /** The app's own pictures, for the cover alone: nothing is made of them for the runs that time the engine. */
    @Inject
    lateinit var cloth: Lazy<ClothPicturing>

    @Inject
    lateinit var stones: Lazy<StonePicturing>

    /** The app's own store, for the run that times a picture read back from the disk. */
    @Inject
    lateinit var pictures: Lazy<ClothPictureStoring>

    private var cover by mutableStateOf(COVER_STATES.first())
    private var month by mutableStateOf<MonthLabState?>(null)
    private var night by mutableStateOf(false)
    private var shot by mutableStateOf<CompletableDeferred<ImageBitmap>?>(null)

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
        // Before a store is made: what was drawn before is drawn again.
        if (intent.getBooleanExtra("fresh", false)) KEPT_PICTURES.forEach { File(cacheDir, it).deleteRecursively() }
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
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                    val state = month
                    if (state == null) Lab() else MonthLab(lab.set, state, night, cloth.get(), stones.get())
                }
            }
        }
        if (savedInstanceState == null) start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        start()
    }

    override fun onStart() {
        super.onStart()
        cloth.get().setPaused(false)
        stones.get().setPaused(false)
    }

    override fun onDestroy() {
        thread.close()
        super.onDestroy()
    }

    private fun start() {
        when (val name = intent.getStringExtra("run")) {
            null -> Unit
            "month" -> {
                night = intent.getBooleanExtra("night", false)
                month =
                    MonthLabState(
                        pebbles = intent.getIntExtra("pebbles", 24),
                        plain = intent.getBooleanExtra("plain", false),
                        hold = intent.getIntExtra("hold", 0).toLong(),
                        away = intent.getIntExtra("away", 0).toLong(),
                    )
            }
            "theme" -> night = !night
            "look" -> open(ClothLabPage.valueOf((intent.getStringExtra("page") ?: "bands").uppercase()))
            "cover" -> {
                val asked = intent.getStringExtra("state")
                val found = COVER_STATES.firstOrNull { it.name == asked }
                if (found == null) {
                    Log.e(CLOTH_LAB_TAG, "cover failed: no state $asked, among ${COVER_STATES.joinToString { it.name }}")
                } else {
                    cover = found
                    page = ClothLabPage.COVER
                }
            }
            else -> run(name)
        }
    }

    private fun open(next: ClothLabPage) {
        page = next
        if (next != ClothLabPage.COVER) run("look")
    }

    /** The app's own queue is the main thread's, which the lint holds apart from the other runs of [run]. */
    private suspend fun prepared(): JSONObject {
        val sandFirst = intent.getStringExtra("first") == "sand"
        return if (intent.getBooleanExtra("alone", false)) lab.preparedAlone(sandFirst) else lab.prepared(cloth.get(), sandFirst)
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
                        "memory" -> lab.memory(intent.getIntExtra("times", 40))
                        "prepared" -> prepared()
                        "disk" -> lab.disk(pictures.get(), intent.getIntExtra("times", 20))
                        "covers" -> covers()
                        "look" -> {
                            shown = lab.look(checkNotNull(page))
                            JSONObject().put("shown", shown.size)
                        }
                        else -> error("no run $name")
                    }
                report = found.toString(1)
                val suffix =
                    listOf(
                        found.optString("programs"),
                        found.optString("first"),
                        "alone".takeIf { intent.getBooleanExtra("alone", false) }.orEmpty(),
                    ).filter { it.isNotEmpty() && (name == "timings" || name == "prepared") }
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

    /** Opens every state of the cover in turn, and saves each once it is drawn. */
    private suspend fun covers(): JSONObject {
        val out = File(lab.folder, "cover").apply { deleteRecursively() }.also { it.mkdirs() }
        page = ClothLabPage.COVER
        try {
            COVER_STATES.forEach { state ->
                said = "cover ${state.name}"
                val next = CompletableDeferred<ImageBitmap>()
                shot = next
                cover = state
                // Not `withTimeout`: its cancellation would end the run without a word.
                val drawn = withTimeoutOrNull(90_000) { next.await() } ?: error("not drawn in time: ${state.name}")
                val picture = drawn.asAndroidBitmap()
                withContext(thread) {
                    File(out, "${state.name}.png").outputStream().use {
                        check(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) { "no PNG for ${state.name}" }
                    }
                }
                lab.log("cover ${state.name}")
            }
        } finally {
            shot = null
        }
        return JSONObject().put("saved", COVER_STATES.size)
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
            if (page == ClothLabPage.COVER) {
                val waiting = shot
                CoverLab(
                    lab.set,
                    cover,
                    remember { cloth.get() },
                    remember { stones.get() },
                    onChoose = { cover = it },
                    onShot = waiting?.let { { picture -> it.complete(picture) } },
                    modifier = Modifier.fillMaxSize(),
                )
                return@Column
            }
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
