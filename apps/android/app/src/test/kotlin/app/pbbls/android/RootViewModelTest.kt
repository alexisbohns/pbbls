package app.pbbls.android

import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import app.pbbls.android.core.data.AchievementMomentCard
import app.pbbls.android.core.data.AchievementNotificationService
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.ProfileRow
import app.pbbls.android.features.path.sharing.PendingShare
import app.pbbls.android.features.path.sharing.PendingShares
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.testing.FakeClothPictureStore
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.FakeCompleteSnapshotStore
import app.pbbls.android.testing.FakeLinkDeclines
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeStonePictureStore
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeWrapDiskCache
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.inMemorySettings
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.OffsetDateTime

/**
 * `RootViewModel`'s session→destination transitions and the parked-invite
 * lifecycle it takes over from `ConnectionsService.pendingInviteToken` (#852,
 * design §5, D8).
 *
 * Two tests pin behaviour the old parked-token field got subtly right: a
 * REAL sign-out drops a pending invite (it belonged to the session that just
 * ended), but a token parked by a cold-start App Link BEFORE auth ever
 * resolves must survive — `hasHadSession` is what tells the two apart, and
 * both read as `userId == null` otherwise (D12).
 */
class RootViewModelTest {
    @get:Rule
    val rule = MainDispatcherRule()

    /** A fresh, isolated [KarmaNotificationService] — RootViewModel's karma flash is not under test here. */
    private fun karma() = KarmaNotificationService(CoroutineScope(rule.dispatcher))

    /** A fresh, isolated [AchievementNotificationService] — a plain constructible class, no fake needed. */
    private fun achievements() = AchievementNotificationService()

    /** Pebbles' haptics switch on an in-memory store — the overlays' buzz is not under test here. */
    private fun haptics() = HapticsPreference(inMemorySettings())

    private fun card(slug: String) = AchievementMomentCard(slug = slug, record = null, karmaGranted = 0)

    private fun session(userId: String) =
        UserSession(
            accessToken = "token",
            refreshToken = "refresh",
            expiresIn = 3600,
            tokenType = "bearer",
            user = UserInfo(id = userId, aud = "authenticated"),
        )

    @Test
    fun `a resolved null session asks for the Welcome stack`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val vm =
                RootViewModel(
                    supabase,
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertEquals(RootDestination.SignedOut, vm.uiState.value.destination)
        }

    @Test
    fun `a resolved session asks for the Path stack`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val vm =
                RootViewModel(
                    supabase,
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()

            assertEquals(RootDestination.SignedIn, vm.uiState.value.destination)
        }

    @Test
    fun `a resolved session publishes its user id, cleared on sign-out`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val vm =
                RootViewModel(
                    supabase,
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()
            assertEquals("u1", vm.uiState.value.userId)

            vm.onSignOut()
            advanceUntilIdle()

            assertEquals(1, supabase.signOutCount)
        }

