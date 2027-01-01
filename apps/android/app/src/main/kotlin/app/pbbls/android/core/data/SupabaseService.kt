package app.pbbls.android.core.data

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.pbbls.android.core.model.LegalVersions
import app.pbbls.android.di.ApplicationScope
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Columns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The auth surface screens actually read (#848).
 *
 * `client` is deliberately NOT on this interface. Screens reach the database
 * through the other services; putting a `SupabaseClient` here would mean a fake
 * had to produce one, which needs real secrets — i.e. it would defeat the entire
 * extraction. The composition root (`MainActivity`) and the other services keep
 * the concrete [SupabaseService].
 */
interface SupabaseServicing {
    val session: UserSession?
    val isInitializing: Boolean

    suspend fun start()

    suspend fun signIn(
        email: String,
        password: String,
    )

    suspend fun signUp(
        email: String,
        password: String,
    )

    suspend fun signInWithGoogle()

    /**
     * Re-proves the password of the CURRENT user (#976): signs in again with the
     * session's own email, which re-issues a session with a fresh `amr` stamp.
     * Throws on a wrong password (supabase-kt's auth exception) or when the
     * session has no email.
     */
    suspend fun reauthenticate(password: String)

    /**
     * Re-runs Google OAuth for the current user and suspends until a session
     * with a fresh, NEWER `amr` stamp arrives. If it comes back as a different user,
     * that session is signed out and [ReauthAccountMismatchException] thrown.
     * Suspends until then — cancel the caller to abandon.
     */
    suspend fun reauthenticateWithGoogle()

    /**
     * [everywhere] revokes every refresh token the user holds (all devices),
     * not just this one. A local sign-out never throws; a global one rethrows,
     * because "your other devices are signed out" must not be claimed when the
     * server was never reached.
     */
    suspend fun signOut(everywhere: Boolean = false)
}

/**
 * Wraps the supabase-kt client and exposes auth state to Compose. Injected as
 * [SupabaseServicing] wherever a screen or ViewModel needs [session] to decide
 * what to render — `LocalSupabaseService` is gone (#852: it is not one of the
 * four permanent ambient CompositionLocals, `apps/android/CLAUDE.md`).
 * Actions (`signIn`, `signUp`, `signInWithGoogle`, `signOut`) are called from
 * the funnel that drives them. Ports
 * `apps/ios/Pebbles/Services/SupabaseService.swift`.
 *
 * The client is built by [app.pbbls.android.di.SupabaseModule] and injected, so
 * this class reaches no `BuildConfig` and a JVM test can construct it.
 */
@Singleton
class SupabaseService
    @Inject
    constructor(
        val client: SupabaseClient,
        // Scope for work that REACTS to a status change (never inline in the
        // collector — see start()).
        @ApplicationScope private val scope: CoroutineScope,
    ) : SupabaseServicing {
        /** The current Supabase session, or null when signed out. */
        override var session: UserSession? by mutableStateOf(null)
            private set

        /**
         * True until the first `sessionStatus` event resolves the persisted session.
         * `RootScreen` keeps showing the splash/Welcome while this is true so the
         * user never sees the auth screen flash before Path.
         */
        override var isInitializing: Boolean by mutableStateOf(true)
            private set

        /** Guards the OAuth display-name patch so it runs at most once per process. */
        private var didAttemptNamePatch = false

        /**
         * Collects supabase-kt's auth-status stream and keeps [session] +
         * [isInitializing] in sync for the lifetime of the app. Call exactly once
         * from `RootScreen`'s `LaunchedEffect`. Suspends forever under normal
         * operation.
         *
         * CRITICAL (ported verbatim from iOS): do NOT call back into supabase-kt
         * from inside this collector. The client holds an internal lock while
         * delivering status events; re-entering it from the callback deadlocks the
         * auth actor. Mutate state synchronously only — any network call reacting to
         * a status change is launched in a SEPARATE coroutine ([scope]), not inline.
         */
        override suspend fun start() {
            client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        session = status.session
                        isInitializing = false
                        // A brand-new session (OAuth/sign-in/sign-up) may carry a
                        // provider name claim; patch the trigger-seeded 'Pebbler'
                        // display name from it — in a separate coroutine, never inline.
                        if (status.isNew && !didAttemptNamePatch) {
                            val name = nameFromUserMetadata(status.session.user?.userMetadata)
                            if (name != null) {
                                didAttemptNamePatch = true
                                scope.launch { patchDisplayNameIfDefault(name) }
                            }
                        }
                    }

                    is SessionStatus.NotAuthenticated -> {
                        session = null
                        isInitializing = false
                    }

                    is SessionStatus.RefreshFailure -> {
                        // Keep the last-known session; auth will retry. Initialization
                        // is nonetheless resolved.
                        isInitializing = false
                    }

                    SessionStatus.Initializing -> {
                        isInitializing = true
                    }
                }
            }
            Log.e(TAG, "sessionStatus stream ended unexpectedly")
        }

        /** Sign in with email + password. Success flows back through [start]'s collector. */
        override suspend fun signIn(
            email: String,
            password: String,
        ) {
            try {
                client.auth.signInWith(Email) {
                    this.email = email
                    this.password = password
                }
            } catch (e: Exception) {
                logFailure(TAG, "signIn failed", e)
                throw e
            }
        }

        /**
         * Sign up with email + password. The four consent acts ticked on the form
         * ride `raw_user_meta_data`, where `handle_new_user` turns each into a
         * version-bound `user_consents` row (and still fills the two legacy
         * `profiles` timestamps). Metadata rather than a client RPC: with email
         * confirmation on there is no session yet to call one with.
         */
        override suspend fun signUp(
            email: String,
            password: String,
        ) {
            try {
                client.auth.signUpWith(Email) {
                    this.email = email
                    this.password = password
                    this.data = consentMetadata(signupInstant(Instant.now()))
                }
            } catch (e: Exception) {
                logFailure(TAG, "signUp failed", e)
                throw e
            }
        }

        /**
         * Sign in with Google via Supabase's hosted OAuth flow. supabase-kt opens a
         * Custom Tab that leaves the app and returns via the pebbles://auth-callback
         * deep link; the session lands asynchronously through [start]'s collector
         * (handled in `MainActivity.onNewIntent`). Mirrors the iOS reasoning
         * (`SupabaseService.swift`) — hosted web OAuth over the native SDK, no Google
         * Sign-In SDK in v1.
         */
        override suspend fun signInWithGoogle() {
            try {
                client.auth.signInWith(Google)
            } catch (e: Exception) {
                logFailure(TAG, "signInWithGoogle failed", e)
                throw e
            }
        }

        override suspend fun reauthenticate(password: String) {
            val email = session?.user?.email ?: error("reauthenticate: the session has no email")
            signIn(email, password)
        }

        /**
         * Collecting `sessionStatus` here is a second, short-lived collector,
         * not [start]'s. The no-re-entry rule is about calling supabase-kt from
         * INSIDE a collector; the sign-out below runs after `first` returned.
         *
         * It waits for a NEW sign-in (the newest `amr` stamp moved forward), not
         * merely a fresh token: `sessionStatus` replays the current session, and
         * after a server `reauth_required` that session can still look fresh to
         * this clock, which would return before the Custom Tab was ever used.
         */
        override suspend fun reauthenticateWithGoogle() {
            val before = session?.user ?: error("reauthenticateWithGoogle: not authenticated")
            val stampBefore = RecentAuth.newestStamp(session?.accessToken)
            try {
                client.auth.signInWith(Google) {
                    // Steer Google to the same account; a different one is caught below.
                    before.email?.let { queryParams["login_hint"] = it }
                    queryParams["prompt"] = "select_account"
                }
            } catch (e: Exception) {
                logFailure(TAG, "reauthenticateWithGoogle failed", e)
                throw e
            }
            val returned =
                client.auth.sessionStatus
                    .filterIsInstance<SessionStatus.Authenticated>()
                    .map { it.session }
                    .first { RecentAuth.isNewSignIn(it.accessToken, stampBefore) }
            if (returned.user?.id != before.id) {
                Log.e(TAG, "reauthenticateWithGoogle: came back as a different user")
                signOut()
                throw ReauthAccountMismatchException()
            }
        }

        /**
         * Sign out. A local sign-out's failures are logged but never surfaced —
         * the local token is wiped regardless and the collector emits
         * `NotAuthenticated`. A global one ([everywhere]) rethrows: the caller
         * must not report other devices signed out when the server never heard.
         */
        override suspend fun signOut(everywhere: Boolean) {
            try {
                client.auth.signOut(if (everywhere) SignOutScope.GLOBAL else SignOutScope.LOCAL)
            } catch (e: Exception) {
                logFailure(TAG, "signOut failed (everywhere=$everywhere)", e)
                if (everywhere) throw e
            }
        }

        private fun nameFromUserMetadata(metadata: JsonObject?): String? {
            if (metadata == null) return null
            // OIDC `name` claim is preferred; `full_name` is a Supabase alias some
            // providers populate. Either is fine.
            for (key in listOf("full_name", "name")) {
                val value = metadata[key]?.jsonPrimitive?.contentOrNull
                if (!value.isNullOrEmpty()) return value
            }
            return null
        }

        /**
         * Replaces `profiles.display_name` with [name] only if the row is still the
         * trigger default (`'Pebbler'`). Idempotent — safe to call on every new
         * OAuth session. Runs off the status collector (see [start]).
         */
        private suspend fun patchDisplayNameIfDefault(name: String) {
            val userId = session?.user?.id ?: return
            try {
                val row =
                    client
                        .from("profiles")
                        .select(Columns.list("display_name")) {
                            filter { eq("user_id", userId) }
                        }.decodeSingleOrNull<JsonObject>()
                val current = row?.get("display_name")?.jsonPrimitive?.contentOrNull
                if (current != "Pebbler") return
                client
                    .from("profiles")
                    .update(buildJsonObject { put("display_name", name) }) {
                        filter { eq("user_id", userId) }
                    }
            } catch (e: Exception) {
                logFailure(TAG, "patchDisplayName failed", e)
            }
        }

        companion object {
            private const val TAG = "auth"

            /**
             * The sign-up metadata `handle_new_user` reads. Every act is stamped
             * with the one sign-up instant; terms cite the Terms version and the
             * other three the privacy policy's (`LegalVersions`).
             * `signup_surface` is load-bearing: without it the trigger stamps the
             * rows `web_register`. Pure, so `ConsentMetadataTest` pins its shape.
             */
            fun consentMetadata(nowIso: String): JsonObject =
                buildJsonObject {
                    put("terms_accepted_at", nowIso)
                    put("terms_version", LegalVersions.TERMS)
                    put("privacy_accepted_at", nowIso)
                    put("privacy_version", LegalVersions.PRIVACY)
                    put("health_data_consent_at", nowIso)
                    put("health_data_consent_version", LegalVersions.PRIVACY)
                    put("age_attested_at", nowIso)
                    put("age_attestation_version", LegalVersions.PRIVACY)
                    put("signup_surface", "android")
                }

            /** Whole seconds: the narrowest precision every reader of a cross-surface timestamp accepts. */
            fun signupInstant(now: Instant): String = now.truncatedTo(ChronoUnit.SECONDS).toString()
        }
    }
