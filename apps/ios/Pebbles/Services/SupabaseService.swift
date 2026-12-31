import AuthenticationServices
import Foundation
import Supabase
import Observation
import os

/// Wraps the Supabase client and exposes auth state via the SwiftUI environment.
/// Views pull this out with `@Environment(SupabaseService.self)` and read `session`
/// to decide what to render. Actions (`signIn`, `signUp`, `signOut`) are called from
/// the views that drive them (AuthView, ProfileView).
///
/// The client initializer performs no network I/O, so creating this during app
/// launch is safe on the main thread.
@Observable
@MainActor
final class SupabaseService {
    let client: SupabaseClient

    /// The current Supabase session, or nil when signed out.
    /// Updated exclusively by the `authStateChanges` stream inside `start()`.
    ///
    /// Its access token may have expired: a cold start offline has no way to
    /// renew it, and that is still signed in. A request renews it on its way out
    /// (`client.auth.session`). Nil means there is no session on this device,
    /// which is what lets `RootView` purge the account's local data.
    var session: Session?

    /// True until the first `authStateChanges` event resolves the persisted session.
    /// `RootView` renders `Color.clear` while this is true so the user never sees
    /// AuthView flash before the tab bar.
    var isInitializing: Bool = true

    private let logger = Logger(subsystem: "app.pbbls.ios", category: "auth")

    /// The arguments are for tests: the app keeps the Keychain and the shared session.
    init(
        authStorage: any AuthLocalStorage = AuthClient.Configuration.defaultLocalStorage,
        urlSession: URLSession = .shared
    ) {
        self.client = SupabaseClient(
            supabaseURL: AppEnvironment.supabaseURL,
            supabaseKey: AppEnvironment.supabaseAnonKey,
            options: SupabaseClientOptions(
                // The stored session comes first, expired or not. By default the
                // SDK renews it first and reports nil when that fails, which
                // offline reads as a sign-out.
                auth: .init(storage: authStorage, emitLocalSessionAsInitialSession: true),
                global: .init(session: urlSession)
            )
        )
    }

    /// Subscribes to Supabase's auth state stream and keeps `session` +
    /// `isInitializing` in sync for the lifetime of the app.
    ///
    /// This function never returns under normal operation. Call it exactly
    /// once from `RootView.task { }`.
    ///
    /// CRITICAL: do not `await` any Supabase SDK call from inside this
    /// loop. The SDK holds an internal lock while delivering events, and
    /// awaiting a Supabase call from inside the callback deadlocks the
    /// client. Mutate state synchronously only.
    func start() async {
        for await (_, session) in client.auth.authStateChanges {
            self.session = session
            self.isInitializing = false
        }
        logger.error("authStateChanges stream ended unexpectedly")
    }

