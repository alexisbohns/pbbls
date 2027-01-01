package app.pbbls.android.architecture

import com.lemonappdev.konsist.api.Konsist
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The exception of a request holds its URL, and that of a decoding what it was reading: a person's name or words. Where a
 * moment is recorded, a failure is logged by `logFailure`, which prints neither. What is left passes the throwable of
 * something local (a picked photo, a missing app); `PhotoAnswer` is older and waits its turn. Only ever lower these.
 */
class ThrowableLogsTest {
    @Test
    fun `where a moment is recorded, no new log prints an exception whole`() {
        val found =
            Konsist
                .scopeFromProject(sourceSetName = "main")
                .files
                .filter { file ->
                    SCANNED.any {
                        file.packagee
                            ?.name
                            .orEmpty()
                            .startsWith("$ROOT.$it")
                    }
                }.associate { it.nameWithExtension to WHOLE.findAll(it.text).count() }
                .filterValues { it > 0 }
        assertEquals(LOCAL, found)
    }

    private companion object {
        const val ROOT = "app.pbbls.android.features.path"
        val SCANNED = listOf("batch", "capture", "complete", "kept", "people", "sentence", "sharing")
        val WHOLE = Regex("""\bLog\.[a-z]+\(\s*TAG,\s*"[^"]*",\s*[a-z]\w*\s*,?\s*\)""")
        val LOCAL =
            mapOf(
                "BatchPhoto.kt" to 3,
                "CaptureFlowScreen.kt" to 1,
                "CaptureFlowViewModel.kt" to 4,
                "CompleteFlowViewModel.kt" to 1,
                "PhotoAnswer.kt" to 2,
                "StoneCeremonyVibrator.kt" to 1,
            )
    }
}
