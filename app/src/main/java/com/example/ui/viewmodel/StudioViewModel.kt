package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiStudioService
import com.example.data.StudioRepository
import com.example.model.AppRevision
import com.example.model.ChatTurn
import com.example.model.StudioApp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "StudioViewModel"
private const val STOP_TIMEOUT_MILLIS = 5_000L

sealed interface SavedAppsUiState {
    data object Loading : SavedAppsUiState
    data class Success(val apps: List<StudioApp>) : SavedAppsUiState
    data class Error(val message: String) : SavedAppsUiState
}

sealed interface BuilderUiState {
    data object Idle : BuilderUiState
    data object Enhancing : BuilderUiState
    data class Generating(val statusNote: String) : BuilderUiState
    data class Error(val message: String) : BuilderUiState
}

sealed interface RefinementUiState {
    data object Idle : RefinementUiState
    data object Refining : RefinementUiState
    data class Error(val message: String) : RefinementUiState
}

class StudioViewModel(
    private val repository: StudioRepository,
    private val geminiService: GeminiStudioService,
    private val currentUserId: String
) : ViewModel() {

    val savedAppsState: StateFlow<SavedAppsUiState> = repository.observeApps(currentUserId)
        .map<List<StudioApp>, SavedAppsUiState> { SavedAppsUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing user apps", rootError)
            emit(SavedAppsUiState.Error(rootError.localizedMessage ?: "Failed to load your saved apps."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = SavedAppsUiState.Loading
        )

    private val _activeApp = MutableStateFlow<StudioApp?>(null)
    val activeApp: StateFlow<StudioApp?> = _activeApp.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val revisionsState: StateFlow<List<AppRevision>> = _activeApp
        .flatMapLatest { app ->
            if (app != null && app.userId == currentUserId && app.id.isNotBlank() && !app.id.startsWith("showcase_")) {
                repository.observeRevisions(currentUserId, app.id)
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        Log.w(TAG, "Error observing revisions", firestoreError ?: error)
                        emit(emptyList())
                    }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val _builderState = MutableStateFlow<BuilderUiState>(BuilderUiState.Idle)
    val builderState: StateFlow<BuilderUiState> = _builderState.asStateFlow()

    private val _refinementState = MutableStateFlow<RefinementUiState>(RefinementUiState.Idle)
    val refinementState: StateFlow<RefinementUiState> = _refinementState.asStateFlow()

    private val _simulatorTurns = MutableStateFlow<List<ChatTurn>>(emptyList())
    val simulatorTurns: StateFlow<List<ChatTurn>> = _simulatorTurns.asStateFlow()

    private val _simulatorBusy = MutableStateFlow(false)
    val simulatorBusy: StateFlow<Boolean> = _simulatorBusy.asStateFlow()

    private val _simulatorError = MutableStateFlow<String?>(null)
    val simulatorError: StateFlow<String?> = _simulatorError.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun clearBuilderError() {
        if (_builderState.value is BuilderUiState.Error) {
            _builderState.value = BuilderUiState.Idle
        }
    }

    fun openWorkspace(app: StudioApp) {
        _activeApp.value = app
        _simulatorTurns.value = emptyList()
        _simulatorError.value = null
        _refinementState.value = RefinementUiState.Idle
    }

    fun closeWorkspace() {
        _activeApp.value = null
        _simulatorTurns.value = emptyList()
        _simulatorError.value = null
    }

    fun resetSimulatorChat() {
        _simulatorTurns.value = emptyList()
        _simulatorError.value = null
    }

    fun enhancePrompt(rawPrompt: String, onEnhanced: (String) -> Unit) {
        if (rawPrompt.isBlank()) {
            _builderState.value = BuilderUiState.Error("Type a short app idea first so Gemini can enhance it.")
            return
        }
        viewModelScope.launch {
            _builderState.value = BuilderUiState.Enhancing
            try {
                val improved = geminiService.enhancePromptQuick(rawPrompt)
                _builderState.value = BuilderUiState.Idle
                onEnhanced(improved)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Prompt enhancement timed out", e)
                _builderState.value = BuilderUiState.Error("Prompt enhancement timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Prompt enhancement failed", e)
                _builderState.value = BuilderUiState.Error(e.localizedMessage ?: "Could not enhance prompt.")
            }
        }
    }

    fun buildAppFromPrompt(prompt: String, onAppReady: (StudioApp) -> Unit) {
        if (prompt.isBlank()) {
            _builderState.value = BuilderUiState.Error("Describe the app you want to build.")
            return
        }
        viewModelScope.launch {
            _builderState.value = BuilderUiState.Generating("Understanding your app idea...")
            try {
                val blueprint = geminiService.generateAppBlueprint(prompt) { note ->
                    _builderState.value = BuilderUiState.Generating(note)
                }
                val saveResult = repository.createApp(blueprint)
                val finalApp = saveResult.getOrElse { error ->
                    Log.w(TAG, "Blueprint created but cloud save failed", error)
                    _snackbarMessage.value = "Built preview (cloud save failed: ${error.localizedMessage ?: "error"})"
                    blueprint
                }
                _builderState.value = BuilderUiState.Idle
                openWorkspace(finalApp)
                onAppReady(finalApp)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "App generation timed out", e)
                _builderState.value = BuilderUiState.Error("App generation timed out. Try a shorter prompt or retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "App generation failed", e)
                _builderState.value = BuilderUiState.Error(e.localizedMessage ?: "Failed to build app blueprint.")
            }
        }
    }

    fun remixAndOpen(template: StudioApp, onOpened: () -> Unit) {
        viewModelScope.launch {
            val copy = template.copy(
                id = "",
                userId = currentUserId,
                title = "${template.title} Remix".take(80),
                pinned = false
            )
            val result = repository.createApp(copy)
            result.onSuccess { saved ->
                repository.addRevision(saved.id, "Remixed from ${template.title}", "Created personal remix copy")
                openWorkspace(saved)
                _snackbarMessage.value = "Remixed ${template.title} into My Apps"
                onOpened()
            }.onFailure { error ->
                _snackbarMessage.value = error.localizedMessage ?: "Could not remix app."
            }
        }
    }

    fun saveShowcaseToMyApps(app: StudioApp) {
        if (app.userId == currentUserId && !app.id.startsWith("showcase_")) return
        viewModelScope.launch {
            val result = repository.createApp(app.copy(id = "", userId = currentUserId))
            result.onSuccess { saved ->
                _activeApp.value = saved
                _snackbarMessage.value = "Saved ${saved.title} to My Apps"
            }.onFailure { error ->
                _snackbarMessage.value = error.localizedMessage ?: "Could not save app."
            }
        }
    }

    fun refineActiveApp(instruction: String) {
        val current = _activeApp.value ?: return
        if (instruction.isBlank()) {
            _refinementState.value = RefinementUiState.Error("Describe what you want to change or add.")
            return
        }
        viewModelScope.launch {
            _refinementState.value = RefinementUiState.Refining
            try {
                val refined = geminiService.refineAppWithInstruction(current, instruction)
                val updated = refined.updatedApp

                if (current.userId == currentUserId && current.id.isNotBlank() && !current.id.startsWith("showcase_")) {
                    val updateRes = repository.updateApp(updated)
                    updateRes.onSuccess {
                        repository.addRevision(updated.id, instruction, refined.revisionSummary)
                        _activeApp.value = updated
                        _refinementState.value = RefinementUiState.Idle
                        _snackbarMessage.value = refined.revisionSummary
                    }.onFailure { err ->
                        _refinementState.value = RefinementUiState.Error(err.localizedMessage ?: "Failed to save edits.")
                    }
                } else {
                    val createRes = repository.createApp(updated.copy(id = "", userId = currentUserId))
                    createRes.onSuccess { saved ->
                        repository.addRevision(saved.id, instruction, refined.revisionSummary)
                        _activeApp.value = saved
                        _refinementState.value = RefinementUiState.Idle
                        _snackbarMessage.value = "Saved remixed update to My Apps"
                    }.onFailure { err ->
                        _activeApp.value = updated
                        _refinementState.value = RefinementUiState.Idle
                        _snackbarMessage.value = "Updated preview (save failed: ${err.localizedMessage})"
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Refinement timed out", e)
                _refinementState.value = RefinementUiState.Error("Edit request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Refinement failed", e)
                _refinementState.value = RefinementUiState.Error(e.localizedMessage ?: "Could not apply edit.")
            }
        }
    }

    fun sendSimulatorMessage(input: String) {
        val current = _activeApp.value ?: return
        val trimmed = input.trim()
        if (trimmed.isEmpty() || _simulatorBusy.value) return

        val prior = _simulatorTurns.value
        val userTurn = ChatTurn(id = UUID.randomUUID().toString(), isUser = true, text = trimmed)
        val modelTurnId = UUID.randomUUID().toString()
        val placeholderTurn = ChatTurn(id = modelTurnId, isUser = false, text = "", isStreaming = true)

        _simulatorTurns.value = prior + userTurn + placeholderTurn
        _simulatorBusy.value = true
        _simulatorError.value = null

        viewModelScope.launch {
            try {
                val finalReply = geminiService.runSimulatorTurnStream(
                    app = current,
                    priorTurns = prior,
                    userInput = trimmed
                ) { partial ->
                    _simulatorTurns.value = _simulatorTurns.value.map { turn ->
                        if (turn.id == modelTurnId) turn.copy(text = partial, isStreaming = true) else turn
                    }
                }
                _simulatorTurns.value = _simulatorTurns.value.map { turn ->
                    if (turn.id == modelTurnId) turn.copy(text = finalReply, isStreaming = false) else turn
                }
                _simulatorBusy.value = false
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Simulator timed out", e)
                _simulatorTurns.value = _simulatorTurns.value.filterNot { it.id == modelTurnId && it.text.isBlank() }
                    .map { if (it.id == modelTurnId) it.copy(isStreaming = false) else it }
                _simulatorError.value = "Response timed out. Please try again."
                _simulatorBusy.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Simulator inference failed", e)
                _simulatorTurns.value = _simulatorTurns.value.filterNot { it.id == modelTurnId && it.text.isBlank() }
                    .map { if (it.id == modelTurnId) it.copy(isStreaming = false) else it }
                _simulatorError.value = e.localizedMessage ?: "Failed to run simulator response."
                _simulatorBusy.value = false
            }
        }
    }

    fun togglePin(app: StudioApp) {
        if (app.id.isBlank() || app.id.startsWith("showcase_")) return
        viewModelScope.launch {
            val result = repository.togglePin(app.id, !app.pinned)
            result.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Could not update pin state."
            }
        }
    }

    fun deleteApp(appId: String) {
        if (appId.isBlank() || appId.startsWith("showcase_")) return
        viewModelScope.launch {
            val result = repository.deleteApp(appId)
            result.onSuccess {
                if (_activeApp.value?.id == appId) {
                    closeWorkspace()
                }
                _snackbarMessage.value = "Deleted app from workspace"
            }.onFailure { err ->
                _snackbarMessage.value = err.localizedMessage ?: "Could not delete app."
            }
        }
    }
}
