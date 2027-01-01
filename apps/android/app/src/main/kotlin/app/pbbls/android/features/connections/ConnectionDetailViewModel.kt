package app.pbbls.android.features.connections

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.SharedMoment
import app.pbbls.android.core.model.SharedPhoto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "connection-detail"

/** A connection's page (#1852): the person, and the moments they share with the caller. */
sealed interface ConnectionDetailUiState {
    data object Loading : ConnectionDetailUiState

    /** Removed on either side, or never the caller's: the server does not say which. */
    data object Gone : ConnectionDetailUiState

    data class Error(
        @StringRes val messageRes: Int,
    ) : ConnectionDetailUiState

    data class Content(
        val connection: Connection,
        val moments: List<SharedMoment>,
        val next: NextPage,
        val isRefreshing: Boolean = false,
    ) : ConnectionDetailUiState
}

/** What stands under the list. */
enum class NextPage { NONE, READY, LOADING, FAILED }

/**
 * Pages through `list_shared_moments` (ports iOS `ConnectionDetailModel`). The photos opened here are someone
 * else's: they are kept in this ViewModel for as long as the page is, and nowhere else.
 */
@HiltViewModel
class ConnectionDetailViewModel
    @Inject
    constructor(
        private val service: ConnectionsServicing,
    ) : ViewModel() {
        private var connectionId: String? = null
        private var loadJob: Job? = null
        private val photos = mutableMapOf<String, Result<ByteArray>>()

        private val _uiState = MutableStateFlow<ConnectionDetailUiState>(ConnectionDetailUiState.Loading)
        val uiState: StateFlow<ConnectionDetailUiState> = _uiState.asStateFlow()

        fun start(connectionId: String) {
            if (this.connectionId == connectionId) return
            this.connectionId = connectionId
            retry()
        }

        fun retry() {
            _uiState.value = ConnectionDetailUiState.Loading
            reload()
        }

        /** Keeps the list on screen, and keeps it when it fails. */
        fun refresh() {
            val content = _uiState.value as? ConnectionDetailUiState.Content ?: return
            _uiState.value = content.copy(isRefreshing = true)
            photos.values.removeAll { it.isFailure }
            reload()
        }

        private fun reload() {
            val id = connectionId ?: return
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    runCatchingCancellable {
                        service.list().firstOrNull { it.connectionId == id }?.let { it to service.sharedMoments(id) }
                    }.onSuccess { loaded ->
                        _uiState.value =
                            loaded?.let { (connection, page) ->
                                ConnectionDetailUiState.Content(connection, page.moments, nextPage(page.hasMore, page.moments))
                            } ?: ConnectionDetailUiState.Gone
                    }.onFailure {
                        logFailure(TAG, "connection page failed", it)
                        val error = it.toDataError()
                        _uiState.update { state ->
                            when {
                                error == DataError.NotFound -> ConnectionDetailUiState.Gone
                                state is ConnectionDetailUiState.Content -> state.copy(isRefreshing = false)
                                else -> ConnectionDetailUiState.Error(R.string.connection_detail_load_error)
                            }
                        }
                    }
                }
        }

        fun loadMore() {
            val id = connectionId ?: return
            val content = _uiState.value as? ConnectionDetailUiState.Content ?: return
            val last = content.moments.lastOrNull() ?: return
            if (content.isRefreshing || (content.next != NextPage.READY && content.next != NextPage.FAILED)) return
            _uiState.value = content.copy(next = NextPage.LOADING)
            // The one job: a refresh cancels a page still on its way, whose cursor it makes stale.
            loadJob =
                viewModelScope.launch {
                    runCatchingCancellable { service.sharedMoments(id, after = last) }
                        .onSuccess { page ->
                            val shown = content.moments.mapTo(mutableSetOf()) { it.id }
                            _uiState.value =
                                content.copy(
                                    moments = content.moments + page.moments.filter { it.id !in shown },
                                    next = nextPage(page.hasMore, page.moments),
                                )
                        }.onFailure {
                            logFailure(TAG, "next shared moments failed", it)
                            _uiState.value =
                                if (it.toDataError() == DataError.NotFound) {
                                    ConnectionDetailUiState.Gone
                                } else {
                                    content.copy(next = NextPage.FAILED)
                                }
                        }
                }
        }

        /** The photo's thumb, or null when it cannot be opened (the share ended meanwhile). */
        suspend fun photo(photo: SharedPhoto): ByteArray? {
            val result =
                photos[photo.id]
                    ?: runCatchingCancellable { service.sharedPhoto(photo.storagePath) }
                        .onFailure { logFailure(TAG, "shared photo failed", it) }
                        .also { photos[photo.id] = it }
            return result.getOrNull()
        }

        /** A page with nothing readable cannot move the cursor: stop, not ask for it forever. */
        private fun nextPage(
            hasMore: Boolean,
            read: List<SharedMoment>,
        ): NextPage = if (hasMore && read.isNotEmpty()) NextPage.READY else NextPage.NONE
    }
