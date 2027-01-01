package app.pbbls.android.core.data

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.VoiceSavePayload
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.postgrestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime

/** One moment, whatever the network does (F5). Ports `apps/web/lib/record/keep-photo.test.ts` and iOS `KeepOnceTests`. */
class KeepOnceTest {
    private val server = FakeMomentServer()
    private val remembered = mutableListOf<UnansweredSave?>()
    private val keep = keeper()

    private fun keeper(unanswered: UnansweredSave? = null) =
        KeepOnce(writes = server, reads = server, unanswered = unanswered, onUnanswered = { remembered += it })

    private val eight = OffsetDateTime.parse("2026-12-31T08:00:00Z")

    private fun payload(
        name: String? = "Swim",
        words: String? = null,
        snap: String? = null,
        voice: String? = null,
    ) = MomentSavePayload(
        name = name,
        description = words,
        happenedAt = eight,
        snaps = snap?.let { listOf(photo(it)) },
        voice = voice?.let { VoiceSavePayload(it, "u/$it/voice.m4a", 4_000) },
    )

    private fun photo(id: String) = PebbleSnapPayload(id, "u/$id", 0)

    private suspend fun failure(
        payload: MomentSavePayload,
        by: KeepOnce = keep,
    ): Throwable = requireNotNull(runCatching { by.save(payload) }.exceptionOrNull()) { "the save went through" }

    /** The first save lands and its answer is lost. */
    private suspend fun lose(payload: MomentSavePayload) {
        server.faults += Fault.LostAnswer
        assertTrue(failure(payload) is IOException)
    }

    // ---- A lost answer, then the button again ----

    @Test
    fun lostAnswerThenRetryIsOneMoment() =
        runTest {
            for (payload in listOf(payload(snap = "p-1"), payload(name = null, voice = "v-1"), payload(name = "Bare"))) {
                val before = server.moments.size
                lose(payload)
                assertEquals(server.moments.last().id, keep.save(payload))
                assertEquals(before + 1, server.moments.size)
            }
        }

    @Test
    fun wordsChangedAfterALostAnswer() =
        runTest {
            lose(payload(snap = "p-1", words = "Cold"))
            assertEquals("moment-1", keep.save(payload("Swim at dawn", snap = "p-1")))
            // "" clears the words; the photo and the date did not change here, so they are not sent.
            assertEquals(
                MomentSavePayload(id = "moment-1", name = "Swim at dawn", description = ""),
                server.saves.last(),
            )
            val kept = server.moments.single()
            assertEquals("Swim at dawn", kept.name)
            assertNull(kept.description)
            assertEquals(listOf("p-1"), kept.snaps.map { it.id })
        }

    @Test
    fun aNameErasedAfterALostAnswerIsCleared() =
        runTest {
            lose(payload(snap = "p-1"))
            keep.save(payload(name = null, snap = "p-1"))
            assertEquals("", server.saves.last().name)
            assertNull(server.moments.single().name)
        }

    @Test
    fun photoReplacedAfterALostAnswer() =
        runTest {
            lose(payload(snap = "p-1"))
            keep.save(payload(snap = "p-2"))
            assertEquals(listOf("snap p-1"), server.lookups)
            assertEquals("moment-1", server.saves.last().id)
            assertEquals(listOf(photo("p-2")), server.saves.last().snaps)
            assertEquals(
                listOf("p-2"),
                server.moments
                    .single()
                    .snaps
                    .map { it.id },
            )
        }

    @Test
    fun photoRemovedAfterALostAnswer() =
        runTest {
            lose(payload(snap = "p-1"))
            keep.save(payload())
            assertEquals(emptyList<PebbleSnapPayload>(), server.saves.last().snaps)
            assertTrue(
                server.moments
                    .single()
                    .snaps
                    .isEmpty(),
            )
        }

    @Test
    fun voiceReplacedOrRemovedAfterALostAnswer() =
        runTest {
            lose(payload(voice = "v-1"))
            keep.save(payload(voice = "v-2"))
            assertEquals(listOf("voice v-1"), server.lookups)
            assertEquals(
                "v-2",
                server.moments
                    .single()
                    .voice
                    ?.id,
            )

            lose(payload(voice = "v-3"))
            keep.save(payload())
            assertEquals(true, server.saves.last().removeVoice)
            assertNull(server.moments.last().voice)
        }

    // ---- With neither a photo nor a voice ----

    @Test
    fun nameOnlyIsFoundByNameDateAndWords() =
        runTest {
            lose(payload("  Swim  ", words = "Cold"))
            assertEquals("moment-1", keep.save(payload("  Swim  ", words = "Colder")))
            assertEquals(listOf("name Swim"), server.lookups)
            assertEquals("Colder", server.moments.single().description)
        }

    /** Same name and minute, other words: the lost save never landed, and the older coffee is left alone. */
    @Test
    fun twoCoffeesAtEightAreTwoMoments() =
        runTest {
            keep.save(payload("Coffee", words = "With Ana"))
            server.faults += Fault.NeverArrived
            failure(payload("Coffee", words = "Alone"))
            keep.save(payload("Coffee", words = "Alone"))
            assertEquals(listOf("With Ana", "Alone"), server.moments.map { it.description })
            assertNull(server.saves.last().id)
        }

    /** What another moment holds that the lost save did not send: it is not that save's. */
    @Test
    fun anOlderMomentIsNeverTaken() {
        val bare = row()
        assertEquals(bare.id, lostMoment(unanswered(), listOf(bare)))
        val others =
            mapOf(
                "a photo" to bare.copy(snaps = listOf(MomentSnap("p", "u/p", 0))),
                "a voice" to bare.copy(voice = VoiceNote("v", "u/v/voice.m4a", 4_000)),
                "a pebble" to bare.copy(pebble = UiFixtures.momentPebble()),
                "a person noted" to bare.copy(souls = listOf(SoulRef("s", "Ana"))),
                "shared with someone" to bare.withSharing(MomentSharing.of(MomentAudience.CONNECTIONS, photosShared = false)),
                "people unknown" to bare.copy(souls = null),
                "audience unknown" to bare.copy(audience = "neighbours"),
                "another name" to bare.copy(name = "Run"),
                "another second" to bare.copy(happenedAt = eight.plusSeconds(1)),
            )
        for ((what, other) in others) assertNull(what, lostMoment(unanswered(), listOf(other)))
    }

