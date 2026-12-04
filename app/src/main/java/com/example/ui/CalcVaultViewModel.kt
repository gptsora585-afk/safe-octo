package com.example.ui

import android.app.Application
import android.app.PendingIntent
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDisguiseManager
import com.example.data.AppDisguiseOption
import com.example.data.PinStorageRepository
import com.example.data.ROOT_FOLDER_ID
import com.example.data.VaultFilter
import com.example.data.VaultFolder
import com.example.data.VaultMediaItem
import com.example.data.VaultMediaRepository
import com.example.data.VaultMediaType
import com.example.domain.CalcOperator
import com.example.domain.CalculatorEngine
import com.example.domain.CalculatorState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AppDestination {
    data object Loading : AppDestination
    data object FirstTimeSetup : AppDestination
    data object Calculator : AppDestination
    data object Vault : AppDestination
    data class PhotoViewer(val initialItemId: String) : AppDestination
    data class VideoPlayer(val itemId: String) : AppDestination
    data object ChangePin : AppDestination
    data object AppDisguise : AppDestination
}

enum class PinFlowStage {
    VERIFY_CURRENT,
    CREATE_NEW,
    CONFIRM_NEW,
}

@Immutable
data class PinFlowState(
    val stage: PinFlowStage = PinFlowStage.CREATE_NEW,
    val enteredDigits: String = "",
    val firstPinCandidate: String = "",
    val errorType: PinErrorType? = null,
    val errorTriggerCount: Int = 0,
)

enum class PinErrorType {
    WRONG_CURRENT,
    MISMATCH,
}

enum class VaultBusyMode {
    NONE,
    IMPORTING,
    EXPORTING,
    MOVING,
}

sealed interface VaultEvent {
    data class ShowMessage(
        val messageKey: MessageKey,
        val count: Int = 0,
        val label: String = "",
    ) : VaultEvent

    data class ShowRawError(val text: String) : VaultEvent
    data class RequestDeleteOriginals(val pendingIntent: PendingIntent) : VaultEvent
}

enum class MessageKey {
    PIN_SETUP_SUCCESS,
    PIN_CHANGED_SUCCESS,
    DISGUISE_APPLIED,
    IMPORT_SUCCESS,
    ORIGINALS_DELETED,
    ORIGINALS_KEPT,
    DELETE_MANUAL_HINT,
    EXPORT_SUCCESS,
    EXPORT_FAILED,
    MOVE_SUCCESS,
    FOLDER_CREATED,
    FOLDER_RENAMED,
    FOLDER_DELETED,
}

@Immutable
data class CalcVaultUiState(
    val destination: AppDestination = AppDestination.Loading,
    val calculator: CalculatorState = CalculatorState(),
    val pinFlow: PinFlowState = PinFlowState(),
    val folders: List<VaultFolder> = emptyList(),
    val vaultItems: List<VaultMediaItem> = emptyList(),
    val currentFolderId: String = ROOT_FOLDER_ID,
    val importTargetFolderId: String = ROOT_FOLDER_ID,
    val activeFilter: VaultFilter = VaultFilter.ALL,
    val activeDisguise: AppDisguiseOption = AppDisguiseOption.CALCULATOR,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<String> = emptySet(),
    val busyMode: VaultBusyMode = VaultBusyMode.NONE,
    val isVaultHydrating: Boolean = false,
    val showImportSheet: Boolean = false,
    val showCreateFolderDialog: Boolean = false,
    val renamingFolder: VaultFolder? = null,
    val deletingFolder: VaultFolder? = null,
    val showMoveItemsDialog: Boolean = false,
    val singleMoveItem: VaultMediaItem? = null,
    val inspectingFileItem: VaultMediaItem? = null,
    val showDeleteConfirmDialog: Boolean = false,
    val showUnhideConfirmDialog: Boolean = false,
    val pendingSafDeleteUris: List<Uri> = emptyList(),
) {
    val currentFolder: VaultFolder?
        get() = if (currentFolderId == ROOT_FOLDER_ID) null else folders.firstOrNull { it.id == currentFolderId }

    val itemsInCurrentFolder: List<VaultMediaItem>
        get() = vaultItems.filter { it.folderId == currentFolderId }

    val filteredItems: List<VaultMediaItem>
        get() {
            val scoped = itemsInCurrentFolder
            return when (activeFilter) {
                VaultFilter.ALL -> scoped
                VaultFilter.PHOTOS -> scoped.filter { it.mediaType == VaultMediaType.PHOTO }
                VaultFilter.VIDEOS -> scoped.filter { it.mediaType == VaultMediaType.VIDEO }
                VaultFilter.FILES -> scoped.filter { it.mediaType == VaultMediaType.FILE }
            }
        }

    val photoItemsInCurrentFolder: List<VaultMediaItem>
        get() = itemsInCurrentFolder.filter { it.mediaType == VaultMediaType.PHOTO }

    val totalCurrentFolderBytes: Long
        get() = itemsInCurrentFolder.sumOf { it.sizeBytes }

    fun itemCountInFolder(folderId: String): Int =
        vaultItems.count { it.folderId == folderId }

    fun folderNameById(folderId: String, rootLabel: String): String {
        if (folderId == ROOT_FOLDER_ID) return rootLabel
        return folders.firstOrNull { it.id == folderId }?.name ?: rootLabel
    }
}

class CalcVaultViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val pinRepository = PinStorageRepository(appContext)
    private val mediaRepository = VaultMediaRepository(appContext)

    private val _uiState = MutableStateFlow(CalcVaultUiState())
    val uiState: StateFlow<CalcVaultUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<VaultEvent>(extraBufferCapacity = 12)
    val events: SharedFlow<VaultEvent> = _events.asSharedFlow()

    /**
     * Prevents auto-lock while Android's Photo Picker, SAF document picker, or
     * MediaStore.createDeleteRequest dialog is briefly in the foreground.
     */
    @Volatile
    private var awaitingSystemIntent: Boolean = false

    init {
        viewModelScope.launch {
            val hasPin = pinRepository.isPinSet()
            _uiState.update { state ->
                state.copy(
                    destination = if (hasPin) AppDestination.Calculator else AppDestination.FirstTimeSetup,
                    pinFlow = PinFlowState(stage = PinFlowStage.CREATE_NEW),
                )
            }
        }
    }

    // --- Lifecycle Disguise Auto-Lock ---

    fun markAwaitingSystemIntent() {
        awaitingSystemIntent = true
    }

    fun clearAwaitingSystemIntent() {
        awaitingSystemIntent = false
    }

    fun onAppPaused() {
        if (awaitingSystemIntent) return
        val currentDest = _uiState.value.destination
        if (currentDest == AppDestination.FirstTimeSetup || currentDest == AppDestination.Loading) {
            return
        }
        lockAndResetToCalculator()
    }

    fun lockAndResetToCalculator() {
        awaitingSystemIntent = false
        _uiState.update { state ->
            state.copy(
                destination = AppDestination.Calculator,
                calculator = CalculatorEngine.reset(),
                currentFolderId = ROOT_FOLDER_ID,
                activeFilter = VaultFilter.ALL,
                isSelectionMode = false,
                selectedIds = emptySet(),
                showImportSheet = false,
                showCreateFolderDialog = false,
                renamingFolder = null,
                deletingFolder = null,
                showMoveItemsDialog = false,
                singleMoveItem = null,
                inspectingFileItem = null,
                showDeleteConfirmDialog = false,
                showUnhideConfirmDialog = false,
                pendingSafDeleteUris = emptyList(),
            )
        }
    }

    // --- PIN Setup & Change PIN ---

    fun openChangePin() {
        _uiState.update {
            it.copy(
                destination = AppDestination.ChangePin,
                pinFlow = PinFlowState(stage = PinFlowStage.VERIFY_CURRENT),
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
    }

    fun openAppDisguise() {
        _uiState.update {
            it.copy(
                destination = AppDestination.AppDisguise,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
        viewModelScope.launch {
            val active = AppDisguiseManager.getActiveDisguise(appContext)
            _uiState.update { it.copy(activeDisguise = active) }
        }
    }

    fun selectDisguise(option: AppDisguiseOption, displayLabel: String) {
        if (_uiState.value.activeDisguise == option) return
        viewModelScope.launch {
            val applied = AppDisguiseManager.applyDisguise(appContext, option)
            if (applied) {
                _uiState.update { it.copy(activeDisguise = option) }
                _events.tryEmit(
                    VaultEvent.ShowMessage(
                        messageKey = MessageKey.DISGUISE_APPLIED,
                        label = displayLabel,
                    ),
                )
            }
        }
    }

    fun onPinDigitPressed(digit: Char) {
        if (!digit.isDigit()) return
        val currentFlow = _uiState.value.pinFlow
        if (currentFlow.enteredDigits.length >= PinStorageRepository.PIN_LENGTH) return

        val nextDigits = currentFlow.enteredDigits + digit
        _uiState.update {
            it.copy(
                pinFlow = currentFlow.copy(
                    enteredDigits = nextDigits,
                    errorType = null,
                ),
            )
        }

        if (nextDigits.length == PinStorageRepository.PIN_LENGTH) {
            handleCompletedPinEntry(nextDigits)
        }
    }

    fun onPinBackspace() {
        _uiState.update { state ->
            val current = state.pinFlow
            if (current.enteredDigits.isEmpty()) state
            else state.copy(
                pinFlow = current.copy(
                    enteredDigits = current.enteredDigits.dropLast(1),
                    errorType = null,
                ),
            )
        }
    }

    fun onPinRestartStage() {
        _uiState.update { state ->
            val isFirstSetup = state.destination == AppDestination.FirstTimeSetup
            state.copy(
                pinFlow = PinFlowState(
                    stage = if (isFirstSetup) PinFlowStage.CREATE_NEW else PinFlowStage.VERIFY_CURRENT,
                ),
            )
        }
    }

    private fun handleCompletedPinEntry(pin: String) {
        val dest = _uiState.value.destination
        val flow = _uiState.value.pinFlow
        when (flow.stage) {
            PinFlowStage.VERIFY_CURRENT -> {
                viewModelScope.launch {
                    val matches = pinRepository.verifyPin(pin)
                    if (matches) {
                        _uiState.update {
                            it.copy(pinFlow = PinFlowState(stage = PinFlowStage.CREATE_NEW))
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                pinFlow = flow.copy(
                                    enteredDigits = "",
                                    errorType = PinErrorType.WRONG_CURRENT,
                                    errorTriggerCount = flow.errorTriggerCount + 1,
                                ),
                            )
                        }
                    }
                }
            }

            PinFlowStage.CREATE_NEW -> {
                _uiState.update {
                    it.copy(
                        pinFlow = PinFlowState(
                            stage = PinFlowStage.CONFIRM_NEW,
                            firstPinCandidate = pin,
                            enteredDigits = "",
                        ),
                    )
                }
            }

            PinFlowStage.CONFIRM_NEW -> {
                if (pin == flow.firstPinCandidate) {
                    viewModelScope.launch {
                        pinRepository.savePin(pin)
                        if (dest == AppDestination.FirstTimeSetup) {
                            _uiState.update {
                                it.copy(
                                    destination = AppDestination.Calculator,
                                    calculator = CalculatorEngine.reset(),
                                    pinFlow = PinFlowState(),
                                )
                            }
                            _events.tryEmit(VaultEvent.ShowMessage(MessageKey.PIN_SETUP_SUCCESS))
                        } else {
                            _uiState.update {
                                it.copy(
                                    destination = AppDestination.Vault,
                                    pinFlow = PinFlowState(),
                                )
                            }
                            _events.tryEmit(VaultEvent.ShowMessage(MessageKey.PIN_CHANGED_SUCCESS))
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            pinFlow = flow.copy(
                                enteredDigits = "",
                                errorType = PinErrorType.MISMATCH,
                                errorTriggerCount = flow.errorTriggerCount + 1,
                            ),
                        )
                    }
                }
            }
        }
    }

    // --- Calculator Actions ---

    fun onCalcDigit(digit: Char) {
        _uiState.update { it.copy(calculator = CalculatorEngine.onDigit(it.calculator, digit)) }
    }

    fun onCalcDecimal() {
        _uiState.update { it.copy(calculator = CalculatorEngine.onDecimal(it.calculator)) }
    }

    fun onCalcOperator(operator: CalcOperator) {
        _uiState.update { it.copy(calculator = CalculatorEngine.onOperator(it.calculator, operator)) }
    }

    fun onCalcClear() {
        _uiState.update { it.copy(calculator = CalculatorEngine.onClear(it.calculator)) }
    }

    fun onCalcBackspace() {
        _uiState.update { it.copy(calculator = CalculatorEngine.onBackspace(it.calculator)) }
    }

    fun onCalcToggleSign() {
        _uiState.update { it.copy(calculator = CalculatorEngine.onToggleSign(it.calculator)) }
    }

    fun onCalcPercent() {
        _uiState.update { it.copy(calculator = CalculatorEngine.onPercent(it.calculator)) }
    }

    fun onCalcEquals() {
        val calcState = _uiState.value.calculator
        val candidatePin = calcState.rawPinCandidate
        if (candidatePin.length == PinStorageRepository.PIN_LENGTH &&
            calcState.pendingOperator == null &&
            calcState.firstOperand == null
        ) {
            viewModelScope.launch {
                val unlocked = pinRepository.verifyPin(candidatePin)
                if (unlocked) {
                    unlockVaultImmediately()
                } else {
                    _uiState.update {
                        it.copy(calculator = CalculatorEngine.onEquals(it.calculator))
                    }
                }
            }
        } else {
            _uiState.update {
                it.copy(calculator = CalculatorEngine.onEquals(it.calculator))
            }
        }
    }

    /**
     * Transitions immediately on the Main thread to AppDestination.Vault so the UI renders
     * on the very next frame with zero blank/black screen, while hydrating cached vault
     * metadata asynchronously on Dispatchers.IO.
     */
    private fun unlockVaultImmediately() {
        _uiState.update {
            it.copy(
                destination = AppDestination.Vault,
                calculator = CalculatorEngine.reset(),
                currentFolderId = ROOT_FOLDER_ID,
                importTargetFolderId = ROOT_FOLDER_ID,
                activeFilter = VaultFilter.ALL,
                isSelectionMode = false,
                selectedIds = emptySet(),
                isVaultHydrating = true,
            )
        }
        viewModelScope.launch {
            val snapshot = mediaRepository.loadSnapshot()
            val activeDisguise = AppDisguiseManager.getActiveDisguise(appContext)
            _uiState.update { state ->
                state.copy(
                    folders = snapshot.folders,
                    vaultItems = snapshot.items,
                    activeDisguise = activeDisguise,
                    isVaultHydrating = false,
                )
            }
        }
    }

    // --- Folder Navigation & CRUD ---

    fun openFolder(folderId: String) {
        _uiState.update {
            it.copy(
                currentFolderId = folderId,
                importTargetFolderId = folderId,
                activeFilter = VaultFilter.ALL,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
    }

    fun navigateUpToRoot() {
        _uiState.update {
            it.copy(
                currentFolderId = ROOT_FOLDER_ID,
                importTargetFolderId = ROOT_FOLDER_ID,
                activeFilter = VaultFilter.ALL,
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
    }

    fun showCreateFolderDialog() {
        _uiState.update { it.copy(showCreateFolderDialog = true) }
    }

    fun showRenameFolderDialog(folder: VaultFolder) {
        _uiState.update { it.copy(renamingFolder = folder) }
    }

    fun showDeleteFolderDialog(folder: VaultFolder) {
        _uiState.update { it.copy(deletingFolder = folder) }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            val result = mediaRepository.createFolder(name)
            result.onSuccess { folder ->
                val snapshot = mediaRepository.loadSnapshot()
                _uiState.update { state ->
                    state.copy(
                        folders = snapshot.folders,
                        vaultItems = snapshot.items,
                        importTargetFolderId = if (state.showImportSheet) folder.id else state.importTargetFolderId,
                        showCreateFolderDialog = false,
                    )
                }
                _events.tryEmit(VaultEvent.ShowMessage(MessageKey.FOLDER_CREATED, label = folder.name))
            }.onFailure { err ->
                _events.tryEmit(VaultEvent.ShowRawError(err.message ?: "Could not create folder"))
            }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            val result = mediaRepository.renameFolder(folderId, newName)
            result.onSuccess { renamed ->
                val snapshot = mediaRepository.loadSnapshot()
                _uiState.update {
                    it.copy(
                        folders = snapshot.folders,
                        vaultItems = snapshot.items,
                        renamingFolder = null,
                    )
                }
                _events.tryEmit(VaultEvent.ShowMessage(MessageKey.FOLDER_RENAMED, label = renamed.name))
            }.onFailure { err ->
                _events.tryEmit(VaultEvent.ShowRawError(err.message ?: "Could not rename folder"))
            }
        }
    }

    fun confirmDeleteFolder() {
        val target = _uiState.value.deletingFolder ?: return
        viewModelScope.launch {
            val snapshot = mediaRepository.deleteFolder(target.id)
            _uiState.update { state ->
                val nextFolderId = if (state.currentFolderId == target.id) ROOT_FOLDER_ID else state.currentFolderId
                val nextImportFolderId = if (state.importTargetFolderId == target.id) ROOT_FOLDER_ID else state.importTargetFolderId
                state.copy(
                    folders = snapshot.folders,
                    vaultItems = snapshot.items,
                    currentFolderId = nextFolderId,
                    importTargetFolderId = nextImportFolderId,
                    deletingFolder = null,
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                )
            }
            _events.tryEmit(VaultEvent.ShowMessage(MessageKey.FOLDER_DELETED))
        }
    }

    // --- Import Sheet & Target Folder ---

    fun openImportSheet() {
        _uiState.update {
            it.copy(
                showImportSheet = true,
                importTargetFolderId = it.currentFolderId,
            )
        }
    }

    fun dismissImportSheet() {
        _uiState.update { it.copy(showImportSheet = false) }
    }

    fun setImportTargetFolder(folderId: String) {
        _uiState.update { it.copy(importTargetFolderId = folderId) }
    }

    // --- Vault Navigation & Selection ---

    fun setFilter(filter: VaultFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun openMediaItem(item: VaultMediaItem) {
        if (_uiState.value.isSelectionMode) {
            toggleItemSelection(item.id)
            return
        }
        when (item.mediaType) {
            VaultMediaType.PHOTO -> _uiState.update {
                it.copy(destination = AppDestination.PhotoViewer(item.id))
            }
            VaultMediaType.VIDEO -> _uiState.update {
                it.copy(destination = AppDestination.VideoPlayer(item.id))
            }
            VaultMediaType.FILE -> _uiState.update {
                it.copy(inspectingFileItem = item)
            }
        }
    }

    fun dismissFileInspector() {
        _uiState.update { it.copy(inspectingFileItem = null) }
    }

    fun navigateBackToVault() {
        _uiState.update {
            it.copy(
                destination = AppDestination.Vault,
                showDeleteConfirmDialog = false,
                showUnhideConfirmDialog = false,
                inspectingFileItem = null,
            )
        }
    }

    fun enterSelectionMode(initialId: String? = null) {
        _uiState.update { state ->
            state.copy(
                isSelectionMode = true,
                selectedIds = if (initialId != null) setOf(initialId) else emptySet(),
            )
        }
    }

    fun exitSelectionMode() {
        _uiState.update {
            it.copy(
                isSelectionMode = false,
                selectedIds = emptySet(),
            )
        }
    }

    fun toggleItemSelection(id: String) {
        _uiState.update { state ->
            val updated = if (id in state.selectedIds) {
                state.selectedIds - id
            } else {
                state.selectedIds + id
            }
            state.copy(
                isSelectionMode = updated.isNotEmpty() || state.isSelectionMode,
                selectedIds = updated,
            )
        }
    }

    fun toggleSelectAllVisible() {
        _uiState.update { state ->
            val visibleIds = state.filteredItems.map { it.id }.toSet()
            val allSelected = visibleIds.isNotEmpty() && visibleIds.all { it in state.selectedIds }
            state.copy(
                isSelectionMode = true,
                selectedIds = if (allSelected) emptySet() else visibleIds,
            )
        }
    }

    // --- Move Items Between Folders ---

    fun requestMoveSelected() {
        if (_uiState.value.selectedIds.isEmpty()) return
        _uiState.update { it.copy(showMoveItemsDialog = true, singleMoveItem = null) }
    }

    fun requestMoveSingleItem(item: VaultMediaItem) {
        _uiState.update {
            it.copy(
                inspectingFileItem = null,
                singleMoveItem = item,
                showMoveItemsDialog = true,
            )
        }
    }

    fun confirmMoveToFolder(targetFolderId: String, targetFolderDisplayName: String) {
        val state = _uiState.value
        val idsToMove = state.singleMoveItem?.let { setOf(it.id) } ?: state.selectedIds
        if (idsToMove.isEmpty()) {
            dismissDialogs()
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busyMode = VaultBusyMode.MOVING,
                    showMoveItemsDialog = false,
                    singleMoveItem = null,
                )
            }
            val (movedCount, snapshot) = mediaRepository.moveItemsToFolder(idsToMove, targetFolderId)
            _uiState.update {
                it.copy(
                    folders = snapshot.folders,
                    vaultItems = snapshot.items,
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                    busyMode = VaultBusyMode.NONE,
                )
            }
            if (movedCount > 0) {
                _events.tryEmit(
                    VaultEvent.ShowMessage(
                        messageKey = MessageKey.MOVE_SUCCESS,
                        count = movedCount,
                        label = targetFolderDisplayName,
                    ),
                )
            }
        }
    }

    // --- Import (Media + Any File), Delete Originals, Unhide/Export, Permanent Delete ---

    fun importSelectedMedia(uris: List<Uri>) {
        importUrisInternal(uris, isFromSafPicker = false)
    }

    fun importSelectedDocuments(uris: List<Uri>) {
        importUrisInternal(uris, isFromSafPicker = true)
    }

    private fun importUrisInternal(uris: List<Uri>, isFromSafPicker: Boolean) {
        clearAwaitingSystemIntent()
        if (uris.isEmpty()) return

        val targetFolderId = _uiState.value.importTargetFolderId
        viewModelScope.launch {
            _uiState.update { it.copy(busyMode = VaultBusyMode.IMPORTING, showImportSheet = false) }
            val result = mediaRepository.importFromUris(
                uris = uris,
                targetFolderId = targetFolderId,
                isFromSafPicker = isFromSafPicker,
            )
            val snapshot = mediaRepository.loadSnapshot()
            _uiState.update {
                it.copy(
                    folders = snapshot.folders,
                    vaultItems = snapshot.items,
                    busyMode = VaultBusyMode.NONE,
                )
            }

            if (result.importedItems.isEmpty()) return@launch

            _events.tryEmit(
                VaultEvent.ShowMessage(
                    messageKey = MessageKey.IMPORT_SUCCESS,
                    count = result.importedItems.size,
                ),
            )

            // 1) MediaStore original deletion prompt (Photos & Videos on Android 11+)
            if (result.deletableMediaStoreUris.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val pendingIntent = mediaRepository.createDeleteRequestPendingIntent(
                        result.deletableMediaStoreUris,
                    )
                    if (pendingIntent != null) {
                        markAwaitingSystemIntent()
                        _events.tryEmit(VaultEvent.RequestDeleteOriginals(pendingIntent))
                        return@launch
                    }
                } else {
                    val deletedCount = mediaRepository.deleteOriginalsLegacy(result.deletableMediaStoreUris)
                    if (deletedCount > 0) {
                        _events.tryEmit(VaultEvent.ShowMessage(MessageKey.ORIGINALS_DELETED))
                        return@launch
                    }
                }
            }

            // 2) SAF original document deletion confirmation (PDFs, ZIPs, docs, audio, etc.)
            if (result.deletableSafDocumentUris.isNotEmpty()) {
                _uiState.update {
                    it.copy(pendingSafDeleteUris = result.deletableSafDocumentUris)
                }
                return@launch
            }

            if (result.hadSourceUrisOutsideDeleteScope) {
                _events.tryEmit(VaultEvent.ShowMessage(MessageKey.DELETE_MANUAL_HINT))
            }
        }
    }

    fun confirmDeleteSafOriginals() {
        val uris = _uiState.value.pendingSafDeleteUris
        _uiState.update { it.copy(pendingSafDeleteUris = emptyList()) }
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val deleted = mediaRepository.deleteSafDocuments(uris)
            if (deleted > 0) {
                _events.tryEmit(VaultEvent.ShowMessage(MessageKey.ORIGINALS_DELETED))
            } else {
                _events.tryEmit(VaultEvent.ShowMessage(MessageKey.DELETE_MANUAL_HINT))
            }
        }
    }

    fun dismissSafDeleteDialog() {
        _uiState.update { it.copy(pendingSafDeleteUris = emptyList()) }
        _events.tryEmit(VaultEvent.ShowMessage(MessageKey.ORIGINALS_KEPT))
    }

    fun onOriginalDeleteRequestResult(approved: Boolean) {
        clearAwaitingSystemIntent()
        _events.tryEmit(
            VaultEvent.ShowMessage(
                if (approved) MessageKey.ORIGINALS_DELETED else MessageKey.ORIGINALS_KEPT,
            ),
        )
    }

    fun requestUnhideConfirmation() {
        if (_uiState.value.selectedIds.isEmpty()) return
        _uiState.update { it.copy(showUnhideConfirmDialog = true) }
    }

    fun requestDeleteConfirmation() {
        if (_uiState.value.selectedIds.isEmpty()) return
        _uiState.update { it.copy(showDeleteConfirmDialog = true) }
    }

    fun dismissDialogs() {
        _uiState.update {
            it.copy(
                showDeleteConfirmDialog = false,
                showUnhideConfirmDialog = false,
                showCreateFolderDialog = false,
                renamingFolder = null,
                deletingFolder = null,
                showMoveItemsDialog = false,
                singleMoveItem = null,
                inspectingFileItem = null,
            )
        }
    }

    fun confirmUnhideSelected() {
        val state = _uiState.value
        val targets = state.vaultItems.filter { it.id in state.selectedIds }
        unhideItems(targets)
    }

    fun unhideSingleItem(item: VaultMediaItem) {
        unhideItems(listOf(item), returnToVault = true)
    }

    private fun unhideItems(
        targets: List<VaultMediaItem>,
        returnToVault: Boolean = false,
    ) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    busyMode = VaultBusyMode.EXPORTING,
                    showUnhideConfirmDialog = false,
                    inspectingFileItem = null,
                )
            }
            val result = mediaRepository.exportAndUnhide(targets)
            val snapshot = mediaRepository.loadSnapshot()
            _uiState.update { state ->
                val nextDest = if (returnToVault) AppDestination.Vault else state.destination
                state.copy(
                    destination = nextDest,
                    folders = snapshot.folders,
                    vaultItems = snapshot.items,
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                    busyMode = VaultBusyMode.NONE,
                )
            }
            if (result.exportedCount > 0) {
                _events.tryEmit(
                    VaultEvent.ShowMessage(
                        messageKey = MessageKey.EXPORT_SUCCESS,
                        count = result.exportedCount,
                    ),
                )
            } else {
                _events.tryEmit(VaultEvent.ShowMessage(MessageKey.EXPORT_FAILED))
            }
        }
    }

    fun confirmDeleteSelected() {
        val state = _uiState.value
        val targets = state.vaultItems.filter { it.id in state.selectedIds }
        deleteItems(targets)
    }

    fun deleteSingleItem(item: VaultMediaItem) {
        deleteItems(listOf(item), returnToVault = true)
    }

    private fun deleteItems(targets: List<VaultMediaItem>, returnToVault: Boolean = false) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showDeleteConfirmDialog = false,
                    inspectingFileItem = null,
                )
            }
            val snapshot = mediaRepository.deletePermanently(targets)
            _uiState.update { state ->
                state.copy(
                    destination = if (returnToVault) AppDestination.Vault else state.destination,
                    folders = snapshot.folders,
                    vaultItems = snapshot.items,
                    isSelectionMode = false,
                    selectedIds = emptySet(),
                )
            }
        }
    }
}
