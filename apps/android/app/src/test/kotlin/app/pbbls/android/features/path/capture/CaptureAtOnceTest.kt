package app.pbbls.android.features.path.capture

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.pbbls.android.R
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.InMemoryPrefs
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.OffsetDateTime

/** A shot or a stopped recording over a page with nothing on it: kept at once, for the person alone (contract 2). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CaptureAtOnceTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val keptAtOnce = CaptureFlowEffect.Kept("moment-new", keptAtOnce = true)

    /** An empty page, or the start page when [atStart]. */
    private fun TestScope.page(
        handle: SavedStateHandle = SavedStateHandle(),
        server: FakeMomentServer? = null,
        prefs: InMemoryPrefs = InMemoryPrefs(),
        atStart: Boolean = false,
    ): Harness {
        val h = Harness(handle, server, prefs)
        // No random id can hold this one: a test looks for it in what is stored.
        h.connections.connections = listOf(connection("lea-1", "Léa"))
        h.viewModel.start(startsAtMomentPage = !atStart)
        advanceUntilIdle()
        settle()
        return h
    }

    private fun TestScope.shot(h: Harness) {
        assertNotNull(h.viewModel.onCameraRequested())
        shoot(h.viewModel)
        settle()
    }

    /** The recorder opened, five seconds, and Stop. */
    private fun TestScope.voice(h: Harness) {
        record(h)
        h.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
        settle()
    }

    private fun TestScope.record(h: Harness) {
        h.voices.machines.capture.recordedMs = 5_000
        h.voiceForm.openRecorder()
        h.voiceForm.recorderMachine.send(VoiceMachineIntent.RECORD)
        advanceTimeBy(5_000)
    }

    private fun TestScope.ends(
        h: Harness,
        act: () -> Unit,
    ): List<CaptureFlowEffect> {
        val effects = recordEffects(h.viewModel.effects)
        act()
        advanceUntilIdle()
        settle()
        advanceUntilIdle()
        effects.stop()
        return effects.values.filterNot { it is CaptureFlowEffect.Haptic }
    }

    @Test
    fun aShotOrARecordingOnAnEmptyPageIsKeptAtOnce() =
        runTest {
            val ways = mapOf<String, (Harness) -> Unit>("a shot" to { shot(it) }, "a voice" to { voice(it) })
            for ((way, act) in ways) {
                for (atStart in listOf(true, false)) {
                    val h = page(atStart = atStart)
                    assertEquals("$way, at the start page: $atStart", listOf(keptAtOnce), ends(h) { act(h) })
                    val saved = h.writes.saved.single()
                    assertEquals(way == "a shot", !saved.snaps.isNullOrEmpty())
                    assertEquals(way == "a voice", saved.voice != null)
                    assertNull(saved.name)
                    assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
                    assertTrue(
                        h.voices.repo.deletedPaths
                            .isEmpty(),
                    )
                }
            }
        }

    @Test
    fun onAPageWithSomethingEnteredItIsAttached() =
        runTest {
            val touches =
                mapOf<String, (Harness) -> Unit>(
                    "a name" to { it.viewModel.machine().setName("Swim") },
                    "words" to { it.viewModel.machine().setDescription("Cold") },
                    "a date" to { it.viewModel.machine().setHappenedAt(OffsetDateTime.parse("2026-10-11T18:05:27+02:00")) },
                    "Léa" to { it.viewModel.choice.tapPerson("lea-1") },
                )
            for ((what, touch) in touches) {
                val h = page()
                touch(h)
                runCurrent()
                val picked = h.viewModel.choice.state.value.pick
                val ends =
                    ends(h) {
                        shot(h)
                        voice(h)
                        assertFalse(h.voiceForm.state.value.keepsAtOnce)
                        h.voiceForm.keep()
                    }
                assertEquals(what, emptyList<CaptureFlowEffect>(), ends)
                assertTrue("$what: nothing is kept for the person alone", h.writes.saved.isEmpty())
                assertNull(what, h.ui.atOnce)
                assertNotNull(what, h.ui.snap)
                assertNotNull(what, h.ui.voice)
                assertEquals("$what: the choice stays", picked, h.pick)
            }
        }

    /** The picker's photo always joins the page: it is the start of a moment to write. */
    @Test
    fun `a photo from the library is never kept at once`() =
        runTest {
            val h = page()
            assertEquals(emptyList<CaptureFlowEffect>(), ends(h) { pickPhoto(h.viewModel) })
            assertTrue(h.writes.saved.isEmpty())
        }

    @Test
    fun aFailedVoiceUploadSavesNothingAndOffersRetryAndDiscard() =
        runTest {
            for (retries in listOf(true, false)) {
                val h = page()
                h.voices.repo.uploadResults += listOf(IOException("offline"), IOException("offline"))
                voice(h)
                assertEquals(AtOnce.VOICE, h.ui.atOnce)
                assertNull("on its way", h.ui.atOnceFailureRes)
                assertEquals(emptyList<CaptureFlowEffect>(), ends(h) {})
                assertTrue(h.writes.saved.isEmpty())
                assertEquals(AttachedVoice.UploadState.FAILED, h.pendingVoice.state)
                assertEquals(R.string.voice_not_kept, h.ui.atOnceFailureRes)

                val id = h.pendingVoice.id
                if (retries) {
                    assertEquals(listOf(keptAtOnce), ends(h) { h.viewModel.onRetryAtOnce() })
                    assertEquals(
                        id,
                        h.writes.saved
                            .single()
                            .voice
                            ?.id,
                    )
                    assertEquals(
                        setOf(id),
                        h.voices.repo.uploads
                            .mapTo(mutableSetOf()) { it.voiceId },
                    )
                } else {
                    assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.Dismiss), ends(h) { h.viewModel.onDiscard() })
                    assertTrue(h.writes.saved.isEmpty())
                    assertTrue(h.voices.filesOnDisk.isEmpty())
                }
            }
        }

    @Test
    fun `a failed photo upload saves nothing, and Retry sends the same photo`() =
        runTest {
            val h = page()
            h.snapRepo.failUploads = IOException("offline")
            assertEquals(emptyList<CaptureFlowEffect>(), ends(h) { shot(h) })
            assertEquals(AtOnce.PHOTO, h.ui.atOnce)
            assertEquals(R.string.home_camera_upload_failed, h.ui.atOnceFailureRes)
            val id = (h.ui.snap as FormSnap.Pending).snap.id

            h.snapRepo.failUploads = null
            assertEquals(listOf(keptAtOnce), ends(h) { h.viewModel.onRetryAtOnce() })
            assertEquals(
                id,
                h.writes.saved
                    .single()
                    .snaps
                    ?.single()
                    ?.id,
            )
        }

    /** Refused, or lost: said with Retry, and one moment whichever it was (contract 3). */
    @Test
    fun `a save that failed is not sent again by itself, and Retry ends on one moment`() =
        runTest {
            for (fault in listOf(Fault.LostAnswer, Fault.NeverArrived, Fault.Refused("boom"))) {
                for (act in listOf<(Harness) -> Unit>({ shot(it) }, { voice(it) })) {
                    val server = FakeMomentServer().apply { faults += fault }
                    val h = page(server = server)
                    assertEquals("$fault", emptyList<CaptureFlowEffect>(), ends(h) { act(h) })
                    assertNotNull("$fault", h.ui.atOnceFailureRes)
                    val ends = ends(h) { h.viewModel.onRetryAtOnce() }
                    assertEquals("$fault", listOf(server.moments.single().id), ends.map { (it as CaptureFlowEffect.Kept).momentId })
                }
            }
        }

    /** The page is back with it, and says why: only the account that took it can send it (contract 5). */
    @Test
    fun `what another account took is not sent again, at once or from its page`() =
        runTest {
            for (act in listOf<(Harness) -> Unit>({ shot(it) }, { voice(it) })) {
                val h = page()
                h.snapRepo.failUploads = IOException("offline")
                h.voices.repo.uploadResults += List(2) { IOException("offline") }
                ends(h) { act(h) }
                val sent = h.voices.repo.uploads.size + h.snapRepo.uploaded.size
                h.snapRepo.failUploads = null
                h.supabase.session = testSession("user-2")
                assertEquals(emptyList<CaptureFlowEffect>(), ends(h) { h.viewModel.onRetryAtOnce() })
                assertNull(h.ui.atOnce)
                assertEquals(R.string.record_signed_out_error, h.ui.photoErrorRes)
                if (h.ui.snap != null) ends(h) { h.viewModel.onRetryPhoto() } else ends(h) { h.voiceForm.retryUpload() }
                assertEquals(sent, h.voices.repo.uploads.size + h.snapRepo.uploaded.size)
                assertTrue(h.writes.saved.isEmpty())
            }
        }

    @Test
    fun `an unreadable shot leaves the page empty and says so`() =
        runTest {
            val h = page()
            h.photos.processed = null
            assertEquals(emptyList<CaptureFlowEffect>(), ends(h) { shot(h) })
            assertNull(h.ui.atOnce)
            assertEquals(R.string.photo_unreadable, h.ui.photoErrorRes)
        }

    // ---- One moment, whatever is pressed together (iOS case 5) ----

    @Test
    fun twoQuickStopsOrAStopAndACloseMakeOneMoment() =
        runTest {
            val presses =
                mapOf<String, (Harness) -> Unit>(
                    "two stops" to {
                        it.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
                        it.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
                    },
                    "a stop and a cancel" to {
                        it.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
                        it.voiceForm.cancelRecorder()
                    },
                    "a stop and the app leaving" to {
                        it.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
                        it.voiceForm.onStopped()
                    },
                    "a stop and Retry" to {
                        it.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
                        runCurrent()
                        it.viewModel.onRetryAtOnce()
                        it.viewModel.save()
                    },
                )
            for ((what, press) in presses) {
                val server = FakeMomentServer()
                val h = page(server = server)
                record(h)
                assertEquals(what, 1, ends(h) { press(h) }.size)
                assertEquals(what, 1, server.moments.size)
                assertEquals(what, 1, server.saves.size)
            }
        }

    /** Closing asks, and while it asks nothing is kept behind the question. */
    @Test
    fun `back while it is sent asks, and Keep going or Discard answer`() =
        runTest {
            for (discards in listOf(true, false)) {
                val h = page()
                val upload = CompletableDeferred<Unit>()
                h.voices.repo.onUpload = { upload.await() }
                voice(h)
                h.viewModel.onSystemBack()
                assertTrue(h.ui.isCloseConfirmPresented)
                upload.complete(Unit)
                assertEquals(emptyList<CaptureFlowEffect>(), ends(h) {})
                assertTrue(h.writes.saved.isEmpty())
                val ends = ends(h) { if (discards) h.viewModel.onDiscard() else h.viewModel.onKeepGoing() }
                assertEquals(listOf(if (discards) CaptureFlowEffect.Dismiss else keptAtOnce), ends)
                assertEquals(if (discards) 0 else 1, h.writes.saved.size)
            }
        }

    // ---- Never a share (iOS case 6) ----

    @Test
    fun aShotKeptAtOnceNeverWaitsForAShareNorSendsOne() =
        runTest {
            for (act in listOf<(Harness) -> Unit>({ shot(it) }, { voice(it) })) {
                val h = page()
                // A share would hang for ever, and so would the list of who to share with.
                h.writes.audienceGate = CompletableDeferred()
                assertEquals(listOf(keptAtOnce), ends(h) { act(h) })
                assertEquals(0, h.writes.audienceCalls)
                assertEquals(Pick.ME, h.viewModel.choice.state.value.pick)
            }
        }

    // ---- Kills (iOS cases 1 and 3) ----

    /** Léa was picked, the camera is in front and the process dies. The pick is never restored, but the page was hers. */
    @Test
    fun aShotTakenForSomeoneJoinsThePageEvenAfterAKill() =
        runTest {
            val handle = SavedStateHandle()
            val before = page(handle)
            before.viewModel.choice.tapPerson("lea-1")
            assertNotNull(before.viewModel.onCameraRequested())
            val copy = bundleOf(handle)
            assertFalse("no id", copy.keys().any { copy.get<Any>(it).toString().contains("lea-1") })

            val again = Harness(copy)
            again.photos.onDisk += "/cache/camera/shot-1.jpg"
            val ends =
                ends(again) {
                    shoot(again.viewModel)
                    settle()
                }
            assertEquals(emptyList<CaptureFlowEffect>(), ends)
            assertTrue(again.writes.saved.isEmpty())
            assertNotNull(again.ui.snap)
            assertNull(again.ui.atOnce)
        }

    @Test
    fun `a shot answered to a new process over an empty page is kept at once`() =
        runTest {
            val handle = SavedStateHandle()
            assertNotNull(page(handle).viewModel.onCameraRequested())
            val again = Harness(bundleOf(handle))
            assertEquals(listOf(keptAtOnce), ends(again) { shoot(again.viewModel) })
        }

    /** Killed with the save out: the page comes back with its photo or voice, and Keep finds the moment by it. */
    @Test
    fun aKillDuringASaveAtOnceFindsTheMoment() =
        runTest {
            for (act in listOf<(Harness) -> Unit>({ shot(it) }, { voice(it) })) {
                for (landed in listOf(true, false)) {
                    val server = FakeMomentServer()
                    val handle = SavedStateHandle()
                    val h = page(handle, server)
                    server.faults += if (landed) Fault.LostAnswer else Fault.NeverArrived
                    act(h)
                    advanceTimeBy(500)
                    settle()
                    val copy = bundleOf(handle)

                    val again = page(copy, server)
                    assertTrue(again.ui.snap != null || again.ui.voice != null)
                    val ends = ends(again) { again.viewModel.save() }
                    assertEquals(1, server.moments.size)
                    assertEquals(listOf(server.moments.single().id), ends.map { (it as CaptureFlowEffect.Kept).momentId })
                }
            }
        }

    @Test
    fun `a refusal keeps the photo and says it`() =
        runTest {
            val h = page()
            h.writes.failNext = postgrestException("media_quota_exceeded")
            assertEquals(emptyList<CaptureFlowEffect>(), ends(h) { shot(h) })
            assertEquals(h.ui.flow.errorRes, h.ui.atOnceFailureRes)
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
        }
}
