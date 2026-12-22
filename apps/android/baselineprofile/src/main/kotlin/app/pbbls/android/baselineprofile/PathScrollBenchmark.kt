package app.pbbls.android.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

/**
 * Frame times while the Path's current week is flung down and up three times (#1813). Only the
 * flings are measured: the launch, the sign-in and the tab tap are in the setup block.
 *
 * The committed profile is required, as in [StartupBenchmark]. The account is `BENCHMARK_EMAIL` /
 * `BENCHMARK_PASSWORD`; give it a full current week (a day with eight moments of mixed card models),
 * or there is little to scroll. The layout measured is the one saved on the device.
 *
 * Run by hand: `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest
 * -Pandroid.testInstrumentationRunnerArguments.class=app.pbbls.android.baselineprofile.PathScrollBenchmark`.
 * It uninstalls the app when it ends, so never run it on a phone whose app holds anything to keep.
 * It compiles but has not run yet: it needs that account.
 */
@RunWith(JUnit4::class)
class PathScrollBenchmark {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun scrollPath() =
        rule.measureRepeated(
            packageName = PACKAGE_NAME,
            metrics = listOf(FrameTimingMetric()),
            compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
            iterations = ITERATIONS,
            setupBlock = {
                killProcess()
                startActivityAndWait()
                check(ensureSignedIn(testAccount())) { "Set BENCHMARK_EMAIL and BENCHMARK_PASSWORD" }
                openPath()
            },
        ) {
            flingPathWeek(FLINGS)
        }

    private companion object {
        const val ITERATIONS = 5
        const val FLINGS = 3
    }
}