    @Test
    fun noWordsMatchesNoWords() {
        assertEquals("m", lostMoment(unanswered(words = null), listOf(row(words = ""))))
        assertEquals("m", lostMoment(unanswered(words = ""), listOf(row(words = null))))
        assertNull(lostMoment(unanswered(words = null), listOf(row(words = "Cold"))))
        assertNull(lostMoment(unanswered(words = "Cold"), listOf(row(words = null))))
    }

    @Test
    fun theNewestOfTwoIsTaken() {
        val older = row(id = "older")
        val newer = row(id = "newer").copy(createdAt = older.createdAt.plusSeconds(5))
        assertEquals("newer", lostMoment(unanswered(), listOf(older, newer)))
        assertEquals("newer", lostMoment(unanswered(), listOf(newer, older)))
    }

    /** The same instant written in another zone, and a fraction the server cut, are the same second. */
    @Test
    fun theSecondIsComparedNotTheText() {
        val row = row().copy(happenedAt = OffsetDateTime.parse("2026-12-31T09:00:00.4+01:00"))
        assertEquals("m", lostMoment(unanswered(), listOf(row)))
    }

    @Test
    fun typedWordsAreNotUsedToSearch() =
        runTest {
            lose(payload("Swim"))
            keep.save(payload("Swim at dawn", words = "Cold"))
            assertEquals(listOf("name Swim"), server.lookups)
            assertEquals("Swim at dawn", server.moments.single().name)
        }

    private fun row(
        id: String = "m",
        words: String? = null,
    ) = MomentDetail(
        id = id,
        name = "Swim",
        description = words,
        happenedAt = eight,
        createdAt = OffsetDateTime.parse("2026-12-31T09:00:00Z"),
        audience = "secret",
        souls = emptyList(),
    )

    private fun unanswered(words: String? = null) = UnansweredSave(null, null, "Swim", words, "2026-12-31T08:00:00Z")

    // ---- The look-up ----

    @Test
    fun nothingFoundSavesNormally() =
        runTest {
            server.faults += Fault.NeverArrived
            failure(payload(snap = "p-1"))
            assertEquals("moment-1", keep.save(payload("Swim at dawn", snap = "p-1")))
            assertEquals(payload("Swim at dawn", snap = "p-1"), server.saves.last())
        }

    @Test
    fun failedLookupSavesNothing() =
        runTest {
            lose(payload(snap = "p-1"))
            server.readsFail = true
            val error = failure(payload(snap = "p-1"))
            assertTrue("$error", error is SaveUnchecked)
            assertTrue(!error.isRefusal())
            assertEquals("nothing more was sent", 1, server.saves.size)
            // What was lost is still remembered.
            server.readsFail = false
            assertEquals("moment-1", keep.save(payload(snap = "p-2")))
            assertEquals(1, server.moments.size)
        }

    /** The server's own code on a failed look-up is no verdict on the moment. */
    @Test
    fun aRefusedLookupIsNotARefusal() =
        runTest {
            val reads =
                object : MomentReadServicing by server {
                    override suspend fun momentIdOfSnap(snapId: String): String? = throw postgrestException("permission denied", "42501")
                }
            val keep = KeepOnce(server, reads)
            server.faults += Fault.LostAnswer
            failure(payload(snap = "p-1"), keep)
            assertTrue(!failure(payload(snap = "p-1"), keep).isRefusal())
        }

    @Test
    fun aRefusalIsNotRemembered() =
        runTest {
            server.faults += Fault.Refused("media_quota_exceeded")
            assertTrue(failure(payload(snap = "p-1")).isRefusal())
            assertNull("announced, then refused", remembered.last())
            keep.save(payload(snap = "p-1"))
            assertTrue(server.lookups.isEmpty())
            assertNull(remembered.last())
        }

    // ---- The id is taken ----

    @Test
    fun duplicateKeyFindsBySnapThenVoice() =
        runTest {
            // A process that died with nothing remembered: the id alone leads there.
            server.add(row().copy(snaps = listOf(MomentSnap("p-1", "u/p-1", 0))))
            assertEquals("moment-1", keep.save(payload("Swim at dawn", snap = "p-1", voice = "v-1")))
            assertEquals(listOf("snap p-1"), server.lookups)
            assertNull("the photo that led there stays as it is", server.saves.last().snaps)

            server.lookups.clear()
            server.add(row().copy(voice = VoiceNote("v-2", "u/v-2/voice.m4a", 4_000)))
            assertEquals("moment-2", keep.save(payload(snap = "p-3", voice = "v-2")))
            assertEquals(listOf("snap p-3", "voice v-2"), server.lookups)
            assertEquals("the photo did not lead there, so it is sent", listOf(photo("p-3")), server.saves.last().snaps)
        }

    /** Nothing says what the save that made it sent, so what it holds is left alone, and only what is typed here goes. */
    @Test
    fun aDuplicateWithNoMemoryClearsAndReplacesNothing() =
        runTest {
            server.add(
                row(words = "Cold").copy(snaps = listOf(otherPhoto), voice = VoiceNote("v-1", "u/v-1/voice.m4a", 4_000)),
            )
            keep.save(payload(name = null, voice = "v-1"))
            assertEquals(MomentSavePayload(id = "moment-1", happenedAt = eight), server.saves.last())
            keep.save(payload(name = "Run", snap = "p-2", voice = "v-1"))
            val kept = server.moments.single()
            assertEquals(listOf(otherPhoto), kept.snaps)
            assertEquals("Run", kept.name)
            assertEquals("Cold", kept.description)
        }

