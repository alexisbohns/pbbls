package app.pbbls.android.core.model

/**
 * Ids the Complete flow can verify synchronously from `ReferenceDataService`
 * when it restores an autosave. Collections are user-owned and
 * deletable, so an autosave can outlive them. People are not here: a list may be older than someone just
 * created, and only the server's refusal proves them gone. Domains are reference rows but a
 * retired one must not survive a restore: nothing could untick it and the server would refuse it for
 * ever. Emotions pass through untouched.
 */
data class KnownDraftIds(
    val domainIds: Set<String>,
    val collectionIds: Set<String>,
)
