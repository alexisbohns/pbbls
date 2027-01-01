package app.pbbls.android.features.path.kept

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.model.CompleteSnapshot
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.PathChange
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AddedPerson
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.PendingShare
import app.pbbls.android.features.path.sharing.PendingShares
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.sharing.ShowToOneMoreFactory
import app.pbbls.android.features.path.voice.VoiceQuestion
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures.momentDetail
import app.pbbls.android.testing.UiFixtures.momentPebble
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.noSnapRatios
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.io.IOException
import java.time.OffsetDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class KeptViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lea = connection("c-1", "Léa")
    private val tom = connection("c-2", "Tom")
    private val withLea = people("c-1")
    private val refused = Fault.Refused("audience_not_allowed")
    private val personGone = Fault.Refused("connection_not_found")

    private fun people(vararg ids: String) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet())

    private fun failed(
        vararg ids: String,
        isUnchecked: Boolean = false,
    ) = PendingShare(
        SharingChoiceState(
            connections = listOf(lea, tom),
            pick = Pick(MomentAudience.PEOPLE, ids.toList()),
            isUnchecked = isUnchecked,
        ),
    )

    private inner class Page(
        val handle: SavedStateHandle = SavedStateHandle(),
        val server: FakeMomentServer = FakeMomentServer(),
        moment: MomentDetail = photoMoment(),
        val pendings: PendingShares = PendingShares(),
        val connections: FakeConnectionsService = FakeConnectionsService(listOf(lea, tom)),
        val audiences: AudienceKnowledge = AudienceKnowledge(),
    ) {
        val id = server.moments.firstOrNull()?.id ?: server.add(moment)
        val voices = FakeVoiceForms(mainDispatcherRule.dispatcher)
        val achievements = FakeAchievementsService()
        val supabase = FakeSupabaseService(session = testSession("user-1"))
        val peopleWrites = PeopleWrites()
        val pathChanges = PathChanges()
        val snapshots = FakeCompleteSnapshotStore()
        val profiles = FakeProfileService().apply { usualPhotoAnswer = false }
        val vm =
            KeptViewModel(
                savedState = handle,
                moments = server,
                writes = server,
                supabase = supabase,
                audiences = audiences,
                pendingShares = pendings,
                peopleWrites = peopleWrites,
                pathChanges = pathChanges,
                snapshots = snapshots,
                achievements = achievements,
                haptics = HapticsPreference(inMemorySettings()),
                snapAspect = noSnapRatios(CoroutineScope(mainDispatcherRule.dispatcher)),
                sharing = SharingChoiceFactory(connections, profiles, server, audiences),
                showing = ShowToOneMoreFactory(connections, server, server, audiences, pendings, pathChanges),
                voices = voices.controllers,
                machines = voices.machines,
            )
        val ui get() = vm.uiState.value as KeptUiState.Content
        val asks get() = vm.wayOut.value == KeptWayOut.ASKS
        val sent get() = server.saves.toList()
        val stored get() = server.moments.first { it.id == id }
    }

    private fun photoMoment(name: String? = "Le canal") =
        momentDetail(name = name, snaps = listOf(MomentSnap("snap-1", "user-1/snap-1")), pebble = null, souls = emptyList())
            .withSharing(MomentSharing.ONLY_ME)

    private fun TestScope.open(
        page: Page = Page(),
        keptAtOnce: Boolean = true,
    ): Page {
        page.vm.start(page.id, keptAtOnce)
        advanceUntilIdle()
        return page
    }

    private fun Page.ends(
        scope: TestScope,
        act: () -> Unit,
    ): List<KeptEffect> {
        val effects = scope.recordEffects(vm.effects)
        act()
        scope.advanceUntilIdle()
        effects.stop()
        return effects.values
    }

    /** The bar's button, or Try again, as the page draws it now. */
    private fun KeptViewModel.onShow() {
        val shown = uiState.value as KeptUiState.Content
        val notice = shown.notice
        if (notice is ShareNotice.NotAdded && !shown.showsBar) onShowAgain(notice.person) else onShow(shown.choice)
    }

    private fun Page.name(value: String) = MomentSavePayload(id = id, name = value)

    // ---- The fields (contract 14) ----

    @Test
    fun aFieldSavesOnBlurOnKeyboardOkBeforeEveryDoorDoneAndShowAndWhenTheAppStops() =
        runTest {
            val ways =
                mapOf<String, (KeptViewModel) -> Unit>(
                    "blur and OK" to { it.onFieldLeft() },
                    "people" to { it.onDoor(KeptDoor.PEOPLE) },
                    "pebble" to { it.onDoor(KeptDoor.PEBBLE) },
                    "voice" to { it.onDoor(KeptDoor.VOICE) },
                    "sharing" to { it.onSharingRow() },
                    "done" to { it.onDone() },
                    "show" to {
                        it.onPerson("c-1")
                        it.onShow()
                    },
                    "the app stops" to { it.onAppStopped() },
                )
            for ((way, act) in ways) {
                val page = open()
                page.vm.onNameChange("La Seine")
                page.vm.onWordsChange("Froid")
                assertTrue(way, page.sent.isEmpty())
                act(page.vm)
                advanceUntilIdle()
                assertEquals(way, listOf(MomentSavePayload(id = page.id, name = "La Seine", description = "Froid")), page.sent)
            }
        }

    @Test
    fun `the stop of the app sends before it returns`() =
        runTest {
            val page = open()
            page.vm.onNameChange("La Seine")
            page.vm.onAppStopped()
            assertEquals("no turn of the loop is left to us", 1, page.sent.size)
        }

    @Test
    fun `a screen gone during a save still sends the last text`() =
        runTest {
            val page = open()
            page.server.gate = CompletableDeferred()
            page.vm.onNameChange("La Seine")
            page.vm.onFieldLeft()
            page.vm.onNameChange("La Seine, le soir")
            page.vm.onAppStopped()
            ViewModelStore().apply { put("kept", page.vm) }.clear()
            page.server.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals("La Seine, le soir", page.stored.name)
        }

    @Test
    fun aNewDateAloneIsSavedOnceWhenThePickerCloses() =
        runTest {
            val page = open()
            val date = OffsetDateTime.parse("2026-10-11T18:05:27+02:00")
            page.vm.onWhenChange(date)
            advanceUntilIdle()
            assertEquals("no blur is needed", 1, page.sent.size)
            page.vm.onFieldLeft()
            page.vm.onDone()
            advanceUntilIdle()
            assertEquals(listOf(MomentSavePayload(id = page.id, happenedAt = date)), page.sent)
        }

    @Test
    fun aFailedFieldSaveKeepsTheTextWithRetryAndBlocksTheDoor() =
        runTest {
            for (fault in listOf(Fault.NeverArrived, Fault.LostAnswer, Fault.Refused("nope"))) {
                val page = open()
                page.vm.onNameChange("La Seine")
                page.server.faults += listOf(fault, fault, fault)
                for (way in listOf<(KeptViewModel) -> Unit>({ it.onDoor(KeptDoor.PEBBLE) }, { it.onDone() }, { it.onSharingRow() })) {
                    assertTrue("$fault keeps the page", page.ends(this) { way(page.vm) }.isEmpty())
                    assertEquals("La Seine", page.ui.fields.name)
                    assertNotNull("$fault is said", page.ui.fieldsErrorRes)
                    assertFalse(page.ui.isLeaving)
                }
                page.vm.onRetryFields()
                advanceUntilIdle()
                assertNull(page.ui.fieldsErrorRes)
                assertEquals("La Seine", page.stored.name)
                assertEquals(listOf<KeptEffect>(KeptEffect.MakePebble), page.ends(this) { page.vm.onDoor(KeptDoor.PEBBLE) })
            }
        }

    /** Offline for good: the first Done tries, the next one asks, and the page can be left without the text. */
    @Test
    fun offlineTheSecondDoneAsksAndThePageCanBeLeftWithoutSaving() =
        runTest {
            val page = open()
            page.server.faults += List(9) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            assertTrue("a try first", page.ends(this) { page.vm.onDone() }.isEmpty())
            assertNotNull(page.ui.fieldsErrorRes)
            assertFalse(page.asks)
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertTrue(page.asks)
            val sent = page.sent.size
            val ends =
                page.ends(this) {
                    page.vm.onLeaveWithoutSaving()
                    page.vm.onLeaveWithoutSaving()
                    // The field loses the focus and the app may stop as the page goes.
                    page.vm.onFieldLeft()
                    page.vm.onAppStopped()
                }
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), ends)
            assertEquals("the text was given up", sent, page.sent.size)
            assertEquals("Le canal", page.stored.name)
            assertTrue(page.handle.keys().none { page.handle.get<Any>(it) == "La Seine" })
            assertEquals(1, page.achievements.fireCheckCount)
            assertTrue(page.server.audiences.isEmpty())
        }

    @Test
    fun keepEditingKeepsTheText() =
        runTest {
            val page = open()
            page.server.faults += List(9) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            page.vm.onDone()
            advanceUntilIdle()
            page.vm.onDone()
            advanceUntilIdle()
            assertTrue(page.asks)
            assertTrue(page.ends(this) { page.vm.onKeepEditing() }.isEmpty())
            assertFalse(page.asks)
            assertEquals("La Seine", page.ui.fields.name)
            assertNotNull("Retry is still there", page.ui.fieldsErrorRes)
            // A door and Show wait as before: only a way out asks.
            page.vm.onPerson("c-1")
            for (way in listOf<(KeptViewModel) -> Unit>({ it.onDoor(KeptDoor.PEBBLE) }, { it.onSharingRow() }, { it.onShow() })) {
                assertTrue(page.ends(this) { way(page.vm) }.isEmpty())
                assertFalse(page.asks)
            }
            assertTrue(page.server.audiences.isEmpty())
        }

    @Test
    fun backOnlineRetryThenDoneLeavesWithoutAsking() =
        runTest {
            val page = open()
            page.server.faults += List(2) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            repeat(2) {
                page.vm.onDone()
                advanceUntilIdle()
            }
            page.vm.onKeepEditing()
            page.vm.onRetryFields()
            advanceUntilIdle()
            assertNull(page.ui.fieldsErrorRes)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
            assertEquals("La Seine", page.stored.name)
        }

    @Test
    fun `the second way out tries again, and leaves without a question once online`() =
        runTest {
            val page = open()
            page.server.faults += List(2) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            page.vm.onFieldLeft()
            advanceUntilIdle()
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
            assertFalse(page.asks)
            assertEquals("La Seine", page.stored.name)
        }

    @Test
    fun `typing between two ways out starts over`() =
        runTest {
            val page = open()
            page.server.faults += List(9) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            page.vm.onDone()
            advanceUntilIdle()
            page.vm.onNameChange("La Seine, le soir")
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertEquals("it stays once more", KeptWayOut.HELD, page.vm.wayOut.value)
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertTrue(page.asks)
        }

    /** The save lands while the question is up: there is nothing left to lose. */
    @Test
    fun `the question goes once the text is saved, and a later failure gets its own try first`() =
        runTest {
            val page = open()
            page.server.faults += List(2) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            repeat(2) {
                page.vm.onDone()
                advanceUntilIdle()
            }
            assertTrue(page.asks)
            page.vm.onAppStopped()
            advanceUntilIdle()
            assertFalse(page.asks)
            assertEquals("La Seine", page.stored.name)

            page.server.faults += Fault.NeverArrived
            page.vm.onNameChange("La Seine, le soir")
            page.vm.onDone()
            advanceUntilIdle()
            assertFalse(page.asks)
        }

    @Test
    fun `a lost save is sent again even when the text is set back, and never said to be saved`() =
        runTest {
            val page = open()
            page.server.faults += Fault.LostAnswer
            page.vm.onNameChange("La Seine")
            page.vm.onFieldLeft()
            advanceUntilIdle()
            assertEquals("the moment is kept: only its text is in question", R.string.moment_save_error_generic, page.ui.fieldsErrorRes)
            page.vm.onNameChange("Le canal")
            page.vm.onFieldLeft()
            advanceUntilIdle()
            assertEquals("Le canal", page.stored.name)
            assertNull(page.ui.fieldsErrorRes)
        }

    @Test
    fun `a text typed during a save goes after it, before the door opens`() =
        runTest {
            val page = open()
            val gate = CompletableDeferred<Unit>()
            page.server.gate = gate
            page.vm.onNameChange("La")
            page.vm.onFieldLeft()
            runCurrent()
            page.vm.onNameChange("La Se")
            page.vm.onNameChange("La Seine")
            val effects = recordEffects(page.vm.effects)
            page.vm.onDoor(KeptDoor.PEBBLE)
            page.vm.onDoor(KeptDoor.PEBBLE)
            runCurrent()
            assertTrue("the door waits", effects.values.isEmpty())
            assertTrue(page.ui.isLeaving)
            gate.complete(Unit)
            advanceUntilIdle()
            effects.stop()
            assertEquals(listOf(page.name("La"), page.name("La Seine")), page.sent)
            assertEquals("two presses are one", listOf<KeptEffect>(KeptEffect.MakePebble), effects.values)
        }

    @Test
    fun `a moment with nothing but its name keeps it`() =
        runTest {
            val page = open(Page(moment = photoMoment().copy(snaps = emptyList())))
            page.vm.onNameChange("")
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertEquals(R.string.moment_error_empty, page.ui.fieldsErrorRes)
            assertTrue(page.sent.isEmpty())
        }

    @Test
    fun `what another device changed is taken, and never sent back over it`() =
        runTest {
            val page = open()
            page.vm.onResumed()
            page.vm.onNameChange("La Seine")
            page.server.change(page.id) { it.copy(name = "Le quai", description = "Réécrit ailleurs") }
            page.vm.onResumed()
            advanceUntilIdle()
            assertEquals("typed here", "La Seine", page.ui.fields.name)
            assertEquals("left alone here", "Réécrit ailleurs", page.ui.fields.description)
            assertEquals("the field is drawn again", 1, page.ui.fieldsVersion)
            page.vm.onDone()
            advanceUntilIdle()
            assertEquals(listOf(page.name("La Seine")), page.sent)
            assertEquals("Réécrit ailleurs", page.stored.description)
        }

    @Test
    fun `a read that crossed a save does not bring the older text back`() =
        runTest {
            val page = open()
            page.vm.onResumed()
            val gate = CompletableDeferred<Unit>()
            page.server.readGate = gate
            page.vm.onResumed()
            runCurrent()
            page.vm.onNameChange("La Seine")
            page.vm.onFieldLeft()
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals("La Seine", page.ui.fields.name)
            assertEquals("La Seine", page.ui.detail.name)
            page.vm.onDone()
            advanceUntilIdle()
            assertEquals(1, page.sent.size)
        }

    @Test
    fun `a name longer than the limit stays whole until it is edited here`() =
        runTest {
            val long = "a".repeat(60)
            val page = open(Page(moment = photoMoment(long)))
            page.vm.onWordsChange("Froid")
            page.vm.onDone()
            advanceUntilIdle()
            assertEquals(long, page.stored.name)
        }

    @Test
    fun `what was typed comes back after a process death, and only that`() =
        runTest {
            val page = open()
            page.server.faults += Fault.NeverArrived
            page.vm.onNameChange("La Seine")
            page.vm.onAppStopped()
            advanceUntilIdle()
            page.server.change(page.id) { it.copy(description = "Réécrit ailleurs") }
            val copy = SavedStateHandle(page.handle.keys().associateWith { page.handle.get<Any>(it) })
            val again = open(Page(handle = copy, server = page.server))
            assertEquals("La Seine", again.ui.fields.name)
            assertEquals("Réécrit ailleurs", again.ui.fields.description)
            again.vm.onDone()
            advanceUntilIdle()
            assertEquals("La Seine", page.stored.name)
            assertEquals("Réécrit ailleurs", page.stored.description)
        }

    /** What the system copied of the page as the app stopped, given back to a new process. */
    private fun SavedStateHandle.copied() = SavedStateHandle(keys().associateWith { get<Any>(it) })

    @Test
    fun `after a kill, a text whose save landed never goes back over a newer one`() =
        runTest {
            val typed = OffsetDateTime.parse("2026-10-11T18:05:00+02:00")
            val later = typed.plusHours(2)
            val page = open()
            page.server.gate = CompletableDeferred()
            page.vm.onNameChange("La Seine")
            page.vm.onWordsChange("Froid")
            page.vm.onWhenChange(typed)
            page.vm.onAppStopped()
            runCurrent()
            // The copy is taken while the save is on its way; it lands, and the process goes later.
            val copy = page.handle.copied()
            page.server.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals("La Seine", page.stored.name)
            page.server.change(page.id) { it.copy(name = "La Seine, le soir", description = "Froid et beau", happenedAt = later) }
            val before = page.sent.size

            val again = open(Page(handle = copy, server = page.server))
            assertEquals(KeptFields("La Seine, le soir", "Froid et beau", later), again.ui.fields)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), again.ends(this) { again.vm.onDone() })
            assertEquals("nothing is sent", before, page.sent.size)
        }

    /** Typed over a text of this page's own whose save landed unheard: no other device wrote, so what was typed stays. */
    @Test
    fun `after a kill, a text typed during a save that landed comes back over it`() =
        runTest {
            val page = open()
            page.server.gate = CompletableDeferred()
            page.vm.onNameChange("La Seine")
            page.vm.onAppStopped()
            page.vm.onNameChange("La Seine, le soir")
            runCurrent()
            val copy = page.handle.copied()
            // It lands, and the process goes before what follows it leaves.
            page.server.faults += listOf(Fault.LostAnswer, Fault.NeverArrived)
            page.server.gate?.complete(Unit)
            advanceUntilIdle()
            assertEquals("La Seine", page.stored.name)

            val again = open(Page(handle = copy, server = page.server))
            assertEquals("La Seine, le soir", again.ui.fields.name)
            again.vm.onDone()
            advanceUntilIdle()
            assertEquals("La Seine, le soir", page.stored.name)
        }

    /** Each field for itself: the words were changed elsewhere, the name was not. */
    @Test
    fun `after a kill, only the field another device changed takes its value`() =
        runTest {
            val page = open()
            page.server.faults += Fault.NeverArrived
            page.vm.onNameChange("La Seine")
            page.vm.onWordsChange("Froid")
            page.vm.onAppStopped()
            advanceUntilIdle()
            page.server.change(page.id) { it.copy(description = "Réécrit ailleurs") }
            val again = open(Page(handle = page.handle.copied(), server = page.server))
            assertEquals("La Seine", again.ui.fields.name)
            assertEquals("Réécrit ailleurs", again.ui.fields.description)
            again.vm.onDone()
            advanceUntilIdle()
            assertEquals(MomentSavePayload(id = page.id, name = "La Seine"), page.sent.last())
        }

    /** The web's `sentence-door.ts`: the page a pebble was begun from says so, before any read. */
    @Test
    fun aStartedSentenceSaysSoOnTheKeptPageToo() =
        runTest {
            val page = open()
            assertFalse(page.ui.hasStartedPebble)
            page.snapshots.save(page.id, "user-1", CompleteSnapshot(intensity = 2))
            page.vm.onResumed()
            page.vm.onResumed()
            assertTrue("at once, without waiting for the network", page.ui.hasStartedPebble)
            page.snapshots.clear(page.id)
            page.vm.onResumed()
            assertFalse(page.ui.hasStartedPebble)
        }

    /** A save whose answer was lost, then ✕: the door hides, and the flow that would have dropped them never opens again. */
    @Test
    fun `the answers kept here go once the moment is read with its pebble, the people not yet written stay`() =
        runTest {
            val page = Page(moment = photoMoment().copy(pebble = momentPebble()))
            page.snapshots.save(page.id, "user-1", CompleteSnapshot(2, 1, listOf("e-1"), listOf("d-1"), listOf("s-tom")))
            open(page)
            assertEquals(CompleteSnapshot(soulIds = listOf("s-tom")), page.snapshots.stored[page.id]?.second)

            page.snapshots.save(page.id, "user-1", CompleteSnapshot(intensity = 2))
            page.vm.onResumed()
            page.vm.onResumed()
            advanceUntilIdle()
            assertNull(page.snapshots.stored[page.id])
        }

    @Test
    fun `a sentence begun by another account, or on another moment, is not said`() =
        runTest {
            val page = Page()
            page.snapshots.save(page.id, "user-2", CompleteSnapshot(intensity = 2))
            page.snapshots.save("another-moment", "user-1", CompleteSnapshot(intensity = 2))
            assertFalse(open(page).ui.hasStartedPebble)
        }

    /** What an earlier process had typed and not saved, on a page that is not read yet. */
    private fun TestScope.killedWith(name: String?): SavedStateHandle {
        val page = open()
        page.server.faults += List(9) { Fault.NeverArrived }
        name?.let(page.vm::onNameChange)
        page.vm.onAppStopped()
        advanceUntilIdle()
        return SavedStateHandle(page.handle.keys().associateWith { page.handle.get<Any>(it) })
    }

    @Test
    fun `after a kill, a way out before the page is read asks about the text`() =
        runTest {
            val states = mapOf("still loading" to false, "the read failed" to true)
            for ((state, hasFailed) in states) {
                val page = Page(handle = killedWith("La Seine"))
                val gate = CompletableDeferred<Unit>()
                page.server.readsFail = hasFailed
                page.server.readGate = gate.takeUnless { hasFailed }
                page.vm.start(page.id, keptAtOnce = true)
                advanceUntilIdle()
                assertEquals(state, if (hasFailed) KeptUiState.Error else KeptUiState.Loading, page.vm.uiState.value)
                assertTrue(state, page.ends(this) { page.vm.onDone() }.isEmpty())
                assertEquals("$state, the first one says why", KeptWayOut.HELD, page.vm.wayOut.value)
                assertTrue(state, page.ends(this) { page.vm.onDone() }.isEmpty())
                assertTrue(state, page.asks)
                assertTrue("$state, keep editing", page.ends(this) { page.vm.onKeepEditing() }.isEmpty())
                assertFalse(state, page.asks)
                page.vm.onDone()
                advanceUntilIdle()
                assertEquals(state, listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onLeaveWithoutSaving() })
                assertTrue(state, page.handle.keys().none { page.handle.get<Any>(it) == "La Seine" })
                gate.complete(Unit)
                advanceUntilIdle()
                assertTrue("$state, the text was given up", page.sent.isEmpty())
            }
        }

    @Test
    fun `after a kill with nothing unsaved, a way out before the page is read leaves`() =
        runTest {
            val page = Page(handle = killedWith(null))
            page.server.readsFail = true
            page.vm.start(page.id, keptAtOnce = true)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
            assertFalse(page.asks)
        }

    @Test
    fun `a restored text the moment already has asks nothing, and is not restored again`() =
        runTest {
            val page = Page(handle = killedWith("La Seine"))
            page.server.change(page.id) { it.copy(name = "La Seine") }
            page.server.readGate = CompletableDeferred()
            page.vm.start(page.id, keptAtOnce = true)
            repeat(2) { page.vm.onDone() }
            runCurrent()
            assertTrue(page.asks)
            page.server.readGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals("its save had landed", KeptWayOut.FREE, page.vm.wayOut.value)
            assertTrue(page.handle.keys().none { page.handle.get<Any>(it) == "La Seine" })
        }

    @Test
    fun `with the people unknown and the page unreadable the first way out says why, and the second asks`() =
        runTest {
            val page = open()
            page.server.faults += List(9) { Fault.NeverArrived }
            page.server.readsFail = true
            page.vm.onNameChange("La Seine")
            page.vm.onPeopleUnknown(page.id)
            advanceUntilIdle()
            assertEquals("the page stays", "La Seine", page.ui.fields.name)
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertEquals(KeptWayOut.HELD, page.vm.wayOut.value)
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertTrue(page.asks)
        }

    @Test
    fun `a space typed at the end stays through a read`() =
        runTest {
            val page = open()
            page.vm.onResumed()
            page.vm.onNameChange("Dinner with ")
            page.vm.onWordsChange("It was ")
            page.vm.onAppStopped()
            page.vm.onResumed()
            advanceUntilIdle()
            assertEquals("Dinner with ", page.ui.fields.name)
            assertEquals("It was ", page.ui.fields.description)
            assertEquals("the field is not drawn again", 0, page.ui.fieldsVersion)
        }

    // ---- The ways out ----

    @Test
    fun `no way out shows the moment to anyone`() =
        runTest {
            val ways =
                mapOf<String, (KeptViewModel) -> Unit>(
                    "done, back" to { it.onDone() },
                    "the app stops" to { it.onAppStopped() },
                    "a door" to { it.onDoor(KeptDoor.PEBBLE) },
                    "back in front" to { it.onResumed() },
                )
            for ((way, act) in ways) {
                for (owed in listOf(null, failed("c-1"))) {
                    val page = Page()
                    owed?.let { page.pendings.set(page.id, it) }
                    open(page)
                    if (owed == null) page.vm.onPerson("c-1")
                    page.vm.onNameChange("La Seine")
                    act(page.vm)
                    act(page.vm)
                    advanceUntilIdle()
                    assertTrue(way, page.server.audiences.isEmpty())
                }
            }
        }

    // ---- Done during a share ----

    @Test
    fun doneWaitsForTheShareAndStaysOnceWhenItFails() =
        runTest {
            val failures = mapOf(refused to ShareNotice.Refused, Fault.LostAnswer to ShareNotice.Unchecked)
            for ((fault, notice) in failures) {
                val page = open()
                val gate = CompletableDeferred<Unit>()
                page.server.audienceGate = gate
                page.server.audienceFaults += fault
                page.vm.onPerson("c-1")
                page.vm.onShow()
                runCurrent()
                val effects = recordEffects(page.vm.effects)
                page.vm.onDone()
                runCurrent()
                assertTrue("$fault: it waits", effects.values.isEmpty())
                assertTrue(page.ui.isLeaving)
                gate.complete(Unit)
                advanceUntilIdle()
                effects.stop()
                assertTrue("$fault: it is there to be read", effects.values.isEmpty())
                assertEquals(notice, page.ui.notice)
                assertFalse(page.ui.isLeaving)
                assertEquals("$fault", listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
            }
        }

    @Test
    fun `no way on opens during a share, and a share that fails is read first`() =
        runTest {
            val ways =
                mapOf<String, (KeptViewModel) -> Unit>(
                    "people" to { it.onDoor(KeptDoor.PEOPLE) },
                    "the people row" to { it.onPeopleRow() },
                    "pebble" to { it.onDoor(KeptDoor.PEBBLE) },
                    "voice" to { it.onDoor(KeptDoor.VOICE) },
                    "sharing" to { it.onSharingRow() },
                )
            for ((way, act) in ways) {
                for (fault in listOf(refused, Fault.LostAnswer, null)) {
                    val page = open()
                    val gate = CompletableDeferred<Unit>()
                    page.server.audienceGate = gate
                    page.server.audienceFaults += fault
                    page.vm.onPerson("c-1")
                    page.vm.onShow()
                    runCurrent()
                    val effects = recordEffects(page.vm.effects)

                    fun hasGoneOn() = effects.values.isNotEmpty() || page.vm.voiceForm.state.value.sheet != null
                    act(page.vm)
                    runCurrent()
                    assertFalse("$way waits", hasGoneOn())
                    gate.complete(Unit)
                    advanceUntilIdle()
                    if (fault != null) {
                        assertFalse("$way, $fault: it is there to be read", hasGoneOn())
                        assertNotNull(page.ui.notice)
                        assertEquals("brought into view", 1, page.ui.holds)
                        act(page.vm)
                        advanceUntilIdle()
                    }
                    assertTrue("$way, $fault: it goes on", hasGoneOn())
                    effects.stop()
                }
            }
        }

    @Test
    fun `done during a share that goes through leaves after it`() =
        runTest {
            val page = open()
            val gate = CompletableDeferred<Unit>()
            page.server.audienceGate = gate
            page.vm.onPerson("c-1")
            page.vm.onShow()
            runCurrent()
            val effects = recordEffects(page.vm.effects)
            page.vm.onDone()
            runCurrent()
            assertTrue(effects.values.isEmpty())
            gate.complete(Unit)
            advanceUntilIdle()
            effects.stop()
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), effects.values)
        }

    @Test
    fun `a share that had failed before does not hold done`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            assertEquals(ShareNotice.Refused, page.ui.notice)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
        }

    @Test
    fun `done is said once and the checklist ticks then`() =
        runTest {
            val page = open()
            val ends =
                page.ends(this) {
                    page.vm.onDone()
                    page.vm.onDone()
                }
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), ends)
            assertEquals(1, page.achievements.fireCheckCount)
            assertTrue("and nothing after it", page.ends(this) { page.vm.onDoor(KeptDoor.PEBBLE) }.isEmpty())
        }

    @Test
    fun aDeletedMomentClosesThePage() =
        runTest {
            val page = open()
            page.vm.onResumed()
            page.server.moments.clear()
            assertEquals(listOf<KeptEffect>(KeptEffect.Gone), page.ends(this) { page.vm.onResumed() })

            val saving = open()
            saving.server.moments.clear()
            saving.vm.onNameChange("La Seine")
            assertEquals("found by a save", listOf<KeptEffect>(KeptEffect.Gone), saving.ends(this) { saving.vm.onDone() })
        }

    @Test
    fun `a page that cannot load says so and can try again`() =
        runTest {
            val page = Page()
            page.server.readsFail = true
            page.vm.start(page.id, keptAtOnce = false)
            assertEquals(KeptUiState.Loading, page.vm.uiState.value)
            advanceUntilIdle()
            assertEquals(KeptUiState.Error, page.vm.uiState.value)
            page.server.readsFail = false
            page.vm.retry()
            advanceUntilIdle()
            assertEquals("Le canal", page.ui.detail.name)
        }

    // ---- Show to… ----

    @Test
    fun showSavesTheFieldsFirst() =
        runTest {
            val page = open()
            page.vm.onPerson("c-1")
            page.vm.onNameChange("La Seine")
            val gate = CompletableDeferred<Unit>()
            page.server.gate = gate
            page.vm.onShow()
            page.vm.onShow()
            runCurrent()
            assertTrue("nobody sees an older text", page.server.audiences.isEmpty())
            assertFalse(page.ui.fieldsEnabled)
            page.vm.onPerson("c-2")
            page.vm.onNameChange("Trop tard")
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(withLea), page.server.audiences)
            assertEquals("La Seine", page.stored.name)
            assertEquals(withLea, page.ui.seenBy)
            assertFalse("shown: the row says it now", page.ui.showsBar)
        }

    @Test
    fun `a text that is not saved is shown to nobody`() =
        runTest {
            val page = open()
            page.vm.onPerson("c-1")
            page.vm.onNameChange("La Seine")
            page.server.faults += Fault.NeverArrived
            page.vm.onShow()
            advanceUntilIdle()
            assertTrue(page.server.audiences.isEmpty())
            assertNotNull(page.ui.fieldsErrorRes)
            assertTrue("the button can be pressed again", page.ui.canShow)
        }

    @Test
    fun `at Me there is nobody to show it to`() =
        runTest {
            val page = open()
            assertTrue(page.ui.showsBar)
            assertFalse(page.ui.canShow)
            page.vm.onShow()
            advanceUntilIdle()
            assertTrue(page.server.audiences.isEmpty())
        }

    // ---- A share that failed ----

    @Test
    fun retryOfARefusedShareSendsItOnce() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            assertEquals(ShareNotice.Refused, page.ui.notice)
            assertNull("the line says it, not the row", page.ui.seenBy)
            page.vm.onShow()
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(listOf(withLea), page.server.audiences)
            assertNull(page.ui.notice)
            assertEquals(withLea, page.ui.seenBy)
            assertNull(page.pendings.get(page.id))
        }

    /** [failed], pressed with the photo's answer the person usually gives. */
    private fun pressedWith(
        usual: Boolean,
        hasText: Boolean = true,
    ) = failed("c-1").let {
        it.copy(
            choice =
                it.choice.copy(
                    hasPhoto = true,
                    hasText = hasText,
                    photo = PhotoAnswer(usual = PhotoAnswer.Usual.Known(usual)),
                ),
        )
    }

    @Test
    fun `try again sends the photo's answer it was pressed with, whatever is read since`() =
        runTest {
            val reads =
                mapOf<String, (FakeProfileService) -> Unit>(
                    "the read fails" to { it.usualPhotoAnswerFailure = IOException("offline") },
                    "it is Yes now" to { it.usualPhotoAnswer = true },
                    "it is No now" to { it.usualPhotoAnswer = false },
                )
            for ((read, set) in reads) {
                for (pressed in listOf(true, false)) {
                    val page = Page()
                    set(page.profiles)
                    page.pendings.set(page.id, pressedWith(pressed))
                    open(page, keptAtOnce = false)
                    assertTrue(read, page.ui.canRetryShare)
                    page.vm.onShow()
                    advanceUntilIdle()
                    val sent = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"), photosShared = pressed)
                    assertEquals("$read, pressed with $pressed", listOf(sent), page.server.audiences)
                }
            }
        }

    @Test
    fun `try again is not offered while there is nothing to show`() =
        runTest {
            val page = Page(moment = photoMoment(name = null))
            page.pendings.set(page.id, pressedWith(false))
            open(page, keptAtOnce = false)
            assertEquals(ShareNotice.Refused, page.ui.notice)
            assertFalse(page.ui.canRetryShare)
        }

    /** Offline a retry can fail before the page draws again: only the count tells that it did (contract 4). */
    @Test
    fun `each failure is counted, a text, a voice and a share alike`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page)
            assertEquals(KeptFailures(), page.ui.failures)
            page.server.audienceFaults += listOf(refused, refused)
            page.vm.onShow()
            advanceUntilIdle()
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(KeptFailures(share = 2), page.ui.failures)

            page.server.faults += List(2) { Fault.NeverArrived }
            page.vm.onNameChange("La Seine")
            page.vm.onFieldLeft()
            advanceUntilIdle()
            page.vm.onRetryFields()
            advanceUntilIdle()
            assertEquals(KeptFailures(share = 2, fields = 2), page.ui.failures)

            page.vm.onRetryFields()
            advanceUntilIdle()
            page.server.faults += List(2) { Fault.NeverArrived }
            record(page)
            advanceUntilIdle()
            page.vm.onRetryTake()
            advanceUntilIdle()
            assertEquals(KeptFailures(share = 2, fields = 2, take = 2), page.ui.failures)
        }

    @Test
    fun `a check that cannot read the moment is counted`() =
        runTest {
            val page = lost(landed = false)
            page.server.readsFail = true
            page.vm.onCheckAgain()
            advanceUntilIdle()
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertEquals(ShareNotice.Unchecked, page.ui.notice)
            assertEquals(KeptFailures(share = 1, reads = 2), page.ui.failures)
        }

    @Test
    fun `a refused share waits for the moment to be read, which may be gone`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page)
            val seen = mutableListOf<Pair<Int, Boolean>>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                page.vm.uiState.collect { now ->
                    if (now is KeptUiState.Content) seen += now.failures.share to now.isNoticeSettled
                }
            }

            fun settled(share: Int) = seen.filter { it.first == share }.map { it.second }.distinct()
            page.server.audienceFaults += refused
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals("read first", listOf(false, true), settled(share = 1))
            assertTrue(page.ui.isNoticeSettled)

            page.server.audienceFaults += refused
            page.server.moments.clear()
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals("gone: never said", listOf(false), settled(share = 2))
        }

    @Test
    fun `refused again, it can be tried again`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            page.server.audienceFaults += refused
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(ShareNotice.Refused, page.ui.notice)
            assertEquals(
                listOf("c-1"),
                page.pendings
                    .get(page.id)
                    ?.choice
                    ?.pick
                    ?.people,
            )
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(withLea, page.ui.seenBy)
        }

    @Test
    fun `someone gone leaves the line and the choice, and the others are asked for at the next tap`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1", "c-2"))
            open(page, keptAtOnce = false)
            page.connections.connections = listOf(tom)
            page.server.audienceFaults += personGone
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals("nothing is sent without a tap", 1, page.server.audiences.size)
            assertEquals(ShareNotice.Refused, page.ui.notice)
            assertEquals(listOf("c-2"), page.ui.choice.pick.people)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(people("c-2"), page.server.audiences.last())
        }

    @Test
    fun `with nobody left the moment stays with the person, and no button names who is gone`() =
        runTest {
            for (keptAtOnce in listOf(false, true)) {
                val page = Page()
                page.pendings.set(page.id, failed("c-1"))
                open(page, keptAtOnce)
                page.connections.connections = listOf(tom)
                page.server.audienceFaults += personGone
                page.vm.onShow()
                advanceUntilIdle()
                assertEquals(ShareNotice.StaysWithYou, page.ui.notice)
                assertEquals(Pick.ME, page.ui.choice.pick)
                assertFalse(
                    page.ui.choice.connections
                        .orEmpty()
                        .any { it.connectionId == "c-1" },
                )
                assertNull(page.pendings.get(page.id))
                page.vm.onShow()
                advanceUntilIdle()
                assertEquals("never wider", 1, page.server.audiences.size)
            }
        }

    @Test
    fun `someone gone before the page opened is not named by it`() =
        runTest {
            val page = Page(connections = FakeConnectionsService(listOf(tom)))
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            assertEquals(ShareNotice.StaysWithYou, page.ui.notice)
            assertEquals(MomentSharing.ONLY_ME, page.ui.seenBy)
        }

    /** Capture found that nobody it was for is a connection any more. */
    @Test
    fun `a share that ended with nobody left says the moment stays with you`() =
        runTest {
            val page = Page(connections = FakeConnectionsService(listOf(tom)))
            page.pendings.set(page.id, failed().let { it.copy(choice = it.choice.copy(pick = Pick.ME)) })
            open(page, keptAtOnce = false)
            assertEquals(ShareNotice.StaysWithYou, page.ui.notice)
            assertEquals(MomentSharing.ONLY_ME, page.ui.seenBy)
            assertTrue(page.server.audiences.isEmpty())
        }

    @Test
    fun `when the line cannot name everyone, Try again reads the people and sends nothing`() =
        runTest {
            val page = Page()
            val owed = failed("c-1", "c-2")
            page.connections.failNext = IOException("offline")
            page.pendings.set(page.id, owed.copy(choice = owed.choice.copy(mustReadPeople = true)))
            open(page, keptAtOnce = false)
            page.connections.connections = listOf(lea)
            page.vm.onShow()
            advanceUntilIdle()
            assertTrue(page.server.audiences.isEmpty())
            assertEquals(listOf("c-1"), page.ui.choice.pick.people)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(listOf(withLea), page.server.audiences)
        }

    @Test
    fun `another choice is not the share that failed`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page)
            page.vm.onPerson("c-1")
            advanceUntilIdle()
            assertNull("back to Me by hand says nothing", page.ui.notice)
            page.vm.onPerson("c-2")
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(listOf(people("c-2")), page.server.audiences)
        }

    // ---- A lost answer ----

    /** A page whose Try again had no answer; [landed] says what the server did. */
    private fun TestScope.lost(landed: Boolean): Page {
        val page = Page()
        page.pendings.set(page.id, failed("c-1"))
        open(page, keptAtOnce = false)
        page.server.audienceFaults += if (landed) Fault.LostAnswer else Fault.NeverArrived
        page.vm.onShow()
        advanceUntilIdle()
        assertEquals(ShareNotice.Unchecked, page.ui.notice)
        assertNull("nobody is named", page.ui.detail.sharing)
        assertNull(page.ui.seenBy)
        return page
    }

    @Test
    fun checkAgainReadsTheMomentAndSendsNothing() =
        runTest {
            val page = lost(landed = false)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals("no Try again before a read", 1, page.server.audiences.size)
            page.vm.onCheckAgain()
            assertTrue(page.ui.isChecking)
            advanceUntilIdle()
            assertFalse(page.ui.isChecking)
            assertEquals(1, page.server.audiences.size)
            assertTrue(page.sent.isEmpty())
        }

    @Test
    fun checkFindsItShared() =
        runTest {
            val page = lost(landed = true)
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertNull(page.ui.notice)
            assertEquals(withLea, page.ui.seenBy)
            assertNull(page.pendings.get(page.id))
        }

    @Test
    fun checkFindsItAtMe() =
        runTest {
            val page = lost(landed = false)
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertEquals(ShareNotice.Refused, page.ui.notice)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(withLea, page.ui.seenBy)
        }

    @Test
    fun checkFindsThePersonStillLeftOut() =
        runTest {
            val page = Page()
            page.server.change(page.id) { it.withSharing(people("c-2")).withPeople(listOf(SoulRef("s-lea", "Léa"))) }
            page.server.readsFail = true
            page.pendings.set(page.id, PendingShare(SharingChoiceState(isUnchecked = true), AddedPerson("s-lea", "c-1", "Léa")))
            open(page, keptAtOnce = false)
            page.server.readsFail = false
            page.vm.retry()
            advanceUntilIdle()
            assertEquals(ShareNotice.NotAdded(AddedPerson("s-lea", "c-1", "Léa")), page.ui.notice)
            assertEquals("who sees it is still said", people("c-2"), page.ui.seenBy)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals("nobody leaves", listOf(people("c-2", "c-1")), page.server.audiences)
            assertNull(page.ui.notice)
        }

    @Test
    fun `the person to add is added to whoever sees the moment at the tap`() =
        runTest {
            val page = Page()
            page.server.change(page.id) { it.withSharing(people("c-2")).withPeople(listOf(SoulRef("s-lea", "Léa"))) }
            page.pendings.set(page.id, PendingShare(adds = AddedPerson("s-lea", "c-1", "Léa")))
            open(page, keptAtOnce = false)
            page.server.readsFail = true
            page.vm.onShow()
            advanceUntilIdle()
            assertTrue("not from an old list", page.server.audiences.isEmpty())
            page.server.readsFail = false
            page.server.change(page.id) { it.withSharing(MomentSharing.of(MomentAudience.PUBLIC)) }
            page.vm.onShow()
            advanceUntilIdle()
            assertTrue("they see it already, and the level never narrows", page.server.audiences.isEmpty())
            assertNull(page.ui.notice)
        }

    @Test
    fun `back in front after a lost answer, nobody is named and Check again is still there`() =
        runTest {
            val page = lost(landed = false)
            page.vm.onResumed()
            page.vm.onResumed()
            advanceUntilIdle()
            assertEquals("it may still land", ShareNotice.Unchecked, page.ui.notice)
            assertNull(page.ui.seenBy)
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertEquals(ShareNotice.Refused, page.ui.notice)
        }

    @Test
    fun `back in front after a lost answer, the share found there ends the doubt`() =
        runTest {
            val page = lost(landed = true)
            page.vm.onResumed()
            page.vm.onResumed()
            advanceUntilIdle()
            assertNull(page.ui.notice)
            assertEquals(withLea, page.ui.seenBy)
        }

    @Test
    fun `an audience that can no longer be read is not named, and can be asked for`() =
        runTest {
            val page = open()
            page.vm.onResumed()
            page.server.readsFail = true
            page.vm.onResumed()
            advanceUntilIdle()
            assertEquals(ShareNotice.Unchecked, page.ui.notice)
            assertNull(page.ui.seenBy)
            assertFalse("Show to… says it is at Me", page.ui.showsBar)
            page.server.readsFail = false
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertNull(page.ui.notice)
            assertTrue(page.ui.showsBar)
        }

    @Test
    fun `a slow read of the page never erases a share made since`() =
        runTest {
            val page = open()
            page.vm.onResumed()
            val slow = CompletableDeferred<Unit>()
            page.server.readGate = slow
            page.vm.onResumed()
            runCurrent()
            page.server.readGate = null
            page.audiences.send(page.id, withLea) { page.server.setAudience(page.id, withLea) }
            slow.complete(Unit)
            advanceUntilIdle()
            assertEquals(withLea, page.ui.seenBy)
        }

    @Test
    fun `when a name is missing, Try again reads the moment too, and a share found there is over`() =
        runTest {
            val page = Page()
            val owed = failed("c-1", "c-2")
            page.connections.failNext = IOException("offline")
            page.pendings.set(page.id, owed.copy(choice = owed.choice.copy(mustReadPeople = true)))
            open(page, keptAtOnce = false)
            page.server.change(page.id) { it.withSharing(people("c-1", "c-2")) }
            page.vm.onShow()
            advanceUntilIdle()
            assertTrue(page.server.audiences.isEmpty())
            assertNull(page.ui.notice)
            assertEquals(people("c-1", "c-2"), page.ui.seenBy)
        }

    @Test
    fun checkFindsItDeleted() =
        runTest {
            val page = lost(landed = false)
            page.server.moments.clear()
            assertEquals(listOf<KeptEffect>(KeptEffect.Gone), page.ends(this) { page.vm.onCheckAgain() })
            assertNull(page.pendings.get(page.id))
        }

    @Test
    fun checkFails() =
        runTest {
            val page = lost(landed = true)
            page.server.readsFail = true
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertEquals(ShareNotice.Unchecked, page.ui.notice)
            assertNull(page.ui.detail.sharing)
            assertFalse(page.ui.isChecking)
        }

    @Test
    fun `a read begun before the share says nothing of it`() =
        runTest {
            val page = Page()
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            page.vm.onResumed()
            val gate = CompletableDeferred<Unit>()
            page.server.readGate = gate
            page.vm.onResumed()
            runCurrent()
            page.server.audienceFaults += Fault.LostAnswer
            page.vm.onShow()
            runCurrent()
            page.server.readGate = null
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals("it read Only you, and it may not be", ShareNotice.Unchecked, page.ui.notice)
        }

    @Test
    fun `a share that landed is shown even when the next read fails`() =
        runTest {
            val page = open()
            page.vm.onPerson("c-1")
            page.server.readsFail = true
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(withLea, page.ui.seenBy)
            assertNull(page.ui.notice)
        }

    @Test
    fun `after a lost answer the sheet can still say Only you`() =
        runTest {
            val page = lost(landed = true)
            page.audiences.send(page.id, MomentSharing.ONLY_ME) { page.server.setAudience(page.id, MomentSharing.ONLY_ME) }
            page.vm.onAudienceSaved()
            advanceUntilIdle()
            assertNull(page.ui.notice)
            assertEquals(MomentSharing.ONLY_ME, page.ui.seenBy)
            assertNull(page.pendings.get(page.id))
        }

    @Test
    fun `after the sheet said Only you, the bar is back at Me`() =
        runTest {
            val page = open()
            page.vm.onPerson("c-1")
            page.vm.onShow()
            advanceUntilIdle()
            assertFalse(page.ui.showsBar)
            page.audiences.send(page.id, MomentSharing.ONLY_ME) { page.server.setAudience(page.id, MomentSharing.ONLY_ME) }
            page.vm.onAudienceSaved()
            advanceUntilIdle()
            assertTrue(page.ui.showsBar)
            assertEquals(Pick.ME, page.ui.choice.pick)
            assertFalse(page.ui.canShow)
        }

    @Test
    fun `a sheet whose save had no answer leaves the line until a read`() =
        runTest {
            val page = open(keptAtOnce = false)
            page.server.audienceFaults += Fault.LostAnswer
            runCatching { page.audiences.send(page.id, withLea) { page.server.setAudience(page.id, withLea) } }
            page.vm.onAudienceUnknown()
            advanceUntilIdle()
            assertEquals(ShareNotice.Unchecked, page.ui.notice)
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertNull(page.ui.notice)
            assertEquals(withLea, page.ui.seenBy)
        }

    @Test
    fun aProcessDeathForgetsThePendingShare() =
        runTest {
            val page = Page(connections = FakeConnectionsService(listOf(connection("lea-id", "Léa"), tom)))
            open(page)
            page.vm.onPerson("lea-id")
            page.server.audienceFaults += refused
            page.vm.onNameChange("La Seine")
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(ShareNotice.Refused, page.ui.notice)
            val copy = SavedStateHandle(page.handle.keys().associateWith { page.handle.get<Any>(it) })
            assertFalse(copy.keys().any { "lea-id" in copy.get<Any>(it).toString() || "Léa" in copy.get<Any>(it).toString() })

            val again = open(Page(handle = copy, server = page.server))
            assertNull(again.ui.notice)
            assertEquals(Pick.ME, again.ui.choice.pick)
            assertEquals(MomentSharing.ONLY_ME, again.ui.detail.sharing)
        }

    // ---- The people ----

    @Test
    fun `who was there closes its door`() =
        runTest {
            val page = open(keptAtOnce = false)
            val asked = page.ends(this) { page.vm.onDoor(KeptDoor.PEOPLE) }.single() as KeptEffect.AskPeople
            assertEquals(page.id, asked.detail.id)
            val here = listOf(SoulRef("s-1", "Léa"))
            page.server.change(page.id) { it.withPeople(here) }
            page.vm.onPeople(page.id, here)
            assertFalse(KeptDoor.PEOPLE in page.ui.doors)
            advanceUntilIdle()
            assertEquals(here, page.ui.detail.people)
        }

    @Test
    fun `people nobody can say are read again, over the text typed meanwhile`() =
        runTest {
            val page = open()
            page.vm.onNameChange("La Seine")
            page.vm.onPeopleUnknown(page.id)
            assertEquals("La Seine", page.ui.fields.name)
            advanceUntilIdle()
            assertEquals("La Seine", page.ui.fields.name)
        }

    /** Both ways the page learns it: from its own chooser, and on coming back from the sentence. */
    @Test
    fun `people nobody can say are not shown nor opened, and the page stays offline`() =
        runTest {
            val old = listOf(SoulRef("s-1", "Léa"))
            val ways =
                mapOf<String, (Page) -> Unit>(
                    "the chooser" to { it.vm.onPeopleUnknown(it.id) },
                    "the sentence" to {
                        it.peopleWrites.pageIsStale(it.id)
                        it.vm.onResumed()
                    },
                )
            for ((way, act) in ways) {
                val page = open(Page(moment = photoMoment().withPeople(old)), keptAtOnce = false)
                page.vm.onResumed()
                advanceUntilIdle()
                page.server.readsFail = true
                act(page)
                assertTrue(
                    way,
                    page.ui.detail.people
                        .isEmpty(),
                )
                assertNull("being read", page.ui.peopleErrorRes)
                advanceUntilIdle()
                assertTrue(
                    way,
                    page.ui.detail.people
                        .isEmpty(),
                )
                assertNotNull("$way: it is said", page.ui.peopleErrorRes)
                assertFalse("$way: no door on an old list", KeptDoor.PEOPLE in page.ui.doors)
                assertTrue(way, page.ends(this) { page.vm.onPeopleRow() }.isEmpty())

                val now = listOf(SoulRef("s-2", "Tom"))
                page.server.readsFail = false
                page.server.change(page.id) { it.withPeople(now) }
                page.vm.onCheckAgain()
                advanceUntilIdle()
                assertEquals(way, now, page.ui.detail.people)
                assertNull(page.ui.peopleErrorRes)
            }
        }

    // ---- A voice ----

    private fun TestScope.record(page: Page) {
        page.voices.machines.capture.recordedMs = 5_000
        page.vm.onDoor(KeptDoor.VOICE)
        page.vm.voiceForm.recorderMachine
            .send(VoiceMachineIntent.RECORD)
        advanceTimeBy(5_000)
        page.vm.voiceForm.recorderMachine
            .send(VoiceMachineIntent.STOP)
        runCurrent()
        page.vm.voiceForm.keep()
    }

    @Test
    fun `a voice recorded here joins the moment, alone in its save`() =
        runTest {
            val page = open(keptAtOnce = false)
            record(page)
            assertFalse("its door goes at once", KeptDoor.VOICE in page.ui.doors)
            advanceUntilIdle()
            val payload = page.sent.single()
            assertEquals(MomentSavePayload(id = page.id, voice = payload.voice), payload)
            assertNotNull(page.ui.detail.voice)
            assertNull(page.ui.take)
        }

    @Test
    fun `done waits for the voice, and a voice that failed keeps the page`() =
        runTest {
            val page = open(keptAtOnce = false)
            // Two: the upload tries again once by itself.
            page.voices.repo.uploadResults += listOf(IOException("offline"), IOException("offline"))
            record(page)
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertNotNull(page.ui.takeErrorRes)
            page.server.faults += Fault.LostAnswer
            page.vm.onRetryTake()
            advanceUntilIdle()
            assertNotNull("uploaded, its save had no answer", page.ui.takeErrorRes)
            page.vm.onRetryTake()
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
            assertEquals(
                "one voice, one id",
                1,
                page.sent
                    .map { it.voice?.id }
                    .distinct()
                    .size,
            )
            assertNotNull(page.stored.voice)
        }

    /** The pebble's end closes this page too, and an unsent take goes with it. */
    @Test
    fun `the pebble's door waits for the voice, and one that failed keeps the page`() =
        runTest {
            for (keptAtOnce in listOf(true, false)) {
                val page = open(keptAtOnce = keptAtOnce)
                record(page)
                val effects = recordEffects(page.vm.effects)
                page.vm.onDoor(KeptDoor.PEBBLE)
                runCurrent()
                assertTrue("not before the voice is on the moment", effects.values.isEmpty() || page.stored.voice != null)
                advanceUntilIdle()
                effects.stop()
                assertEquals(listOf<KeptEffect>(KeptEffect.MakePebble), effects.values)
                assertNotNull(page.stored.voice)
            }
            val page = open(keptAtOnce = false)
            page.voices.repo.uploadResults += List(2) { IOException("offline") }
            record(page)
            assertTrue("it failed meanwhile", page.ends(this) { page.vm.onDoor(KeptDoor.PEBBLE) }.isEmpty())
            assertNotNull(page.ui.takeErrorRes)
            assertEquals("and its line comes into view", 1, page.ui.holds)
            assertTrue("it had failed", page.ends(this) { page.vm.onDoor(KeptDoor.PEBBLE) }.isEmpty())
            assertEquals(2, page.ui.holds)
            page.vm.onRetryTake()
            runCurrent()
            assertEquals(listOf<KeptEffect>(KeptEffect.MakePebble), page.ends(this) { page.vm.onDoor(KeptDoor.PEBBLE) })
            assertNotNull(page.stored.voice)
        }

    @Test
    fun `the doors that come back to the page do not wait for the voice`() =
        runTest {
            val page = open(keptAtOnce = false)
            page.voices.repo.uploadResults += List(2) { IOException("offline") }
            record(page)
            advanceUntilIdle()
            assertTrue(page.ends(this) { page.vm.onDoor(KeptDoor.PEOPLE) }.single() is KeptEffect.AskPeople)
            assertTrue(page.ends(this) { page.vm.onSharingRow() }.single() is KeptEffect.ChangeSharing)
        }

    @Test
    fun `offline, a failed voice whose page loses its people still says why, and removing it leaves`() =
        runTest {
            val page = open(keptAtOnce = false)
            page.voices.repo.uploadResults += List(4) { IOException("offline") }
            record(page)
            advanceUntilIdle()
            page.server.readsFail = true
            page.vm.onPeopleUnknown(page.id)
            advanceUntilIdle()
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertEquals("Done says why", R.string.voice_save_error_failed, page.ui.takeErrorRes)
            assertEquals(1, page.ui.holds)
            page.vm.onRetryTake()
            runCurrent()
            assertNotNull("on its way, it is still shown", page.ui.take)
            advanceUntilIdle()
            assertNotNull(page.ui.takeErrorRes)

            page.vm.voiceForm.openListening()
            page.vm.voiceForm.askToRemove()
            page.vm.voiceForm.confirmQuestion()
            advanceUntilIdle()
            assertNull(page.ui.take)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
        }

    /** Contract 14: whatever a reload finds, or fails to read. */
    @Test
    fun `a failed voice stays said through a reload, and removing it from the page leaves offline`() =
        runTest {
            val saved = VoiceNote("v-other", "user-1/v-other/voice.m4a", 7_000)
            for (keptAtOnce in listOf(true, false)) {
                for (isFound in listOf(true, false)) {
                    val case = "kept at once: $keptAtOnce, found: $isFound"
                    val page = open(keptAtOnce = keptAtOnce)
                    page.vm.onResumed()
                    page.voices.repo.uploadResults += List(2) { IOException("offline") }
                    record(page)
                    advanceUntilIdle()
                    if (isFound) page.server.change(page.id) { it.copy(voice = saved) } else page.server.readsFail = true
                    page.vm.onResumed()
                    advanceUntilIdle()
                    assertEquals(case, R.string.voice_save_error_failed, page.ui.takeErrorRes)
                    assertNotNull(case, page.ui.take)
                    assertEquals("$case: the saved one plays too", saved.takeIf { isFound }, page.ui.detail.voice)

                    page.server.readsFail = true
                    page.vm.voiceForm.askToRemoveFromPage()
                    assertEquals(case, VoiceQuestion.REMOVE, page.vm.voiceForm.state.value.question)
                    page.vm.voiceForm.dismissQuestion()
                    advanceUntilIdle()
                    assertNotNull("$case: Cancel keeps it", page.ui.take)
                    assertNotNull(case, page.ui.takeErrorRes)
                    assertTrue(case, page.ends(this) { page.vm.onDone() }.isEmpty())

                    page.vm.voiceForm.askToRemoveFromPage()
                    page.vm.voiceForm.confirmQuestion()
                    advanceUntilIdle()
                    assertNull(case, page.ui.takeErrorRes)
                    assertEquals(case, listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
                    assertEquals("$case: theirs is untouched", saved.takeIf { isFound }, page.stored.voice)
                }
            }
        }

    @Test
    fun `a voice that did not join the moment can be retried or removed, and a refusal has its own words`() =
        runTest {
            val lines =
                mapOf(
                    Fault.NeverArrived to R.string.voice_save_error_failed,
                    Fault.Refused("moment_empty") to R.string.moment_error_empty,
                )
            for ((fault, line) in lines) {
                val page = open(keptAtOnce = false)
                page.server.faults += fault
                record(page)
                advanceUntilIdle()
                assertEquals("$fault", line, page.ui.takeErrorRes)
            }
        }

    /** The client drops a request with a cancellation of its own: the page's work goes on. */
    @Test
    fun `a voice whose request was dropped can be sent again`() =
        runTest {
            val page = open(keptAtOnce = false)
            page.server.faults += Fault.Dropped
            record(page)
            advanceUntilIdle()
            assertEquals(R.string.voice_save_error_failed, page.ui.takeErrorRes)
            page.vm.onRetryTake()
            advanceUntilIdle()
            assertNull(page.ui.takeErrorRes)
            assertNotNull(page.stored.voice)
        }

    @Test
    fun `a voice that failed is sent again only by the account that recorded it`() =
        runTest {
            val page = open(keptAtOnce = false)
            page.voices.repo.uploadResults += List(2) { IOException("offline") }
            record(page)
            advanceUntilIdle()
            val sent = page.voices.repo.uploads.size
            page.supabase.session = testSession("user-2")
            page.vm.onRetryTake()
            advanceUntilIdle()
            assertEquals(R.string.record_signed_out_error, page.ui.takeErrorRes)
            assertEquals(sent, page.voices.repo.uploads.size)
            assertTrue("the page stays with it", page.ends(this) { page.vm.onDone() }.isEmpty())
            page.supabase.session = testSession("user-1")
            page.vm.onRetryTake()
            advanceUntilIdle()
            assertNotNull(page.stored.voice)
        }

    @Test
    fun `another account's Retry in the voice's sheet is said by the page`() =
        runTest {
            val page = open(keptAtOnce = false)
            page.voices.repo.uploadResults += List(2) { IOException("offline") }
            record(page)
            advanceUntilIdle()
            val times = page.ui.failures.take
            page.supabase.session = testSession("user-2")
            page.vm.voiceForm.openListening()
            page.vm.voiceForm.retryFromSheet()
            advanceUntilIdle()
            assertFalse(page.vm.voiceForm.isSheetOpen)
            assertEquals(R.string.record_signed_out_error, page.ui.takeErrorRes)
            assertEquals("said, as any failure", times + 1, page.ui.failures.take)
        }

    @Test
    fun `the name may go once a voice is there`() =
        runTest {
            val page = open(Page(moment = photoMoment().copy(snaps = emptyList())))
            record(page)
            advanceUntilIdle()
            page.vm.onNameChange("")
            page.vm.onFieldLeft()
            advanceUntilIdle()
            assertNull(page.stored.name)
        }

    // ---- "Show this moment to Tom too?" (F15) ----

    private val tommy = SoulRef("s-tom", "Tommy")

    private fun wordsMoment(sharing: MomentSharing) =
        momentDetail(name = "Le canal", snaps = emptyList(), pebble = null, souls = emptyList()).withSharing(sharing)

    /** The sheet's Done, with Tommy, on a page opened from a kept moment. */
    private fun TestScope.noted(
        sharing: MomentSharing = withLea,
        moment: MomentDetail = wordsMoment(sharing),
        keptAtOnce: Boolean = false,
    ): Page {
        val page = open(Page(moment = moment), keptAtOnce)
        page.connections.links = listOf(SoulLink("s-tom", "Tommy", "c-2"))
        assertNull(page.ui.question)
        page.server.change(page.id) { it.withPeople(listOf(tommy)) }
        page.vm.onPeople(page.id, listOf(tommy))
        page.vm.onAdded(page.id, listOf("s-tom"))
        advanceUntilIdle()
        return page
    }

    @Test
    fun `someone just noted is asked about, and shown the moment on a tap`() =
        runTest {
            val page = noted()
            assertEquals(tom, page.ui.question?.connection)
            assertTrue(page.server.audiences.isEmpty())
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertEquals(people("c-1", "c-2"), page.ui.seenBy)
            assertNull(page.ui.question)
            assertNull(page.ui.notice)
        }

    @Test
    fun `No shows it to nobody`() =
        runTest {
            val page = noted()
            page.vm.onNotToo(page.ui.question!!)
            advanceUntilIdle()
            assertNull(page.ui.question)
            assertTrue(page.server.audiences.isEmpty())
        }

    @Test
    fun `what was typed is saved first, and when it cannot be nobody is shown anything and the question stays`() =
        runTest {
            val page = noted(sharing = withLea, keptAtOnce = true)
            page.vm.onWordsChange("Froid")
            page.server.faults += Fault.NeverArrived
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertTrue(page.server.audiences.isEmpty())
            assertNotNull(page.ui.fieldsErrorRes)
            assertFalse(page.ui.isSharing)
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertEquals("Froid", page.stored.description)
            assertEquals(1, page.server.audiences.size)
        }

    @Test
    fun `Done waits for that share, then leaves`() =
        runTest {
            val page = noted()
            val gate = CompletableDeferred<Unit>()
            page.server.audienceGate = gate
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertTrue(page.ui.isLeaving)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { gate.complete(Unit) })
        }

    @Test
    fun `a refusal keeps the page of a Done that waited, names them, and Retry adds them`() =
        runTest {
            val page = noted()
            val gate = CompletableDeferred<Unit>()
            page.server.audienceGate = gate
            page.server.audienceFaults += Fault.Refused("rate_limited")
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            page.vm.onDone()
            assertTrue(page.ends(this) { gate.complete(Unit) }.isEmpty())
            assertEquals(ShareNotice.NotAdded(AddedPerson("s-tom", "c-2", "Tom")), page.ui.notice)
            assertEquals(1, page.ui.holds)
            assertEquals(1, page.ui.failures.share)
            assertEquals(withLea, page.ui.seenBy)
            assertNull(page.ui.question)
            assertTrue(page.ui.canRetryShare)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(people("c-1", "c-2"), page.ui.seenBy)
            assertNull(page.ui.notice)
        }

    @Test
    fun `without an answer nobody is named until Check again`() =
        runTest {
            val page = noted()
            page.server.audienceFaults += Fault.LostAnswer
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertEquals(ShareNotice.Unchecked, page.ui.notice)
            assertNull(page.ui.seenBy)
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertEquals(people("c-1", "c-2"), page.ui.seenBy)
            assertNull(page.ui.notice)
        }

    @Test
    fun `at Me with a photo the sheet opens with them picked, and a Done that waited stays`() =
        runTest {
            val page = noted(moment = photoMoment())
            page.server.readGate = CompletableDeferred()
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            page.vm.onDone()
            val effect = page.ends(this) { page.server.readGate?.complete(Unit) }.single() as KeptEffect.ChangeSharing
            assertEquals(tom, effect.picked)
            assertTrue(page.server.audiences.isEmpty())
        }

    @Test
    fun `behind the bar the question waits, and comes once the moment is shared`() =
        runTest {
            val page = noted(sharing = MomentSharing.ONLY_ME, keptAtOnce = true)
            assertTrue(page.ui.showsBar)
            assertNull(page.ui.question)
            page.vm.onPerson("c-1")
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(tom, page.ui.question?.connection)
        }

    @Test
    fun `it waits for a share that did not go through`() =
        runTest {
            val page = Page(moment = wordsMoment(MomentSharing.ONLY_ME))
            page.connections.links = listOf(SoulLink("s-tom", "Tommy", "c-2"))
            page.server.change(page.id) { it.withPeople(listOf(tommy)) }
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            page.vm.onAdded(page.id, listOf("s-tom"))
            advanceUntilIdle()
            assertEquals(ShareNotice.Refused, page.ui.notice)
            assertNull(page.ui.question)
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(tom, page.ui.question?.connection)
        }

    @Test
    fun `a moment deleted meanwhile closes the page`() =
        runTest {
            val page = noted()
            page.server.moments.clear()
            assertEquals(listOf<KeptEffect>(KeptEffect.Gone), page.ends(this) { page.vm.onShowToo(page.ui.question!!) })
            assertTrue(page.server.audiences.isEmpty())
        }

    @Test
    fun `connections that cannot be read are said under the question`() =
        runTest {
            val page = noted()
            page.connections.readsFail = true
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertTrue(page.ui.hasQuestionProblem)
            assertEquals(1, page.ui.failures.share)
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { page.vm.onDone() })
        }

    /** Léa was shown it from the bar, Tom was refused, then another device put the moment back to Only me. */
    private fun TestScope.backAtMeWithTomRefused(): Page {
        val page = open(Page(moment = wordsMoment(MomentSharing.ONLY_ME)))
        page.connections.links = listOf(SoulLink("s-tom", "Tommy", "c-2"))
        page.vm.onPerson("c-1")
        page.vm.onShow()
        advanceUntilIdle()
        page.server.change(page.id) { it.withPeople(listOf(tommy)) }
        page.vm.onPeople(page.id, listOf(tommy))
        page.vm.onAdded(page.id, listOf("s-tom"))
        advanceUntilIdle()
        page.server.audienceFaults += Fault.Refused("rate_limited")
        page.vm.onShowToo(page.ui.question!!)
        advanceUntilIdle()
        page.server.change(page.id) { it.withSharing(MomentSharing.ONLY_ME) }
        repeat(2) { page.vm.onResumed() }
        advanceUntilIdle()
        assertTrue(page.ui.showsBar)
        assertEquals(listOf("c-1"), page.ui.choice.pick.connectionIds)
        assertEquals(ShareNotice.NotAdded(AddedPerson("s-tom", "c-2", "Tom")), page.ui.notice)
        return page
    }

    @Test
    fun `the bar shows it to who it names, though someone else is still to be shown it`() =
        runTest {
            val page = backAtMeWithTomRefused()
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(people("c-1"), page.server.audiences.last())
            assertEquals(people("c-1"), page.stored.sharing)
            assertNull("given up: the bar's share came after", page.ui.notice)
        }

    @Test
    fun `Try again adds the person its line names, and not who the bar has picked`() =
        runTest {
            val page = backAtMeWithTomRefused()
            page.vm.onShowAgain((page.ui.notice as ShareNotice.NotAdded).person)
            advanceUntilIdle()
            assertEquals(people("c-2"), page.server.audiences.last())
        }

    @Test
    fun `a button drawn before the choice changed sends nothing`() =
        runTest {
            val page = open(Page(moment = wordsMoment(MomentSharing.ONLY_ME)))
            page.vm.onPerson("c-1")
            val drawn = page.ui.choice
            page.vm.onPerson("c-2")
            page.vm.onShow(drawn)
            advanceUntilIdle()
            assertTrue(page.server.audiences.isEmpty())
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(listOf(people("c-1", "c-2")), page.server.audiences)
        }

    @Test
    fun `a line drawn for someone else sends nothing`() =
        runTest {
            val page = backAtMeWithTomRefused()
            val sent = page.server.audiences.size
            page.vm.onShowAgain(AddedPerson("s-lea", "c-1", "Léa"))
            advanceUntilIdle()
            assertEquals(sent, page.server.audiences.size)
        }

    /** "Your moment is kept, for you only", over a row that names Tom. */
    @Test
    fun `what was said of an earlier share goes once someone is shown the moment, and holds no Done`() =
        runTest {
            val page = Page(moment = wordsMoment(MomentSharing.ONLY_ME))
            page.pendings.set(page.id, failed("c-1"))
            open(page, keptAtOnce = false)
            page.connections.connections = listOf(tom)
            page.connections.links = listOf(SoulLink("s-tom", "Tommy", "c-2"))
            page.server.audienceFaults += personGone
            page.vm.onShow()
            advanceUntilIdle()
            assertEquals(ShareNotice.StaysWithYou, page.ui.notice)
            page.server.change(page.id) { it.withPeople(listOf(tommy)) }
            page.vm.onPeople(page.id, listOf(tommy))
            page.vm.onAdded(page.id, listOf("s-tom"))
            advanceUntilIdle()
            val gate = CompletableDeferred<Unit>()
            page.server.audienceGate = gate
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            page.vm.onDone()
            assertEquals(listOf<KeptEffect>(KeptEffect.Done), page.ends(this) { gate.complete(Unit) })
            assertEquals(people("c-2"), page.ui.seenBy)
            assertNull(page.ui.notice)
        }

    @Test
    fun `a Show that could not read the moment says so, though the network is back at once`() =
        runTest {
            val page = noted()
            val gate = CompletableDeferred<Unit>()
            page.server.readGate = gate
            page.server.failingReads = 1
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            page.vm.onDone()
            assertTrue("a Done that waited stays, to be read", page.ends(this) { gate.complete(Unit) }.isEmpty())
            assertEquals(ShareNotice.Unchecked, page.ui.notice)
            assertTrue(page.ui.isNoticeSettled)
            assertEquals(1, page.ui.holds)
            assertTrue(page.server.audiences.isEmpty())
            page.vm.onCheckAgain()
            advanceUntilIdle()
            assertNull(page.ui.notice)
            assertEquals("asked again", tom, page.ui.question?.connection)
        }

    /** The other half of it: what was saved from here is still known, so the question stays and says that it did not work. */
    @Test
    fun `a Show that could not read a moment shared from here keeps the question, with its error`() =
        runTest {
            val page = open(Page(moment = wordsMoment(MomentSharing.ONLY_ME)))
            page.connections.links = listOf(SoulLink("s-tom", "Tommy", "c-2"))
            page.vm.onPerson("c-1")
            // The save is what is known of it, and no read has come after it.
            page.server.readsFail = true
            page.vm.onShow()
            advanceUntilIdle()
            page.server.change(page.id) { it.withPeople(listOf(tommy)) }
            page.vm.onPeople(page.id, listOf(tommy))
            page.vm.onAdded(page.id, listOf("s-tom"))
            advanceUntilIdle()
            assertEquals(withLea, page.ui.seenBy)
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertEquals(tom, page.ui.question?.connection)
            assertTrue(page.ui.hasQuestionProblem)
            assertNull(page.ui.notice)
            assertEquals(1, page.server.audiences.size)
        }

    @Test
    fun `what went wrong for one person is not said under the question about the next`() =
        runTest {
            val page =
                Page(moment = wordsMoment(withLea), connections = FakeConnectionsService(listOf(lea, tom, connection("c-3", "Inès"))))
            open(page, keptAtOnce = false)
            page.connections.links = listOf(SoulLink("s-tom", "Tommy", "c-2"), SoulLink("s-ines", "Inès", "c-3"))
            val ines = SoulRef("s-ines", "Inès")
            page.server.change(page.id) { it.withPeople(listOf(tommy, ines)) }
            page.vm.onPeople(page.id, listOf(tommy, ines))
            page.vm.onAdded(page.id, listOf("s-tom", "s-ines"))
            advanceUntilIdle()
            page.connections.readsFail = true
            page.vm.onShowToo(page.ui.question!!)
            advanceUntilIdle()
            assertTrue(page.ui.hasQuestionProblem)
            page.server.change(page.id) { it.withPeople(listOf(ines)) }
            page.vm.onPeople(page.id, listOf(ines))
            advanceUntilIdle()
            assertEquals("s-ines", page.ui.question?.soulId)
            assertFalse(page.ui.hasQuestionProblem)
        }

    @Test
    fun `the bar's share answered after the sign-out leaves nobody's name behind`() =
        runTest {
            val page = open()
            val gate = CompletableDeferred<Unit>()
            page.server.audienceGate = gate
            page.server.audienceFaults += refused
            page.vm.onPerson("c-1")
            page.vm.onPhotoAnswer(false)
            page.vm.onShow()
            advanceUntilIdle()
            page.pendings.clearAll()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, page.server.audiences.size)
            assertNull(page.pendings.get(page.id))
        }

    @Test
    fun `the Path hears once of someone shown the moment, answered or not`() =
        runTest {
            for (fault in listOf(null, Fault.LostAnswer)) {
                val page = noted()
                val seen = mutableListOf<PathChange>()
                backgroundScope.launch { page.pathChanges.changes.collect { seen += it } }
                runCurrent()
                page.server.audienceFaults += fault
                page.vm.onShowToo(page.ui.question!!)
                advanceUntilIdle()
                // The collector is in the background, which advanceUntilIdle does not wait for.
                runCurrent()
                assertEquals("$fault", listOf<PathChange>(PathChange.Audience(page.id)), seen)
            }
        }
}
