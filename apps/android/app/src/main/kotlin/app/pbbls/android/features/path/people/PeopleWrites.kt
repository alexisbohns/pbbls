package app.pbbls.android.features.path.people

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What this phone is doing to its moments' people, whichever screen does it: a page left during a save and opened again, or
 * Complete over a page. `set_moment_souls` replaces the whole list, so two writes for one moment never run together: each
 * reads and writes inside [lockOf]. Two devices at the same instant stay a race on purpose: the last one wins.
 *
 * Main thread only, and for as long as the app lives: after that, every page has read its moment again.
 */
@Singleton
class PeopleWrites
    @Inject
    constructor() {
        private val locks = mutableMapOf<String, Mutex>()
        private val unanswered = mutableMapOf<String, Set<String>>()
        private val stalePages = mutableSetOf<String>()

        /** Held from the read a write is built on until its answer. */
        fun lockOf(momentId: String): Mutex = locks.getOrPut(momentId) { Mutex() }

        /** Whoever the writes without an answer added or took off; empty once one was answered. */
        fun unsure(momentId: String): Set<String> = unanswered[momentId].orEmpty()

        fun lost(
            momentId: String,
            touched: Set<String>,
        ) {
            unanswered[momentId] = unsure(momentId) + touched
        }

        /** A page under another screen shows a list this phone no longer trusts. */
        fun pageIsStale(momentId: String) {
            stalePages += momentId
        }

        fun answered(momentId: String) {
            unanswered -= momentId
            stalePages -= momentId
        }

        /** Until no write runs for [momentId]: a read made during one may bring back the older list. */
        suspend fun awaitIdle(momentId: String) {
            locks[momentId]?.withLock {}
        }

        /** Whether a page under the writer must load afresh rather than go on showing its old list; told once. */
        fun takeStalePage(momentId: String): Boolean = stalePages.remove(momentId)
    }
