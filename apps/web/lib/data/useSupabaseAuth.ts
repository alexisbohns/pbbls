"use client"

import { useState, useEffect, useCallback, useRef } from "react"
import { FunctionsHttpError } from "@supabase/supabase-js"
import { createClient } from "@/lib/supabase/client"
import { withTimeout } from "@/lib/utils/with-timeout"
import { isSafeRelativePath } from "@/lib/utils/safe-relative-path"
import { signupConsentMetadata } from "@/lib/auth/signup-metadata"
import { isRecentSignIn, REAUTH_REQUIRED } from "@/lib/auth/recent-auth"
import { clearAllCompleteDrafts } from "@/lib/record/complete-draft-store"
import { clearAllLinkDeclines } from "@/lib/sharing/link-declines"
import { clearAchievementsCaches } from "@/lib/data/achievements-cache"
import { forgetStonePictures } from "@/lib/stones/pictures"

import type {
  Account,
  Profile,
  LoginInput,
  RegisterInput,
  UpdateProfileInput,
} from "@/lib/types"
import type { AuthContextValue } from "@/lib/data/auth-context"

let supabaseInstance: ReturnType<typeof createClient> | null = null

function getSupabase() {
  if (typeof window === "undefined") return null
  if (!supabaseInstance) supabaseInstance = createClient()
  return supabaseInstance
}

/**
 * Complete-flow autosaves (#1050), the links said no to (#1516) and the
 * achievements page's kept payload (#1308, private families) are per account; none outlives the session that
 * wrote it. Best-effort: storage can be unavailable, and that must never fail
 * a sign-out.
 */
function clearDeviceDrafts() {
  try {
    clearAllCompleteDrafts(window.localStorage)
  } catch (err) {
    console.warn("[auth] could not clear complete drafts", err)
  }
  try {
    clearAllLinkDeclines(window.localStorage)
  } catch (err) {
    console.warn("[auth] could not clear the declined links", err)
  }
  try {
    clearAchievementsCaches(window.localStorage)
  } catch (err) {
    console.warn("[auth] could not clear the achievements cache", err)
  }
}

/**
 * OAuth callback URL, optionally carrying a validated post-auth destination
 * (M49, design D12) and the Art. 9 consent act. A `next` that is not strictly
 * relative is dropped — the callback route re-validates on its side regardless.
 *
 * The consent rides the URL because no signup metadata survives an OAuth round
 * trip, and the callback route is server-side so the record survives whatever
 * the tab does next. It is not an attack surface: the parameter can only record
 * consent for whoever completes the code exchange, which is that person.
 */
function buildCallbackUrl(next?: string, consentVersion?: string): string {
  const base = `${window.location.origin}/auth/callback`
  const params = new URLSearchParams()
  if (isSafeRelativePath(next)) params.set("next", next)
  if (consentVersion) params.set("consent", consentVersion)
  const query = params.toString()
  return query ? `${base}?${query}` : base
}