    /** Its first save was looked for in vain, then landed: that attempt is still the one to compare with. */
    @Test
    fun aDuplicateOfARememberedSaveSendsOnlyWhatChangedHere() =
        runTest {
            server.faults += Fault.NeverArrived
            failure(payload(snap = "p-1"))
            val late =
                object : MomentReadServicing by server {
                    override suspend fun momentIdOfSnap(snapId: String): String? =
                        server.momentIdOfSnap(snapId).also {
                            if (server.moments.isEmpty()) {
                                server.add(row(words = "Written elsewhere").copy(snaps = listOf(MomentSnap("p-1", "u/p-1", 0))))
                            }
                        }
                }
            KeepOnce(server, late, remembered.last()).save(payload("Swim at dawn", snap = "p-1"))
            val kept = server.moments.single()
            assertEquals("Swim at dawn", kept.name)
            assertEquals("Written elsewhere", kept.description)
        }

    @Test
    fun duplicateKeyWithNoRowRethrows() =
        runTest {
            val taken = FakeMomentServer.duplicateKey()
            val writes =
                object : MomentWriteServicing by server {
                    override suspend fun saveMoment(payload: MomentSavePayload): String = throw taken
                }
            val keep = KeepOnce(writes, server)
            assertSame(taken, failure(payload(snap = "p-1", voice = "v-1"), keep))
            assertEquals(listOf("snap p-1", "voice v-1"), server.lookups)
            // With neither a photo nor a voice there is nothing to look by.
            server.lookups.clear()
            assertSame(taken, failure(payload(), keep))
            assertTrue(server.lookups.isEmpty())
        }

    /** The look-up after a duplicate fails: the photo could change before the next try, so this save is remembered. */
    @Test
    fun aDuplicateIsRememberedUntilItsMomentIsFound() =
        runTest {
            server.add(row().copy(snaps = listOf(MomentSnap("p-1", "u/p-1", 0))))
            server.readsFail = true
            assertTrue(failure(payload(snap = "p-1")) is SaveUnchecked)
            server.readsFail = false
            assertEquals("moment-1", keep.save(payload(snap = "p-2")))
            assertEquals(1, server.moments.size)
        }

    // ---- Saving onto the moment found ----

    @Test
    fun aSecondLostAnswerIsStillOneMoment() =
        runTest {
            lose(payload())
            lose(payload("Swim at dawn", snap = "p-1"))
            // Its name is another now, and it holds a photo: only its id still leads there.
            keep.save(payload("Swim at noon", snap = "p-1"))
            assertEquals("moment-1", server.saves.last().id)
            assertEquals("unsure whether the photo landed, so it is sent", listOf(photo("p-1")), server.saves.last().snaps)
            assertEquals("Swim at noon", server.moments.single().name)
        }

    @Test
    fun aRefusalOntoTheMomentFoundKeepsIt() =
        runTest {
            lose(payload())
            server.faults += Fault.Refused("invalid_payload")
            failure(payload("Swim at dawn"))
            keep.save(payload("Swim at noon"))
            assertEquals("Swim at noon", server.moments.single().name)
        }

    @Test
    fun aMomentDeletedMeanwhileIsMadeAgain() =
        runTest {
            lose(payload(snap = "p-1"))
            server.faults += Fault.LostAnswer
            failure(payload("Swim at dawn", snap = "p-1"))
            server.moments.clear()
            assertTrue(failure(payload(snap = "p-1")).isRefusal())
            assertEquals("moment-2", keep.save(payload(snap = "p-1")))
            assertNull(server.saves.last().id)
        }

    // ---- Two saves at once ----

