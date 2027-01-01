package app.pbbls.android.core.data

import app.pbbls.android.core.model.MomentSavePayload

/** Nothing was sent: nobody is signed in, or not the account this moment is for. */
class AnotherAccount : Exception("not the account this moment is for")

/**
 * `save_moment` for the owner only: looking for a lost save takes time, and the account may have changed since. Asked as
 * the write leaves.
 */
class OwnedWrites(
    private val writes: MomentWriteServicing,
    private val isOwners: () -> Boolean,
) : MomentWriteServicing by writes {
    override suspend fun saveMoment(payload: MomentSavePayload): String {
        if (!isOwners()) throw AnotherAccount()
        return writes.saveMoment(payload)
    }
}