    @Test
    fun `signing out drops every completion autosave`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val completeSnapshots = FakeCompleteSnapshotStore()
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                completeSnapshots,
                FakeWrapDiskCache(),
                FakeStonePictures(),
                FakeStonePictureStore(),
                FakeClothPictures(),
                FakeClothPictureStore(),
                haptics(),
                PendingShares(),
                FakeLinkDeclines(),
                SavedStateHandle(),
            )

            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()
            assertEquals(0, completeSnapshots.clearAllCount)

            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertEquals(1, completeSnapshots.clearAllCount)
        }

    @Test
    fun `a cold start that resolves signed-out drops leftover autosaves`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val completeSnapshots = FakeCompleteSnapshotStore()
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                completeSnapshots,
                FakeWrapDiskCache(),
                FakeStonePictures(),
                FakeStonePictureStore(),
                FakeClothPictures(),
                FakeClothPictureStore(),
                haptics(),
                PendingShares(),
                FakeLinkDeclines(),
                SavedStateHandle(),
            )

            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertEquals(1, completeSnapshots.clearAllCount)
        }

    @Test
    fun `neither an unresolved nor a signed-in session touches the autosaves`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val completeSnapshots = FakeCompleteSnapshotStore()
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                completeSnapshots,
                FakeWrapDiskCache(),
                FakeStonePictures(),
                FakeStonePictureStore(),
                FakeClothPictures(),
                FakeClothPictureStore(),
                haptics(),
                PendingShares(),
                FakeLinkDeclines(),
                SavedStateHandle(),
            )

            advanceUntilIdle()
            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()

            assertEquals(0, completeSnapshots.clearAllCount)
        }

    @Test
    fun `an unresolved session asks for neither`() =
        runTest(rule.dispatcher) {
            val vm =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            advanceUntilIdle()

            assertEquals(RootDestination.Unresolved, vm.uiState.value.destination)
        }

    @Test
    fun `a pending invite survives a SavedStateHandle round trip`() =
        runTest(rule.dispatcher) {
            val handle = SavedStateHandle()
            val vm =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    handle,
                )

            vm.onInviteTokenReceived("tok-1")
            advanceUntilIdle()

            val restored =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    handle,
                )
            assertEquals("tok-1", restored.uiState.value.pendingInvite)
        }

    @Test
    fun `consuming the invite clears it so it cannot re-present`() =
        runTest(rule.dispatcher) {
            val vm =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )
            vm.onInviteTokenReceived("tok-1")
            advanceUntilIdle()

            vm.onInviteConsumed()
            advanceUntilIdle()

            assertNull(vm.uiState.value.pendingInvite)
        }

    @Test
    fun `signing out drops a pending invite from the old session`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val vm =
                RootViewModel(
                    supabase,
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )
            supabase.emitResolved(session = session(userId = "u1"))
            vm.onInviteTokenReceived("tok-1")
            advanceUntilIdle()

            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertNull(vm.uiState.value.pendingInvite)
        }

    @Test
    fun `a token parked before auth resolves is kept`() =
        runTest(rule.dispatcher) {
            // The cold-start App Link case (D12): the token arrives before there
            // has ever been a session, and must NOT be treated as a sign-out.
            val supabase = FakeSupabaseService()
            val vm =
                RootViewModel(
                    supabase,
                    FakeProfileService(),
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            vm.onInviteTokenReceived("tok-1")
            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertEquals("tok-1", vm.uiState.value.pendingInvite)
        }

    /**
     * `Snapshot.sendApplyNotifications()` is explicit after every direct
     * mutation of [achievementNotify] below — nothing drives the Recomposer's
     * frame clock in a JVM test, mirroring [FakeSupabaseService.emitResolved]
     * and `PathViewModelTest`'s `applyKarmaBalance` case.
     */
    @Test
    fun `a presented queue surfaces as a moment with the right position and total`() =
        runTest(rule.dispatcher) {
            val achievementNotify = achievements()
            val vm =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievementNotify,
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            achievementNotify.present(listOf(card("first-soul"), card("first-glyph")))
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            val moment = vm.uiState.value.achievementMoment
            assertEquals("first-soul", moment?.card?.slug)
            assertEquals(1, moment?.position)
            assertEquals(2, moment?.total)
            assertFalse(moment?.isLast ?: true)
        }

    @Test
    fun `advancing the achievement moment moves to the next card`() =
        runTest(rule.dispatcher) {
            val achievementNotify = achievements()
            val vm =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievementNotify,
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )
            achievementNotify.present(listOf(card("first-soul"), card("first-glyph")))
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            vm.onAchievementAdvanced()
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            val moment = vm.uiState.value.achievementMoment
            assertEquals("first-glyph", moment?.card?.slug)
            assertEquals(2, moment?.position)
            assertEquals(2, moment?.total)
            assertTrue(moment?.isLast ?: false)
        }

    @Test
    fun `dismissing the achievement moment clears it`() =
        runTest(rule.dispatcher) {
            val achievementNotify = achievements()
            val vm =
                RootViewModel(
                    FakeSupabaseService(),
                    FakeProfileService(),
                    karma(),
                    achievementNotify,
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )
            achievementNotify.present(listOf(card("first-soul"), card("first-glyph")))
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            vm.onAchievementDismissed()
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertNull(vm.uiState.value.achievementMoment)
        }

    @Test
    fun `a sign-in reads the profile's onboarding flag`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val profile =
                FakeProfileService(
                    profile =
                        ProfileRow(
                            displayName = "P",
                            createdAt = OffsetDateTime.parse("2026-01-01T00:00:00Z"),
                            onboardingCompleted = false,
                        ),
                )
            val vm =
                RootViewModel(
                    supabase,
                    profile,
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            assertNull(vm.uiState.value.onboardingCompleted)
            supabase.emitResolved(session = session(userId = "user-1"))
            advanceUntilIdle()
            assertEquals(false, vm.uiState.value.onboardingCompleted)
            assertEquals(1, profile.loadProfileCount)

            supabase.emitResolved(session = null)
            advanceUntilIdle()
            assertNull(vm.uiState.value.onboardingCompleted)
        }

    @Test
    fun `a failed profile read leaves the flag unknown, and finishing the flow sets it`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val profile = FakeProfileService().apply { failNext = java.io.IOException("offline") }
            val vm =
                RootViewModel(
                    supabase,
                    profile,
                    karma(),
                    achievements(),
                    FakeCompleteSnapshotStore(),
                    FakeWrapDiskCache(),
                    FakeStonePictures(),
                    FakeStonePictureStore(),
                    FakeClothPictures(),
                    FakeClothPictureStore(),
                    haptics(),
                    PendingShares(),
                    FakeLinkDeclines(),
                    SavedStateHandle(),
                )

            supabase.emitResolved(session = session(userId = "user-1"))
            advanceUntilIdle()
            assertNull(vm.uiState.value.onboardingCompleted)

            vm.onOnboardingCompleted()
            assertEquals(true, vm.uiState.value.onboardingCompleted)
        }

    @Test
    fun `signing out drops the Path's kept wraps`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val wraps = FakeWrapDiskCache()
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                FakeCompleteSnapshotStore(),
                wraps,
                FakeStonePictures(),
                FakeStonePictureStore(),
                FakeClothPictures(),
                FakeClothPictureStore(),
                haptics(),
                PendingShares(),
                FakeLinkDeclines(),
                SavedStateHandle(),
            )

            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()
            assertEquals(0, wraps.clearAllCount)

            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertEquals(1, wraps.clearAllCount)
        }

    @Test
    fun `signing out forgets every No to a link, and signing in does not`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val declines = FakeLinkDeclines().apply { decline("u1", "soul-1", "c-1") }
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                FakeCompleteSnapshotStore(),
                FakeWrapDiskCache(),
                FakeStonePictures(),
                FakeStonePictureStore(),
                FakeClothPictures(),
                FakeClothPictureStore(),
                haptics(),
                PendingShares(),
                declines,
                SavedStateHandle(),
            )

            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()
            assertTrue(declines.isDeclined("u1", "soul-1", "c-1"))

            supabase.emitResolved(session = null)
            advanceUntilIdle()
            assertTrue(declines.declined.isEmpty())
        }

    @Test
    fun `signing out forgets the stones' pictures before clearing the device's`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val stones = FakeStonePictures()
            val stoneStore = FakeStonePictureStore()
            // The clearing cancels only the writes begun before it: nothing may still be drawing for the old session.
            val clearingsAtForget = mutableListOf<Int>()
            stones.onForget = { clearingsAtForget += stoneStore.clearAllCount }
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                FakeCompleteSnapshotStore(),
                FakeWrapDiskCache(),
                stones,
                stoneStore,
                FakeClothPictures(),
                FakeClothPictureStore(),
                haptics(),
                PendingShares(),
                FakeLinkDeclines(),
                SavedStateHandle(),
            )

            supabase.emitResolved(session = session(userId = "u1"))
            advanceUntilIdle()
            assertEquals(emptyList<Int>(), clearingsAtForget)

            supabase.emitResolved(session = null)
            advanceUntilIdle()

            assertEquals(listOf(0), clearingsAtForget)
            assertEquals(1, stoneStore.clearAllCount)
        }

    /** How often the stones were cleared, once each of [users] was resolved in turn. Null is nobody. */
    private suspend fun TestScope.stoneClearings(vararg users: String?): List<Int> {
        val supabase = FakeSupabaseService()
        val stones = FakeStonePictures()
        val stoneStore = FakeStonePictureStore()
        var forgotten = 0
        stones.onForget = {
            assertEquals("the queue first, then the device", forgotten, stoneStore.clearAllCount)
            forgotten += 1
        }
        RootViewModel(
            supabase,
            FakeProfileService(),
            karma(),
            achievements(),
            FakeCompleteSnapshotStore(),
            FakeWrapDiskCache(),
            stones,
            stoneStore,
            FakeClothPictures(),
            FakeClothPictureStore(),
            haptics(),
            PendingShares(),
            FakeLinkDeclines(),
            SavedStateHandle(),
        )
        return users.map { user ->
            supabase.emitResolved(session = user?.let(::session))
            advanceUntilIdle()
            assertEquals(forgotten, stoneStore.clearAllCount)
            forgotten
        }
    }

    @Test
    fun `signing out forgets the cloth before clearing the device's, and a sign-in opens it again`() =
        runTest(rule.dispatcher) {
            val supabase = FakeSupabaseService()
            val cloth = FakeClothPictures()
            val clothStore = FakeClothPictureStore()
            val told = mutableListOf<String>()
            // The clearing cancels only the writes begun before it: nothing may still be drawing for the old session.
            cloth.onForget = { told += "forget after ${clothStore.clearAllCount} clearings" }
            cloth.onSessionStarted = { told += "session" }
            RootViewModel(
                supabase,
                FakeProfileService(),
                karma(),
                achievements(),
                FakeCompleteSnapshotStore(),
                FakeWrapDiskCache(),
                FakeStonePictures(),
                FakeStonePictureStore(),
                cloth,
                clothStore,
                haptics(),
                PendingShares(),
                FakeLinkDeclines(),
                SavedStateHandle(),
            )

            for (user in listOf("a", null, "b", "c")) {
                supabase.emitResolved(session = user?.let(::session))
                advanceUntilIdle()
            }

            assertEquals(
                listOf(
                    "session",
                    "forget after 0 clearings",
                    // Someone else: what was drawn since the sign-out goes before they see anything.
                    "forget after 1 clearings",
                    "session",
                    "forget after 2 clearings",
                    "session",
                ),
                told,
            )
            assertEquals(3, clothStore.clearAllCount)
        }

    @Test
    fun `someone else signing in clears the stones drawn since the sign-out`() =
        runTest(rule.dispatcher) {
            assertEquals(listOf(0, 1, 2), stoneClearings("a", null, "b"))
        }

    @Test
    fun `a session that goes from one person to another clears the stones`() =
        runTest(rule.dispatcher) {
            assertEquals(listOf(0, 1), stoneClearings("a", "b"))
        }

    @Test
    fun `the first sign-in clears nothing more than the signed-out launch did`() =
        runTest(rule.dispatcher) {
            assertEquals(listOf(1, 1), stoneClearings(null, "a"))
        }

    @Test
    fun `the same person coming back keeps their stones`() =
        runTest(rule.dispatcher) {
            assertEquals(listOf(0, 1, 1), stoneClearings("a", null, "a"))
        }

    /** Whether the share that failed is still held, once each of [users] was resolved in turn. Null is nobody. */
    private suspend fun TestScope.heldShares(vararg users: String?): List<Boolean> {
        val supabase = FakeSupabaseService()
        val shares = PendingShares()
        shares.set("m-1", PendingShare(SharingChoiceState()))
        RootViewModel(
            supabase,
            FakeProfileService(),
            karma(),
            achievements(),
            FakeCompleteSnapshotStore(),
            FakeWrapDiskCache(),
            FakeStonePictures(),
            FakeStonePictureStore(),
            FakeClothPictures(),
            FakeClothPictureStore(),
            haptics(),
            shares,
            FakeLinkDeclines(),
            SavedStateHandle(),
        )
        return users.map { user ->
            supabase.emitResolved(session = user?.let(::session))
            advanceUntilIdle()
            shares.get("m-1") != null
        }
    }

    @Test
    fun `signing out, or someone else signing in, forgets who a failed share was for`() =
        runTest(rule.dispatcher) {
            assertEquals(listOf(true, false), heldShares("a", null))
            assertEquals(listOf(true, false), heldShares("a", "b"))
        }
}