    @Test
    fun twoSavesAtOnceMakeOneMoment() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            val first = async { keep.save(payload()) }
            val second = async { keep.save(payload()) }
            runCurrent()
            gate.complete(Unit)
            assertEquals("moment-1", first.await())
            assertEquals("moment-1", second.await())
            assertEquals(1, server.saves.size)
        }

    @Test
    fun aDifferentSaveMeanwhileIsNotSent() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            val first = async { keep.save(payload()) }
            runCurrent()
            val error = failure(payload("Swim at dawn"))
            assertTrue("$error", error is StillSaving)
            assertTrue(!error.isRefusal())
            gate.complete(Unit)
            first.await()
            assertEquals(listOf(payload()), server.saves)
            // Once answered, the next save is free.
            keep.save(payload("Run"))
            assertEquals(2, server.moments.size)
        }

    /** Whoever waits for a save that was cancelled was not cancelled itself, and nobody knows whether it landed. */
    @Test
    fun aCancelledSaveIsRememberedAndTellsWhoWaited() =
        runTest {
            server.gate = CompletableDeferred()
            val first = launch { keep.save(payload(snap = "p-1")) }
            runCurrent()
            val second = async { runCatching { keep.save(payload(snap = "p-1")) } }
            runCurrent()
            first.cancelAndJoin()
            assertTrue(second.await().exceptionOrNull() is SaveUnchecked)
            assertEquals("p-1", remembered.last()?.snapId)
        }

    // ---- What the form keeps for a process death ----

    @Test
    fun theFormIsToldWhatIsRememberedAndWhenItIsOver() =
        runTest {
            lose(payload("Swim", words = "Cold", snap = "p-1", voice = "v-1"))
            assertEquals(UnansweredSave("p-1", "v-1", "Swim", "Cold", "2026-12-31T08:00:00Z"), remembered.last())
            keep.save(payload(snap = "p-1"))
            assertNull(remembered.last())
        }

    @Test
    fun aRestoredSaveIsLookedForByANewKeeper() =
        runTest {
            lose(payload(snap = "p-1"))
            val again = keeper(unanswered = remembered.last())
            assertEquals("moment-1", again.save(payload("Swim at dawn", snap = "p-1")))
            assertEquals(1, server.moments.size)
        }

    /** A kill before the answer must leave the memory behind, a name alone included. */
    @Test
    fun everySaveIsRememberedBeforeItIsSent() =
        runTest {
            for (payload in listOf(payload(snap = "p-1"), payload(voice = "v-1"), payload("Bare"))) {
                val gate = CompletableDeferred<Unit>()
                server.gate = gate
                remembered.clear()
                val save = async { keep.save(payload) }
                runCurrent()
                assertEquals(payload.name, remembered.single()?.name)
                gate.complete(Unit)
                save.await()
                assertNull(remembered.last())
            }
        }

    /** A retry never forgets the first save before its own outcome is known. */
    @Test
    fun aRetryUnderWayKeepsTheMemory() =
        runTest {
            for (landed in listOf(true, false)) {
                server.faults += if (landed) Fault.LostAnswer else Fault.NeverArrived
                failure(payload("Bare $landed"))
                val gate = CompletableDeferred<Unit>()
                server.gate = gate
                val retry = async { keep.save(payload("Bare $landed")) }
                runCurrent()
                assertEquals("Bare $landed", remembered.last()?.name)
                gate.complete(Unit)
                retry.await()
                server.gate = null
                assertNull(remembered.last())
            }
        }

    /** The second save took the photo off or renamed the moment: once found, only its id leads there. */
    @Test
    fun aMomentFoundIsKnownByItsIdAfterAProcessDeath() =
        runTest {
            for (first in listOf(payload(snap = "p-1"), payload(voice = "v-1"), payload("Bare"))) {
                server.moments.clear()
                val keep = keeper()
                server.faults += listOf(Fault.LostAnswer, Fault.LostAnswer)
                failure(first, keep)
                failure(payload("Swim at noon"), keep)
                val again = keeper(unanswered = remembered.last())
                server.lookups.clear()
                again.save(payload("Swim at dawn"))
                assertEquals("Swim at dawn", server.moments.single().name)
                assertTrue(server.lookups.isEmpty())
            }
        }

    /** What it holds is unknown to the new process, so the form says all of it. */
    @Test
    fun aMomentKnownByItsIdAloneIsToldItsPhotoAndVoice() =
        runTest {
            lose(payload(snap = "p-1", voice = "v-1"))
            lose(payload(snap = "p-1", voice = "v-1"))
            keeper(unanswered = remembered.last()).save(payload())
            val kept = server.moments.single()
            assertTrue(kept.snaps.isEmpty())
            assertNull(kept.voice)
        }

    /** Two answers lost, so its id is remembered; then the process dies, and another device adds to the moment. */
    private suspend fun restoredAfter(
        first: MomentSavePayload,
        second: MomentSavePayload,
        elsewhere: (MomentDetail) -> MomentDetail,
        fault: Fault = Fault.LostAnswer,
    ): KeepOnce {
        val keep = keeper()
        server.faults += listOf(Fault.LostAnswer, fault)
        failure(first, keep)
        failure(second, keep)
        assertEquals("moment-1", remembered.last()?.momentId)
        server.moments[0] = elsewhere(server.moments[0])
        return keeper(unanswered = remembered.last())
    }

    private val otherPhoto = MomentSnap("p-9", "u/p-9", 0)
    private val otherVoice = VoiceNote("v-9", "u/v-9/voice.m4a", 4_000)

    @Test
    fun aPhotoAddedElsewhereOutlivesARestoredFormThatSentNone() =
        runTest {
            val keep = restoredAfter(payload(voice = "v-1"), payload(voice = "v-1"), { it.copy(snaps = listOf(otherPhoto)) })
            keep.save(payload())
            assertNull(server.saves.last().snaps)
            val kept = server.moments.single()
            assertEquals(listOf(otherPhoto), kept.snaps)
            assertNull("the voice this form sent and dropped", kept.voice)
        }

    @Test
    fun aVoiceAddedElsewhereOutlivesARestoredFormThatSentNone() =
        runTest {
            val keep = restoredAfter(payload(snap = "p-1"), payload(snap = "p-1"), { it.copy(voice = otherVoice) })
            keep.save(payload())
            assertNull(server.saves.last().removeVoice)
            val kept = server.moments.single()
            assertEquals(otherVoice, kept.voice)
            assertTrue("the photo this form sent and dropped", kept.snaps.isEmpty())
        }

    /** The first save was a name alone: what the second one sent is this form's to take back. */
    @Test
    fun whatOnlyTheSecondSaveSentIsStillCleared() =
        runTest {
            val keep = restoredAfter(payload("Bare"), payload("Bare", snap = "p-1", voice = "v-1"), { it })
            keep.save(payload("Bare"))
            val kept = server.moments.single()
            assertTrue(kept.snaps.isEmpty())
            assertNull(kept.voice)
        }

    /** A refused save wrote nothing, so there is nothing of it to clear. */
    @Test
    fun whatARefusedSaveSentIsNotCleared() =
        runTest {
            val keep =
                restoredAfter(
                    payload("Bare"),
                    payload("Bare", snap = "p-1", voice = "v-1"),
                    { it.copy(snaps = listOf(otherPhoto), voice = otherVoice) },
                    fault = Fault.Refused("media_quota_exceeded"),
                )
            keep.save(payload("Bare"))
            val kept = server.moments.single()
            assertEquals(listOf(otherPhoto), kept.snaps)
            assertEquals(otherVoice, kept.voice)
        }

    // ---- Only what was changed here is sent ----

    /** A kill while [payload] is on its way, which lands or not; then the restored form, and the same form without the kill. */
    private suspend fun TestScope.afterALostAttempt(
        payload: MomentSavePayload,
        elsewhere: (MomentDetail) -> MomentDetail,
        check: suspend (KeepOnce) -> Unit,
    ) {
        for (killed in listOf(true, false)) {
            server.moments.clear()
            val keep = keeper()
            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            server.faults += Fault.LostAnswer
            val save = async { runCatching { keep.save(payload) } }
            runCurrent()
            val copy = remembered.last()
            gate.complete(Unit)
            save.await()
            server.gate = null
            server.moments[0] = elsewhere(server.moments[0])
            check(if (killed) keeper(unanswered = copy) else keep)
        }
    }

    @Test
    fun aPhotoAddedElsewhereToAVoiceStays() =
        runTest {
            afterALostAttempt(payload(name = null, voice = "v-1"), { it.copy(snaps = listOf(otherPhoto)) }) { keep ->
                keep.save(payload(name = null, voice = "v-1"))
                assertEquals(listOf(otherPhoto), server.moments.single().snaps)
            }
        }

    @Test
    fun aPhotoChangedElsewhereIsNotPutBack() =
        runTest {
            afterALostAttempt(payload(snap = "p-1", voice = "v-1"), { it.copy(snaps = listOf(otherPhoto)) }) { keep ->
                keep.save(payload(snap = "p-1", voice = "v-1"))
                assertEquals(listOf(otherPhoto), server.moments.single().snaps)
            }
        }

    @Test
    fun aNameGivenElsewhereIsNotErased() =
        runTest {
            afterALostAttempt(payload(name = null, snap = "p-1"), { it.copy(name = "Theirs") }) { keep ->
                keep.save(payload(name = null, snap = "p-1"))
                assertEquals("Theirs", server.moments.single().name)
            }
        }

    @Test
    fun wordsWrittenElsewhereAreNotErased() =
        runTest {
            afterALostAttempt(payload(snap = "p-1"), { it.copy(description = "Theirs") }) { keep ->
                keep.save(payload(snap = "p-1"))
                assertEquals("Theirs", server.moments.single().description)
            }
        }

    @Test
    fun aDateChangedElsewhereIsNotPutBack() =
        runTest {
            afterALostAttempt(payload(snap = "p-1"), { it.copy(happenedAt = eight.minusDays(1)) }) { keep ->
                keep.save(payload(snap = "p-1"))
                assertEquals(eight.minusDays(1), server.moments.single().happenedAt)
            }
        }

    @Test
    fun aVoiceChangedElsewhereIsNotPutBack() =
        runTest {
            afterALostAttempt(payload(snap = "p-1", voice = "v-1"), { it.copy(voice = otherVoice) }) { keep ->
                keep.save(payload(snap = "p-1", voice = "v-1"))
                assertEquals(otherVoice, server.moments.single().voice)
            }
        }

    /** The one change made here goes, over whatever was done elsewhere; nothing else does. */
    @Test
    fun aChangeMadeHereWinsAlone() =
        runTest {
            val sent = payload(words = "Cold", snap = "p-1", voice = "v-1")
            val theirs =
                { row: MomentDetail ->
                    row.copy(name = "Theirs", description = "Theirs", happenedAt = eight.minusDays(1), voice = otherVoice)
                }
            val changes =
                mapOf(
                    sent.copy(name = "Mine") to MomentSavePayload(name = "Mine"),
                    sent.copy(name = null) to MomentSavePayload(name = ""),
                    sent.copy(description = null) to MomentSavePayload(description = ""),
                    sent.copy(happenedAt = eight.plusDays(1)) to MomentSavePayload(happenedAt = eight.plusDays(1)),
                    sent.copy(snaps = null) to MomentSavePayload(snaps = emptyList()),
                    sent.copy(snaps = listOf(photo("p-2"))) to MomentSavePayload(snaps = listOf(photo("p-2"))),
                    // The voice there by now is not the one this form sent and dropped.
                    sent.copy(voice = null) to MomentSavePayload(),
                    sent to MomentSavePayload(),
                )
            for ((form, expected) in changes) {
                afterALostAttempt(sent, theirs) { keep ->
                    keep.save(form)
                    assertEquals(
                        expected.copy(id = "moment-1").toString(),
                        server.saves
                            .last()
                            .copy(id = "moment-1")
                            .toString(),
                    )
                    assertEquals(1, server.moments.size)
                }
            }
        }

    /** What may be there is any of the attempts: the second one's edit never arrived, and must still go. */
    @Test
    fun anEditOnlyASecondLostAttemptCarriedIsStillSent() =
        runTest {
            for (killed in listOf(true, false)) {
                server.moments.clear()
                val keep = keeper()
                val edited = payload("Swim at dawn", words = "Cold", snap = "p-2", voice = "v-1").copy(happenedAt = eight.plusHours(1))
                server.faults += listOf(Fault.LostAnswer, Fault.NeverArrived)
                failure(payload(snap = "p-1"), keep)
                failure(edited, keep)
                (if (killed) keeper(unanswered = remembered.last()) else keep).save(edited)
                val kept = server.moments.single()
                assertEquals("Swim at dawn", kept.name)
                assertEquals("Cold", kept.description)
                assertEquals(eight.plusHours(1), kept.happenedAt)
                assertEquals(listOf("p-2"), kept.snaps.map { it.id })
                assertEquals("v-1", kept.voice?.id)
            }
        }

    /** An edit taken back after a second lost attempt: that attempt may be what is there. */
    @Test
    fun anEditTakenBackAfterASecondLostAttemptIsSentToo() =
        runTest {
            lose(payload("Swim", snap = "p-1"))
            lose(payload("Swim at dawn", snap = "p-1"))
            keeper(unanswered = remembered.last()).save(payload("Swim", snap = "p-1"))
            assertEquals("Swim", server.moments.single().name)
        }

    /** Its name went elsewhere and its photo goes here: the server refuses an empty moment, and the form has a name for it. */
    @Test
    fun aMomentThatWouldBeEmptyGetsTheNameShownHere() =
        runTest {
            afterALostAttempt(payload("Swim", snap = "p-1"), { it.copy(name = null) }) { keep ->
                keep.save(payload("Swim"))
                val kept = server.moments.single()
                assertEquals("Swim", kept.name)
                assertTrue(kept.snaps.isEmpty())
            }
        }

    @Test
    fun aMomentWithOnlyANameIsOneAfterAKillLandedOrNot() =
        runTest {
            for (fault in listOf(null, Fault.LostAnswer, Fault.NeverArrived)) {
                server.moments.clear()
                val keep = keeper()
                val gate = CompletableDeferred<Unit>()
                server.gate = gate
                server.faults += fault
                val save = async { runCatching { keep.save(payload("Bare")) } }
                runCurrent()
                val copy = remembered.last()
                gate.complete(Unit)
                save.await()
                keeper(unanswered = copy).save(payload("Bare at dawn"))
                assertEquals("$fault", "Bare at dawn", server.moments.single().name)
            }
        }

    /** Once found by its name its id is remembered, and what is added elsewhere no longer hides it. */
    @Test
    fun aMomentFoundByItsNameKeepsWhatIsAddedElsewhere() =
        runTest {
            val keep = restoredAfter(payload("Bare"), payload("Bare"), { it.copy(snaps = listOf(otherPhoto), description = "Theirs") })
            keep.save(payload("Bare"))
            val kept = server.moments.single()
            assertEquals(listOf(otherPhoto), kept.snaps)
            assertEquals("Theirs", kept.description)
        }

    /** "Swim" alone never arrives and is looked for in vain; then a photo and a voice go with it, and that save lands unanswered. */
    private suspend fun landedAfterAVainLookUp(second: MomentSavePayload): KeepOnce {
        val keep = keeper()
        server.faults += listOf(Fault.NeverArrived, Fault.LostAnswer)
        failure(payload("Swim"), keep)
        failure(second, keep)
        return keep
    }

    @Test
    fun aPhotoReplacedElsewhereStaysAfterAnEarlierAttemptThatNeverLanded() =
        runTest {
            val form = payload("Swim", snap = "p-1", voice = "v-1")
            val keep = landedAfterAVainLookUp(form)
            server.moments[0] = server.moments[0].copy(snaps = listOf(otherPhoto))
            keep.save(form)
            assertEquals(MomentSavePayload(id = "moment-1"), server.saves.last())
            assertEquals(listOf(otherPhoto), server.moments.single().snaps)
        }

    @Test
    fun aNameChangedElsewhereStaysAfterAnEarlierAttemptThatNeverLanded() =
        runTest {
            val form = payload("Swim at dawn", snap = "p-1", voice = "v-1")
            val keep = landedAfterAVainLookUp(form)
            server.moments[0] = server.moments[0].copy(name = "Theirs")
            keep.save(form)
            assertEquals("Theirs", server.moments.single().name)
        }

    // ---- Removed here ----

    @Test
    fun aPhotoRemovedHereGoesOnlyIfItIsStillTheOne() =
        runTest {
            val sent = payload(snap = "p-1", voice = "v-1")
            afterALostAttempt(sent, { it }) { keep ->
                keep.save(sent.copy(snaps = null))
                assertEquals(emptyList<PebbleSnapPayload>(), server.saves.last().snaps)
                assertTrue(
                    server.moments
                        .single()
                        .snaps
                        .isEmpty(),
                )
            }
            afterALostAttempt(sent, { it.copy(snaps = listOf(otherPhoto)) }) { keep ->
                keep.save(sent.copy(snaps = null))
                assertNull(server.saves.last().snaps)
                assertEquals(listOf(otherPhoto), server.moments.single().snaps)
            }
            // An account with room for more than one: the other one stays.
            afterALostAttempt(sent, { it.copy(snaps = it.snaps + otherPhoto) }) { keep ->
                keep.save(sent.copy(snaps = null))
                assertEquals(listOf(otherPhoto), server.moments.single().snaps)
            }
        }

    @Test
    fun aVoiceRemovedHereGoesOnlyIfItIsStillTheOne() =
        runTest {
            val sent = payload(snap = "p-1", voice = "v-1")
            afterALostAttempt(sent, { it }) { keep ->
                keep.save(sent.copy(voice = null))
                assertEquals(true, server.saves.last().removeVoice)
                assertNull(server.moments.single().voice)
            }
            afterALostAttempt(sent, { it.copy(voice = otherVoice) }) { keep ->
                keep.save(sent.copy(voice = null))
                assertNull(server.saves.last().removeVoice)
                assertEquals(otherVoice, server.moments.single().voice)
            }
        }

    /** The one there is the second attempt's, which this form sent too. */
    @Test
    fun whatASecondLostAttemptPutThereIsStillRemoved() =
        runTest {
            for (killed in listOf(true, false)) {
                server.moments.clear()
                val keep = keeper()
                server.faults += listOf(Fault.LostAnswer, Fault.LostAnswer)
                failure(payload(snap = "p-1", voice = "v-1"), keep)
                failure(payload(snap = "p-2", voice = "v-2"), keep)
                (if (killed) keeper(unanswered = remembered.last()) else keep).save(payload())
                val kept = server.moments.single()
                assertTrue(kept.snaps.isEmpty())
                assertNull(kept.voice)
            }
        }

    /** The first attempt landed; the second, with another photo and voice, never arrived. Then both are taken off. */
    @Test
    fun whatTheFirstOfTwoLostAttemptsPutThereIsRemovedAndNothingElse() =
        runTest {
            for (killed in listOf(true, false)) {
                for (isOurs in listOf(true, false)) {
                    server.moments.clear()
                    val keep = keeper()
                    server.faults += listOf(Fault.LostAnswer, Fault.NeverArrived)
                    failure(payload(snap = "p-1", voice = "v-1"), keep)
                    failure(payload(snap = "p-2", voice = "v-2"), keep)
                    if (!isOurs) server.moments[0] = server.moments[0].copy(snaps = listOf(otherPhoto), voice = otherVoice)
                    (if (killed) keeper(unanswered = remembered.last()) else keep).save(payload())
                    val kept = server.moments.single()
                    assertEquals(if (isOurs) emptyList() else listOf(otherPhoto), kept.snaps)
                    assertEquals(if (isOurs) null else otherVoice, kept.voice)
                }
            }
        }

    /** Looked for in vain, the first attempt lands after all; the app is killed during the second. */
    @Test
    fun whatALateAttemptPutThereIsStillRemoved() =
        runTest {
            server.faults += listOf(Fault.NeverArrived, Fault.NeverArrived)
            failure(payload(snap = "p-1", voice = "v-1"))
            failure(payload(snap = "p-2", voice = "v-1"))
            server.add(row().copy(snaps = listOf(MomentSnap("p-1", "u/p-1", 0)), voice = VoiceNote("v-1", "u/v-1/voice.m4a", 4_000)))
            keeper(unanswered = remembered.last()).save(payload(voice = "v-1"))
            assertTrue(
                server.moments
                    .single()
                    .snaps
                    .isEmpty(),
            )
        }

    /** Taken off between the two attempts, neither answered: the first lands after its look-up, the second never does. */
    @Test
    fun whatWasTakenOffBeforeALateLandingIsRemoved() =
        runTest {
            val late =
                row().copy(
                    snaps = listOf(MomentSnap("p-1", "u/p-1", 0)),
                    voice = VoiceNote("v-1", "u/v-1/voice.m4a", 4_000),
                )
            for (killed in listOf(true, false)) {
                for (form in listOf(payload(voice = "v-1"), payload(snap = "p-1"))) {
                    server.moments.clear()
                    val keep = keeper()
                    server.faults += listOf(Fault.NeverArrived, Fault.NeverArrived)
                    failure(payload(snap = "p-1", voice = "v-1"), keep)
                    failure(form, keep)
                    server.add(late)
                    val again = if (killed) keeper(unanswered = remembered.last()) else keep
                    server.readsFail = true
                    val sent = server.saves.size
                    assertTrue(failure(form, again) is SaveUnchecked)
                    assertEquals(sent, server.saves.size)
                    server.readsFail = false
                    again.save(form)
                    val kept = server.moments.single()
                    assertEquals(form.snaps.orEmpty().map { it.id }, kept.snaps.map { it.id })
                    assertEquals(form.voice?.id, kept.voice?.id)
                }
            }
        }

    /** The photo picked here was refused each time, so none of this phone's is there to take off. */
    @Test
    fun aPhotoOnlyRefusedAttemptsCarriedRemovesNothing() =
        runTest {
            var isLate = true
            val reads =
                object : MomentReadServicing by server {
                    // The first attempt lands just after it was looked for.
                    override suspend fun momentIdOfVoice(voiceId: String): String? =
                        if (isLate) null.also { isLate = false } else server.momentIdOfVoice(voiceId)
                }
            val keep = KeepOnce(server, reads)
            server.faults += listOf(Fault.NeverArrived, null, Fault.Refused("media_quota_exceeded"))
            failure(payload(voice = "v-1"), keep)
            server.add(row().copy(snaps = listOf(otherPhoto), voice = VoiceNote("v-1", "u/v-1/voice.m4a", 4_000)))
            assertTrue(failure(payload(snap = "p-1", voice = "v-1"), keep).isRefusal())
            keep.save(payload(voice = "v-1"))
            assertEquals(listOf(otherPhoto), server.moments.single().snaps)
        }

    /** Only a photo or voice once sent and no longer shown is worth a read of the moment. */
    @Test
    fun aPlainRetryDoesNotReadTheMoment() =
        runTest {
            var asked = 0
            val reads =
                object : MomentReadServicing by server {
                    override suspend fun loadMoment(momentId: String): MomentDetail {
                        asked += 1
                        return server.loadMoment(momentId)
                    }
                }
            for (form in listOf(payload("Bare"), payload(snap = "p-1"), payload(voice = "v-1"), payload(snap = "p-2", voice = "v-2"))) {
                server.moments.clear()
                val keep = KeepOnce(server, reads)
                server.faults += Fault.LostAnswer
                failure(form, keep)
                keep.save(form)
                assertEquals(1, server.moments.size)
            }
            assertEquals(0, asked)
        }

    @Test
    fun aRefusedAttemptSentNoPhotoAndNoVoice() =
        runTest {
            lose(payload(snap = "p-1", voice = "v-1"))
            server.faults += Fault.Refused("media_quota_exceeded")
            failure(payload(snap = "p-2", voice = "v-2"))
            assertEquals(setOf("p-1"), remembered.last()?.photos)
            assertEquals(setOf("v-1"), remembered.last()?.voices)
        }

    /** A new one picked here is a change made here, whatever another device put there. */
    @Test
    fun aNewPhotoOrVoicePickedHereWinsOverOneFromElsewhere() =
        runTest {
            val sent = payload(snap = "p-1", voice = "v-1")
            afterALostAttempt(sent, { it.copy(snaps = listOf(otherPhoto)) }) { keep ->
                keep.save(payload(snap = "p-2", voice = "v-1"))
                val kept = server.moments.single()
                assertEquals(listOf("p-2"), kept.snaps.map { it.id })
                assertEquals("v-1", kept.voice?.id)
            }
            afterALostAttempt(sent, { it.copy(voice = otherVoice) }) { keep ->
                keep.save(payload(snap = "p-1", voice = "v-2"))
                val kept = server.moments.single()
                assertEquals("p-1", kept.snaps.single().id)
                assertEquals("v-2", kept.voice?.id)
            }
            // The attempt had neither.
            afterALostAttempt(payload("Bare"), { it }) { keep ->
                keep.save(payload("Bare", snap = "p-2", voice = "v-2"))
                val kept = server.moments.single()
                assertEquals(listOf("p-2"), kept.snaps.map { it.id })
                assertEquals("v-2", kept.voice?.id)
            }
        }

    /** The moment is read when a removal is due, and only then; what cannot be read is not saved. */
    @Test
    fun aRemovalThatCannotBeCheckedSavesNothing() =
        runTest {
            var broken = true
            var asked = 0
            val reads =
                object : MomentReadServicing by server {
                    override suspend fun loadMoment(momentId: String): MomentDetail {
                        asked += 1
                        if (broken) throw IOException("offline")
                        return server.loadMoment(momentId)
                    }
                }
            lose(payload(snap = "p-1"))
            val keep = KeepOnce(server, reads, remembered.last()) { remembered += it }
            assertTrue(failure(payload(), keep) is SaveUnchecked)
            assertEquals(1, server.saves.size)
            assertEquals("found, and remembered as such", "moment-1", remembered.last()?.momentId)
            broken = false
            keep.save(payload())
            assertTrue(
                server.moments
                    .single()
                    .snaps
                    .isEmpty(),
            )
            assertEquals(2, asked)

            lose(payload(snap = "p-2"))
            KeepOnce(server, reads, remembered.last()).save(payload("Swim at dawn", snap = "p-3"))
            assertEquals("a replacement asks nothing", 2, asked)
        }

    /** Deleted elsewhere: a read that finds no row must not block the form for good. */
    @Test
    fun aRemovalOnAMomentDeletedMeanwhileFreesTheForm() =
        runTest {
            lose(payload(snap = "p-1"))
            lose(payload(snap = "p-1"))
            server.moments.clear()
            assertTrue(failure(payload()).isRefusal())
            assertEquals("moment-2", keep.save(payload()))
        }

    // ---- The slot in saved state ----

    @Test
    fun aSlotReadsBackAsItWasWritten() {
        val save =
            UnansweredSave("p-1", null, "Swim", null, "2026-12-31T08:00:00Z")
                .copy(momentId = "m", changed = setOf(UnansweredSave.Part.NAME, UnansweredSave.Part.PHOTO), photos = setOf("p-0", "p-1"))
        assertTrue(save.isKnown)
        assertEquals(save, Json.decodeFromString<UnansweredSave>(Json.encodeToString(save)))
    }

    @Test
    fun anOlderSlotReadsAsNoMemoryOfWhatCameAfter() {
        val first = """"snapId":"p-1","voiceId":null,"name":"Swim","description":null,"happenedAt":"2026-12-31T08:00:00Z""""
        assertEquals(
            UnansweredSave("p-1", null, "Swim", null, "2026-12-31T08:00:00Z", momentId = null, changed = emptySet(), isKnown = true),
            Json.decodeFromString<UnansweredSave>("{$first}"),
        )
        assertEquals(
            UnansweredSave("p-1", null, "Swim", null, "2026-12-31T08:00:00Z", momentId = "m", changed = emptySet(), isKnown = false),
            Json.decodeFromString<UnansweredSave>("""{$first,"momentId":"m"}"""),
        )
        assertEquals("the ids it does have", setOf("p-1"), Json.decodeFromString<UnansweredSave>("{$first}").photos)
        assertEquals(emptySet<String>(), Json.decodeFromString<UnansweredSave>("{$first}").voices)
    }

    /** The match by name proves what is there: an attempt before that one, which never landed, says nothing more about it. */
    @Test
    fun aMatchByNameForgetsTheAttemptsThatNeverLanded() =
        runTest {
            val keep = keeper()
            server.faults += listOf(Fault.NeverArrived, Fault.LostAnswer, Fault.LostAnswer)
            failure(payload("Swim", snap = "p-1"), keep)
            failure(payload("Bare"), keep)
            failure(payload("Bare"), keep)
            server.moments[0] = server.moments[0].copy(name = "Theirs", snaps = listOf(otherPhoto))
            keeper(unanswered = remembered.last()).save(payload("Bare"))
            assertEquals("Theirs", server.moments.single().name)
            assertEquals(listOf(otherPhoto), server.moments.single().snaps)
        }

    /** The attempt remembered had neither this photo nor this voice, so it did not make the moment that holds them. */
    @Test
    fun aDuplicateHeldByAnotherAttemptClearsNothing() =
        runTest {
            server.faults += Fault.NeverArrived
            failure(payload("Swim", words = "Cold"))
            server.add(row(words = "Theirs").copy(snaps = listOf(MomentSnap("p-1", "u/p-1", 0))))
            keep.save(payload("Swim", snap = "p-1"))
            assertEquals("Theirs", server.moments.single().description)
        }

    /** A slot written before the changes were kept in it: nothing says what later attempts sent, so nothing of theirs is cleared. */
    @Test
    fun anOlderSlotStillDecodesAndClearsNothing() =
        runTest {
            server.add(row().copy(snaps = listOf(otherPhoto), voice = otherVoice))
            val slot =
                """{"snapId":null,"voiceId":null,"name":"Swim","description":null,""" +
                    """"happenedAt":"2026-12-31T08:00:00Z","momentId":"moment-1"}"""
            keeper(unanswered = Json.decodeFromString<UnansweredSave>(slot)).save(payload("Swim at dawn", snap = "p-1"))
            val kept = server.moments.single()
            assertEquals("Swim at dawn", kept.name)
            assertEquals(otherVoice, kept.voice)
        }

    /** A payload that carries an id is the same moment however often it is sent. */
    @Test
    fun anUpdateGoesStraightThrough() =
        runTest {
            server.add(row())
            server.faults += Fault.LostAnswer
            val update = payload("Swim at dawn").copy(id = "moment-1")
            failure(update)
            assertEquals("moment-1", keep.save(update))
            assertTrue(server.lookups.isEmpty())
            assertEquals(listOf(update, update), server.saves)
        }

    // ---- Discarding files ----

    @Test
    fun discardRemovesUnusedFiles() =
        runTest {
            var deleted = 0
            assertEquals(Discarded.REMOVED, discardUnused(owner = { null }, deleteFiles = { deleted += 1 }))
            assertEquals(1, deleted)
        }

    @Test
    fun discardKeepsAUsedFile() =
        runTest {
            lose(payload(snap = "p-1"))
            var deleted = 0
            assertEquals(Discarded.IN_USE, discardUnused(owner = { server.momentIdOfSnap("p-1") }, deleteFiles = { deleted += 1 }))
            assertEquals(0, deleted)
        }

    @Test
    fun discardKeepsFilesWhenTheReadFails() =
        runTest {
            var deleted = 0
            server.readsFail = true
            assertEquals(Discarded.UNKNOWN, discardUnused(owner = { server.momentIdOfSnap("p-1") }, deleteFiles = { deleted += 1 }))
            assertEquals(0, deleted)
            assertEquals(Discarded.UNKNOWN, discardUnused(owner = { null }, deleteFiles = { throw IOException("offline") }))
        }

    @Test
    fun onlyACodedAnswerIsARefusal() {
        assertTrue(postgrestException("moment_empty").isRefusal())
        assertTrue(FakeMomentServer.duplicateKey().isRefusal())
        val bare: PostgrestRestException =
            postgrestException("bad gateway", sqlState = null, status = HttpStatusCode.BadGateway)
        assertTrue(!bare.isRefusal())
        assertTrue(!IOException("timed out").isRefusal())
    }
}