export function useSupabaseAuth(): AuthContextValue {
  const [user, setUser] = useState<Account | null>(null)
  const [profile, setProfile] = useState<Profile | null>(null)
  // Always start as true on both server and client to avoid hydration mismatch.
  // The client-side effect sets it to false after session check.
  const [isLoading, setIsLoading] = useState(true)
  const [isProfileLoading, setIsProfileLoading] = useState(true)

  // Dev-only watchdog: warns if auth stays in loading state too long,
  // which indicates a hang (deadlock, network issue, missing callback).
  const isLoadingRef = useRef(true)
  useEffect(() => {
    isLoadingRef.current = isLoading
  }, [isLoading])
  useEffect(() => {
    if (process.env.NODE_ENV !== "development") return
    const id = setTimeout(() => {
      if (isLoadingRef.current) {
        console.warn(
          "[auth] still loading 5s after mount — possible deadlock or network hang. " +
          "Check: is onAuthStateChange firing? Is the Supabase URL reachable?",
        )
      }
    }, 5000)
    return () => clearTimeout(id)
  }, [])

  useEffect(() => {
    const supabase = getSupabase()
    if (!supabase) return

    let cancelled = false

    // onAuthStateChange is the primary driver of auth state.
    // It fires INITIAL_SESSION on mount (with current session from cookies)
    // and SIGNED_IN / SIGNED_OUT on auth changes.
    //
    // CRITICAL: This callback must be synchronous. The Supabase client holds
    // an internal lock during initialization and waits for async callbacks
    // to complete. If we await a database call here, the database call waits
    // for the lock → deadlock. Profile fetching is fire-and-forget.
    const {
      data: { subscription },
    } = supabase.auth.onAuthStateChange((event, session) => {
      if (cancelled) return

      if (event === "SIGNED_OUT" || !session?.user) {
        // However the session ended (an expired refresh, another tab), the
        // achievements page's kept payload must not outlive it (#1308, D16).
        // Synchronous localStorage only, so this callback stays deadlock-free.
        try {
          clearAchievementsCaches(window.localStorage)
        } catch (err) {
          console.warn("[auth] could not clear the achievements cache", err)
        }
        // The kept stones say how someone felt (#1887). Not awaited: this
        // callback must stay synchronous, and it touches no Supabase call.
        forgetStonePictures().catch((err) => console.warn("[auth] could not erase the stone pictures", err))
        setUser(null)
        setProfile(null)
        setIsLoading(false)
        setIsProfileLoading(false)
        return
      }

      // Linked auth providers drive the Settings Providers/Password sections.
      // Prefer the identities array; fall back to app_metadata.
      const providers =
        session.user.identities?.map((i) => i.provider) ??
        (session.user.app_metadata?.providers as string[] | undefined) ??
        (session.user.app_metadata?.provider
          ? [session.user.app_metadata.provider]
          : [])

      // Set auth state synchronously — unblocks rendering immediately
      setUser({
        id: session.user.id,
        email: session.user.email ?? "",
        created_at: session.user.created_at,
        providers,
      })
      setIsLoading(false)
      setIsProfileLoading(true)

      // Profile fetch is fire-and-forget — must NOT block this callback
      // or it deadlocks the Supabase client's internal auth lock.
      withTimeout(
        supabase
          .from("profiles")
          .select("*")
          .eq("user_id", session.user.id)
          .maybeSingle(),
        10000,
        "profile fetch",
      ).then(({ data }) => {
        if (!cancelled) setProfile(data as Profile | null)
      }).catch((err) => {
        console.warn("[auth] profile fetch failed:", (err as Error).message)
      }).finally(() => {
        if (!cancelled) setIsProfileLoading(false)
      })
    })

    return () => {
      cancelled = true
      subscription.unsubscribe()
    }
  }, [])

  const login = useCallback(async (input: LoginInput) => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { error } = await supabase.auth.signInWithPassword({
      email: input.email,
      password: input.password,
    })
    if (error) throw new Error(error.message)
  }, [])

  const register = useCallback(async (input: RegisterInput) => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { error } = await supabase.auth.signUp({
      email: input.email,
      password: input.password,
      options: {
        // handle_new_user turns each timestamp + version pair into a
        // user_consents row (terms, privacy, health_data, age_assurance). The
        // shape is pinned in signup-metadata.test.ts against the trigger and
        // Android's payload.
        data: signupConsentMetadata(input, new Date()),
      },
    })
    if (error) throw new Error(error.message)
  }, [])

  const signInWithApple = useCallback(async (next?: string, consentVersion?: string) => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { error } = await supabase.auth.signInWithOAuth({
      provider: "apple",
      options: { redirectTo: buildCallbackUrl(next, consentVersion) },
    })
    if (error) throw new Error(error.message)
  }, [])

  const signInWithGoogle = useCallback(async (next?: string, consentVersion?: string) => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { error } = await supabase.auth.signInWithOAuth({
      provider: "google",
      options: { redirectTo: buildCallbackUrl(next, consentVersion) },
    })
    if (error) throw new Error(error.message)
  }, [])

  const logout = useCallback(async () => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { error } = await supabase.auth.signOut()
    if (error) throw new Error(error.message)
    clearDeviceDrafts()
  }, [])

  const deleteAccount = useCallback(async () => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { data, error } = await withTimeout(
      supabase.functions.invoke<{ ok?: boolean; error?: string }>("delete-account"),
      30000,
      "account deletion",
    )
    // A sign-in older than the window is a 428 (#976), not a failure: the
    // caller re-authenticates and retries. invoke() hides the body of a
    // non-2xx behind `error.context`, so the status is the signal.
    if (error instanceof FunctionsHttpError && error.context instanceof Response && error.context.status === 428) {
      throw new Error(REAUTH_REQUIRED)
    }
    if (error || !data?.ok) {
      console.error("[auth] delete-account failed:", error ?? data?.error)
      throw new Error(data?.error ?? error?.message ?? "delete-account failed")
    }
    // The server side is fully gone (purge + storage + auth user); only the
    // local session remains. A global sign-out would round-trip to a revoke
    // endpoint that no longer knows the user, so clear locally.
    await supabase.auth.signOut({ scope: "local" })
    clearDeviceDrafts()
  }, [])

  const setHandle = useCallback(
    async (handle: string | null): Promise<string | null> => {
      const supabase = getSupabase()
      if (!supabase) throw new Error("Supabase client not available")
      // The RPC raises with a stable code (invalid_handle / handle_taken /
      // handle_reserved) that the settings UI maps to inline copy.
      const { data, error } = await withTimeout(
        supabase.rpc("set_handle", { p_handle: handle ?? undefined }),
        10000,
        "set handle",
      )
      if (error) throw new Error(error.message)
      const stored = (data as string | null) ?? null
      // Mirror the server-side invariant locally: releasing the handle also
      // dropped public_profile in the same statement.
      setProfile((prev) =>
        prev
          ? {
              ...prev,
              handle: stored,
              public_profile: stored === null ? false : prev.public_profile,
            }
          : prev,
      )
      return stored
    },
    [],
  )

  const updatePassword = useCallback(async (password: string) => {
    const supabase = getSupabase()
    if (!supabase) throw new Error("Supabase client not available")
    const { error } = await supabase.auth.updateUser({ password })
    // `secure_password_change` (#977) refuses a session older than a day.
    // Same remedy as the server check, so the same code.
    if (error?.code === "reauthentication_needed") throw new Error(REAUTH_REQUIRED)
    if (error) throw new Error(error.message)
  }, [])

  const isSignInRecent = useCallback(async (): Promise<boolean> => {
    const supabase = getSupabase()
    if (!supabase) return false
    const {
      data: { session },
    } = await supabase.auth.getSession()
    return isRecentSignIn(session?.access_token)
  }, [])

  const reauthenticate = useCallback(
    async (password: string) => {
      const supabase = getSupabase()
      if (!supabase) throw new Error("Supabase client not available")
      if (!user?.email) throw new Error("Not authenticated")
      // The email is fixed from the session, so this can only ever re-issue a
      // session for the same person, with a fresh `amr` stamp.
      const { error } = await supabase.auth.signInWithPassword({ email: user.email, password })
      if (error) throw new Error(error.code === "invalid_credentials" ? "invalid_credentials" : error.message)
    },
    [user],
  )

  const reauthenticateWithProvider = useCallback(
    async (provider: "google" | "apple", next: string) => {
      const supabase = getSupabase()
      if (!supabase) throw new Error("Supabase client not available")
      // Steer Google to the same account. A different account is caught on
      // return by comparing user ids against the pending-reauth stash.
      const queryParams: Record<string, string> | undefined =
        provider === "google"
          ? { prompt: "select_account", ...(user?.email ? { login_hint: user.email } : {}) }
          : undefined
      const { error } = await supabase.auth.signInWithOAuth({
        provider,
        options: { redirectTo: buildCallbackUrl(next), queryParams },
      })
      if (error) throw new Error(error.message)
    },
    [user],
  )

  const updateProfile = useCallback(
    async (input: UpdateProfileInput): Promise<Profile> => {
      const supabase = getSupabase()
      if (!supabase) throw new Error("Supabase client not available")
      if (!user) throw new Error("Not authenticated")

      const { data, error } = await withTimeout(
        supabase
          .from("profiles")
          .update(input)
          .eq("user_id", user.id)
          .select()
          .maybeSingle(),
        10000,
        "profile update",
      )
      if (error) throw new Error(error.message)

      let updated: Profile
      if (data) {
        updated = data as Profile
      } else {
        // Profile row does not exist — create it with the provided fields
        const { data: inserted, error: insertError } = await withTimeout(
          supabase
            .from("profiles")
            .insert({ user_id: user.id, display_name: "Pebbler", ...input })
            .select()
            .single(),
          10000,
          "profile insert",
        )
        if (insertError) throw new Error(insertError.message)
        updated = inserted as Profile
      }

      setProfile(updated)
      return updated
    },
    [user],
  )

  return {
    user,
    profile,
    isAuthenticated: user !== null,
    isLoading,
    isProfileLoading,
    login,
    register,
    signInWithApple,
    signInWithGoogle,
    logout,
    updateProfile,
    setHandle,
    updatePassword,
    deleteAccount,
    isSignInRecent,
    reauthenticate,
    reauthenticateWithProvider,
  }
}