    /// Sign in with email + password. On success, the `.signedIn` event flows
    /// through `authStateChanges` and `session` becomes non-nil.
    func signIn(email: String, password: String) async throws {
        do {
            try await client.auth.signIn(email: email, password: password)
        } catch {
            logger.error("signIn failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
    }

    /// Sign up with email + password. Every consent act (terms, privacy, the
    /// Art. 9 health-data consent and the 16+ attestation) travels in
    /// `auth.users.raw_user_meta_data`, versioned and stamped with one
    /// whole-second instant; `handle_new_user` writes them to `profiles` and
    /// the `user_consents` ledger. `signup_surface: "ios"` must be in the
    /// payload, or the trigger stamps the rows `web_register` (`ConsentMetadata`).
    func signUp(email: String, password: String) async throws {
        let metadata = ConsentMetadata.signup(now: Date()).mapValues { AnyJSON.string($0) }
        do {
            try await client.auth.signUp(
                email: email,
                password: password,
                data: metadata
            )
        } catch {
            logger.error("signUp failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
    }

    /// Sign in with Apple via the native authorization sheet.
    ///
    /// On the user's first authorization, Apple returns their `fullName` —
    /// we use it to overwrite the trigger-seeded `'Pebbler'` display name.
    /// Subsequent sign-ins return no name, so the patch is a no-op.
    func signInWithApple() async throws {
        do {
            let result = try await AppleSignInService.authorize()
            try await client.auth.signInWithIdToken(
                credentials: .init(
                    provider: .apple,
                    idToken: result.idToken,
                    nonce: result.rawNonce
                )
            )
            if let name = formatted(result.fullName) {
                await patchDisplayNameIfDefault(to: name)
            }
        } catch AppleSignInService.Failure.canceled {
            // User dismissed the sheet — silent.
        } catch {
            logger.error("signInWithApple failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
    }

    /// Sign in with Google via Supabase's hosted OAuth flow.
    ///
    /// Uses `ASWebAuthenticationSession` under the hood (in-app Safari sheet
    /// that intercepts the `pebbles://auth-callback` redirect without ever
    /// leaving the app). This reuses the Google web OAuth client already
    /// configured in the Supabase dashboard, so no native Google iOS SDK
    /// is needed.
    ///
    /// We use the OAuth flow instead of `signInWithIdToken` because the
    /// available native Google SDK (GoogleSignIn-iOS 7.1) injects a nonce
    /// via AppAuth that it never exposes — Supabase rejects the exchange
    /// because the id_token's nonce claim has no matching parameter.
    func signInWithGoogle() async throws {
        do {
            let session = try await client.auth.signInWithOAuth(
                provider: .google,
                redirectTo: URL(string: "pebbles://auth-callback")
            )
            if let name = nameFromUserMetadata(session.user.userMetadata) {
                await patchDisplayNameIfDefault(to: name)
            }
        } catch let error as ASWebAuthenticationSessionError
                where error.code == .canceledLogin {
            // User dismissed the sheet — silent.
        } catch {
            logger.error("signInWithGoogle failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
    }

    // MARK: - Recent sign-in (#976, #977)

    /// Signs in again as the current user with their password, refreshing the
    /// `amr` stamp. The email is fixed from the session, so this can only ever
    /// re-issue a session for the same person. A wrong password throws GoTrue's
    /// `invalid_credentials` (see `RecentAuth.isWrongPassword`).
    func reauthenticate(password: String) async throws {
        guard let email = session?.user.email else { throw AuthError.sessionMissing }
        try await signIn(email: email, password: password)
    }

    /// Re-runs Google OAuth, steered to the same account. Throws
    /// `CancellationError` when the person closes the sheet, and
    /// `ReauthAccountMismatchError` (after signing that session out) when
    /// Google came back as someone else: the SDK has already switched to it.
    func reauthenticateWithGoogle() async throws {
        guard let before = session?.user else { throw AuthError.sessionMissing }
        let returned: Session
        do {
            returned = try await client.auth.signInWithOAuth(
                provider: .google,
                redirectTo: URL(string: "pebbles://auth-callback"),
                queryParams: [("login_hint", before.email), ("prompt", "select_account")]
            )
        } catch let error as ASWebAuthenticationSessionError where error.code == .canceledLogin {
            throw CancellationError()
        } catch {
            logger.error("reauthenticateWithGoogle failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
        try await requireSameUser(returned.user.id, as: before.id)
    }

    /// Re-runs Sign in with Apple. Same cancel and mismatch contract as
    /// `reauthenticateWithGoogle`. Apple answers with the device's Apple ID,
    /// so an account created under another Apple ID ends in a mismatch.
    /// Returns Apple's authorization code, which account deletion forwards.
    @discardableResult
    func reauthenticateWithApple() async throws -> String? {
        guard let before = session?.user else { throw AuthError.sessionMissing }
        let returned: Session
        let result: AppleSignInResult
        do {
            result = try await AppleSignInService.authorize()
            returned = try await client.auth.signInWithIdToken(
                credentials: .init(provider: .apple, idToken: result.idToken, nonce: result.rawNonce)
            )
        } catch AppleSignInService.Failure.canceled {
            throw CancellationError()
        } catch {
            logger.error("reauthenticateWithApple failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
        try await requireSameUser(returned.user.id, as: before.id)
        return result.authorizationCode
    }

    /// A fresh Sign in with Apple authorization code for account deletion
    /// (#1456), without touching the session: the server exchanges it and
    /// revokes the app's Apple grant. Throws `CancellationError` when the
    /// person closes the sheet.
    func appleAuthorizationCodeForDeletion() async throws -> String? {
        do {
            return try await AppleSignInService.authorize().authorizationCode
        } catch AppleSignInService.Failure.canceled {
            throw CancellationError()
        } catch {
            logger.error("apple authorization for deletion failed: \(error.localizedDescription, privacy: .private)")
            throw error
        }
    }

    private func requireSameUser(_ returned: UUID, as expected: UUID) async throws {
        guard returned != expected else { return }
        logger.error("re-auth came back as a different user; signing out")
        await signOut()
        throw ReauthAccountMismatchError()
    }

    private func formatted(_ name: PersonNameComponents?) -> String? {
        guard let name else { return nil }
        let formatter = PersonNameComponentsFormatter()
        formatter.style = .default
        let formatted = formatter.string(from: name).trimmingCharacters(in: .whitespaces)
        return formatted.isEmpty ? nil : formatted
    }

    private func nameFromUserMetadata(_ metadata: [String: AnyJSON]) -> String? {
        // OIDC `name` claim is preferred; `full_name` is a Supabase
        // alias some providers populate. Either is fine.
        for key in ["full_name", "name"] {
            if case let .string(value) = metadata[key],
               !value.isEmpty {
                return value
            }
        }
        return nil
    }

    /// Replaces `profiles.display_name` with `name` only if the row is
    /// still the trigger default (`'Pebbler'`). Idempotent — safe to call
    /// on every OAuth sign-in.
    private func patchDisplayNameIfDefault(to name: String) async {
        guard let userId = session?.user.id else { return }
        do {
            struct ProfileRow: Decodable { let display_name: String }
            let current: ProfileRow = try await client
                .from("profiles")
                .select("display_name")
                .eq("user_id", value: userId)
                .single()
                .execute()
                .value
            guard current.display_name == "Pebbler" else { return }
            try await client
                .from("profiles")
                .update(["display_name": name])
                .eq("user_id", value: userId)
                .execute()
        } catch {
            logger.error("patchDisplayName failed: \(error.localizedDescription, privacy: .private)")
        }
    }

    /// Sign out. Failures are logged but never surfaced as alerts — the local
    /// token is wiped regardless and the stream will emit `.signedOut`.
    func signOut() async {
        do {
            try await client.auth.signOut()
        } catch {
            logger.error("signOut failed: \(error.localizedDescription, privacy: .private)")
        }
    }
}
