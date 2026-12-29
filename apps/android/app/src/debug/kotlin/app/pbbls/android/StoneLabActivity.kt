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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.stones.GlStoneStudios
import app.pbbls.android.core.data.stones.StonePicturing
import app.pbbls.android.core.designsystem.PebblesTheme
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject

private const val TAG = STONE_LAB_TAG
private const val SCROLL = "scroll"
private const val LIST = "list"
private const val LIGHT = "light"

/**
 * The stone lab (#1899): a debug-only launcher entry that draws and times the new stones on a real phone. No network,
 * no account; only `list` and `light` use the app's own pictures. Each run is a button, or `am start -S -n
 * <app>/app.pbbls.android.StoneLabActivity --es run <name>`: `clear`, `timings`, `pictures`, `numbers`, `dense`,
 * `births`, `memory`, `scroll`, `list`, `light`, `look`. It writes `<name>.json` and its pictures in the app's external files
 * (`stone-lab/`), and ends with one log line, tag `stones-lab`: `<name> done` or `<name> failed: <why>`.
 *
 * `-S` starts a fresh process. `clear` forgets every kept program, the lab's and the driver's, and ends its process: the
 * next run builds from nothing. Extras: `--ei times 5` is how often a warm thing is measured, `--es first mended-basalt`
 * picks the stone `dense` lays out cold, `--ei seconds 60` has `light` lean that one matter for so long,
 * `--ef scale 0.75` draws its moving light, and `births` its images, smaller, `--ez hint false` keeps its performance
 * hints from the phone, `--ez urgent true` leaves the drawing thread at the screen's priority.
 *
 * Built with `-PlabApp` it is an app of its own, beside the real one.
 */
@AndroidEntryPoint
class StoneLabActivity : ComponentActivity() {
    /** The app's own, made only if a run needs it: the others measure without. */
    @Inject
    lateinit var pictures: Lazy<StonePicturing>

    @Inject
    lateinit var studios: Lazy<GlStoneStudios>

    /** The run under way. */
    private var running by mutableStateOf<String?>(null)
    private var said by mutableStateOf("")
    private var report by mutableStateOf("")
    private var scroll by mutableStateOf<StoneScroll?>(null)
    private var list by mutableStateOf<StoneList?>(null)
    private var light by mutableStateOf<StoneLeaning?>(null)

    private lateinit var lab: StoneLab

    /** GL and the layouts belong to one thread, as in the app. */
    private lateinit var thread: ExecutorCoroutineDispatcher

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        thread = Executors.newSingleThreadExecutor { Thread(it, TAG) }.asCoroutineDispatcher()
        lab = StoneLab(applicationContext, File(getExternalFilesDir(null), "stone-lab").apply { mkdirs() }, ::say)
        setContent {
            PebblesTheme {
                Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) { Lab() }
            }
        }
        if (savedInstanceState == null) start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        // The system may start the activity again, just after an install for one.
        running?.let { Log.e(TAG, "$it failed: its screen was closed") }
        thread.close()
    }

    private fun say(what: String) = runOnUiThread { said = what }

    private fun start(intent: Intent) {
        val name = intent.getStringExtra("run") ?: return
        val options =
            StoneLabOptions(
                times = intent.getIntExtra("times", 7),
                first = intent.getStringExtra("first") ?: "labradorite",
                urgent = intent.getBooleanExtra("urgent", false),
                seconds = intent.getIntExtra("seconds", 0),
                movingScale = intent.getFloatExtra("scale", 1f),
                hint = intent.getBooleanExtra("hint", true),
            )
        run(name, options)
    }

    private fun run(
        name: String,
        options: StoneLabOptions,
    ) {
        if (running != null) {
            Log.w(TAG, "$name failed: another run is not over")
            return
        }
        running = name
        report = ""
        scroll = null
        list = null
        light = null
        lifecycleScope.launch {
            val result =
                runCatchingCancellable {
                    withContext(thread) { lab.begin(name, options) }
                    val found =
                        when (name) {
                            SCROLL -> scroll()
                            LIST -> list()
                            LIGHT -> light(options)
                            else -> withContext(thread) { lab.runs.getValue(name)(options) }
                        }
                    report = found.toString(1)
                    withContext(thread) { File(lab.folder, "${fileName(name, found)}.json").writeText(report) }
                    check(!found.has(StoneLab.FAILED)) { found.getString(StoneLab.FAILED) }
                }
            running = null
            result
                .onSuccess { say("$name done") }
                .onSuccess { Log.i(TAG, "$name done") }
                .onFailure { say("$name failed: $it") }
                .onFailure { Log.e(TAG, "$name failed: ${it.causes()}") }
            if (name == StoneLab.CLEAR) {
                // What this process holds must not be written back.
                finishAndRemoveTask()
                Process.killProcess(Process.myPid())
            }
        }
    }

    /** The timings are asked for twice, from nothing and from kept programs: neither writes over the other. */
    private fun fileName(
        name: String,
        found: JSONObject,
    ) = listOf(name, found.optString("programsAtStart"), found.optString("coldFirst")).filter { it.isNotEmpty() }.joinToString("-")

    private fun Throwable.causes(): String = generateSequence(this) { it.cause }.joinToString(" < ").replace('\n', ' ')

    private suspend fun scroll(): JSONObject {
        val run = StoneScroll(lab, thread, ::say)
        scroll = run
        return withContext(AndroidUiDispatcher.Main) { run.run(window) }
    }

    private suspend fun list(): JSONObject {
        val run = StoneList(pictures.get(), lab.density, ::say)
        list = run
        return withContext(AndroidUiDispatcher.Main) { run.run(window) }
    }

    private suspend fun light(options: StoneLabOptions): JSONObject {
        val run = StoneLeaning(applicationContext, pictures.get(), studios.get(), lab.density, ::say)
        light = run
        return withContext(AndroidUiDispatcher.Main) { run.run(window, options) }
    }

    @Composable
    private fun Lab() {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
                for (name in lab.runs.keys + SCROLL + LIST + LIGHT) {
                    val options =
                        StoneLabOptions(times = 7, first = "labradorite", urgent = false, seconds = 0, movingScale = 1f, hint = true)
                    Button(onClick = { run(name, options) }, enabled = running == null) { Text(name) }
                }
            }
            Text(said, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            val scroll = scroll
            val list = list
            val light = light
            when {
                light != null && running != null -> LeaningStone(light)
                list != null && running != null -> StoneListRows(list)
                scroll != null && running != null -> StoneScrollList(scroll)
                running == null && said.startsWith("look") ->
                    LazyColumn {
                        // One pixel of the picture on one pixel of the screen.
                        items(lab.sheets) { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.None) }
                    }
                else ->
                    Text(
                        report,
                        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
            }
        }
    }
}
