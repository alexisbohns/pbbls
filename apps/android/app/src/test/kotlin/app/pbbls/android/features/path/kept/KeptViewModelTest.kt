package app.pbbls.android.features.path.kept

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures.momentDetail
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.noSnapRatios
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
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
        adds: AddedPerson? = null,
    ) = PendingShare(
        SharingChoiceState(
            connections = listOf(lea, tom),
            pick = Pick(MomentAudience.PEOPLE, ids.toList()),
            isUnchecked = isUnchecked,
        ),
        adds,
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
        val profiles = FakeProfileService().apply { usualPhotoAnswer = false }
        val vm =
            KeptViewModel(
                savedState = handle,
                moments = server,
                writes = server,
                supabase = FakeSupabaseService(session = testSession("user-1")),
                audiences = audiences,
                pendingShares = pendings,
                peopleWrites = PeopleWrites(),
                pathChanges = PathChanges(),
                achievements = achievements,
                haptics = HapticsPreference(inMemorySettings()),
                snapAspect = noSnapRatios(CoroutineScope(mainDispatcherRule.dispatcher)),
                sharing = SharingChoiceFactory(connections, profiles, server, audiences),
                voices = voices.controllers,
                machines = voices.machines,
            )
        val ui get() = vm.uiState.value as KeptUiState.Content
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
            assertFalse(page.ui.asksToLeave)
            assertTrue(page.ends(this) { page.vm.onDone() }.isEmpty())
            assertTrue(page.ui.asksToLeave)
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
            assertTrue(page.ui.asksToLeave)
            assertTrue(page.ends(this) { page.vm.onKeepEditing() }.isEmpty())
            assertFalse(page.ui.asksToLeave)
            assertEquals("La Seine", page.ui.fields.name)
            assertNotNull("Retry is still there", page.ui.fieldsErrorRes)
            // A door and Show wait as before: only a way out asks.
            page.vm.onPerson("c-1")
            for (way in listOf<(KeptViewModel) -> Unit>({ it.onDoor(KeptDoor.PEBBLE) }, { it.onSharingRow() }, { it.onShow() })) {
                assertTrue(page.ends(this) { way(page.vm) }.isEmpty())
                assertFalse(page.ui.asksToLeave)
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
            assertTrue(page.ui.asksToLeave)
            page.vm.onAppStopped()
            advanceUntilIdle()
            assertFalse(page.ui.asksToLeave)
            assertEquals("La Seine", page.stored.name)

            page.server.faults += Fault.NeverArrived
            page.vm.onNameChange("La Seine, le soir")
            page.vm.onDone()
            advanceUntilIdle()
            assertFalse(page.ui.asksToLeave)
        }

    @Test
    fun `a lost save is sent again even when the text is set back, and never said to be saved`() =
        runTest {
            val page = open()
            page.server.faults += Fault.LostAnswer
            page.vm.onNameChange("La Seine")
            page.vm.onFieldLeft()
            advanceUntilIdle()
            assertNotNull(page.ui.fieldsErrorRes)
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
            page.server.change(page.id) { it.withSharing(people("c-2")) }
            page.server.readsFail = true
            page.pendings.set(page.id, failed("c-1", isUnchecked = true, adds = AddedPerson("c-1", "Léa")))
            open(page, keptAtOnce = false)
            page.server.readsFail = false
            page.vm.retry()
            advanceUntilIdle()
            assertEquals(ShareNotice.NotAdded("Léa"), page.ui.notice)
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
            page.server.change(page.id) { it.withSharing(people("c-2")) }
            page.pendings.set(page.id, failed("c-1", adds = AddedPerson("c-1", "Léa")))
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
            assertEquals(KeptUiState.Loading, page.vm.uiState.value)
            advanceUntilIdle()
            assertEquals("La Seine", page.ui.fields.name)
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
}
