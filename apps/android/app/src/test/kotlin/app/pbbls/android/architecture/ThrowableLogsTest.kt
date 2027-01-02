package app.pbbls.android.architecture

import com.lemonappdev.konsist.api.Konsist
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The exception of a request holds its URL, and that of a decoding what it was reading: a person's name or words. Such a
 * failure is logged by `logFailure`, which prints neither. What is left passes the throwable of something local (a picked
 * photo, a stone's program, a missing app). Only ever lower these, unless the new one is as local.
 */
class ThrowableLogsTest {
    @Test
    fun `no new log prints an exception whole`() {
        val found = sources().mapValues { (_, text) -> WHOLE.findAll(text).count() }.filterValues { it > 0 }
        assertEquals(LOCAL, found)
    }

    @Test
    fun `no log quotes an exception's message`() {
        assertEquals(emptyMap<String, List<String>>(), offenders(MESSAGE))
    }

    /** A Storage path starts with the user's id. */
    @Test
    fun `no log names a Storage path or an account`() {
        assertEquals(emptyMap<String, List<String>>(), offenders(PATH_OR_ACCOUNT))
    }

    /** The rules are patterns: one that stopped matching would pass for ever. */
    @Test
    fun `the patterns see what they forbid`() {
        listOf(
            """Log.e(TAG, "load failed", it)""",
            """AndroidLog.e(TAG, "${'$'}label failed", it)""",
            """android.util.Log.w("links", "failed", e)""",
            "Log.w(\n    TAG,\n    \"failed\",\n    it.result.throwable,\n)",
        ).forEach { assertEquals(it, 1, WHOLE.findAll(it).count()) }
        listOf("""Log.w(TAG, "no session")""", """logFailure(TAG, "load failed", it, Log.WARN)""")
            .forEach { assertEquals(it, 0, WHOLE.findAll(it).count()) }
        assertEquals(1, MESSAGE.findAll("""Log.e(TAG, "failed: ${'$'}{e.message}")""").count())
        listOf("storagePath", "{snap.storagePath}", "prefix", "storagePrefix", "userId", "{owner.userId}").forEach {
            assertEquals(it, 1, PATH_OR_ACCOUNT.findAll("""logFailure(TAG, "failed for ${'$'}$it", e)""").count())
        }
    }

    /** The app alone: `baselineprofile` is a benchmark and never ships. */
    private fun sources(): Map<String, String> =
        Konsist
            .scopeFromProject(sourceSetName = "main")
            .files
            .filter { "app/src/main/" in it.path }
            .associate { it.path.substringAfter("$ROOT/") to it.text }

    private fun offenders(pattern: Regex): Map<String, List<String>> =
        sources().mapValues { (_, text) -> pattern.findAll(text).map { it.value }.toList() }.filterValues { it.isNotEmpty() }

    private companion object {
        const val ROOT = "kotlin/app/pbbls/android"

        /** A third argument to `Log`. */
        val WHOLE = Regex("""Log\.(?:wtf|[vdiwe])\(\s*[\w"-]+,\s*"[^"]*",\s*[^\s)]""")
        val MESSAGE = Regex("""(?:Log\.[a-z]+|logFailure|onLog)\([^"\n]*"[^"\n]*\$\{[^}]*(?:[mM]essage|stackTraceToString)""")
        val PATH_OR_ACCOUNT =
            Regex("""(?:Log\.[a-z]+|logFailure|onLog)\([^"]*"[^"\n]*\$\{?[\w.]*(?:[pP]ath|[pP]refix|[uU]serId|[oO]wnerId)\b""")
        val LOCAL =
            mapOf(
                "core/data/ExifCaptureDate.kt" to 1,
                "core/data/LinkDeclines.kt" to 1,
                "core/data/SettingsStore.kt" to 2,
                "core/data/cloth/ClothPictures.kt" to 5,
                "core/data/cloth/ClothRings.kt" to 1,
                "core/data/stones/StoneBuildMarks.kt" to 4,
                "core/data/stones/StoneGl.kt" to 3,
                "core/data/stones/StoneHint.kt" to 3,
                "core/data/stones/StonePictureStore.kt" to 2,
                "core/data/stones/StonePictures.kt" to 8,
                "core/data/stones/StoneProgramFiles.kt" to 1,
                "core/data/voice/VoiceCapture.kt" to 2,
                "core/data/voice/VoiceEngine.kt" to 1,
                "core/data/voice/VoiceRecorder.kt" to 2,
                "core/designsystem/LegalDocs.kt" to 1,
                "core/ui/souls/SoulChooserSearchField.kt" to 1,
                "features/home/HomeScreen.kt" to 1,
                "features/home/camera/CameraMoment.kt" to 2,
                "features/home/wraps/HomeWrapScreen.kt" to 1,
                "features/lab/LabScreen.kt" to 1,
                "features/path/EditMomentViewModel.kt" to 2,
                "features/path/batch/BatchPhoto.kt" to 3,
                "features/path/capture/CaptureFlowScreen.kt" to 1,
                "features/path/capture/CaptureFlowViewModel.kt" to 4,
                "features/path/card/block/WaxSealImages.kt" to 1,
                "features/path/complete/CompleteFlowViewModel.kt" to 1,
                "features/path/complete/ceremony/StoneCeremonyVibrator.kt" to 1,
                "features/path/objects/forms/ObjectGrainTiles.kt" to 1,
                "features/path/spine/SpineWeek.kt" to 1,
                "features/path/voice/VoiceFormSheets.kt" to 1,
                "features/path/wrap/intro/IntroVibrator.kt" to 2,
                "features/profile/components/YouCommunityCallout.kt" to 1,
                "features/profile/support/CrisisResourcesScreen.kt" to 3,
            )
    }
}
