package com.example

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ROOT_FOLDER_ID
import com.example.ui.AppDestination
import com.example.ui.CalcVaultViewModel
import com.example.ui.MessageKey
import com.example.ui.VaultEvent
import com.example.ui.screens.AppDisguiseScreen
import com.example.ui.screens.CalculatorScreen
import com.example.ui.screens.PhotoViewerScreen
import com.example.ui.screens.PinSetupScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.CalcVaultTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            CalcVaultTheme {
                CalcVaultApp()
            }
        }
    }
}

@Composable
private fun CalcVaultApp(
    viewModel: CalcVaultViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    // Auto-lock & reset back to working Calculator disguise whenever the app goes to background
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.onAppPaused()
    }

    // 1) Zero-permission Android System Photo Picker (multi-select photos & videos)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        viewModel.importSelectedMedia(uris)
    }

    // 2) Storage Access Framework Document Picker (multi-select ANY file type: PDF, ZIP, audio, docs, etc.)
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.importSelectedDocuments(uris)
    }

    // System MediaStore.createDeleteRequest launcher for removing originals from public gallery
    val deleteOriginalsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onOriginalDeleteRequestResult(approved = result.resultCode == Activity.RESULT_OK)
    }

    // Collect one-shot UI events (snackbars & system delete confirmation requests)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is VaultEvent.RequestDeleteOriginals -> {
                    runCatching {
                        val request = IntentSenderRequest.Builder(event.pendingIntent.intentSender).build()
                        deleteOriginalsLauncher.launch(request)
                    }.onFailure {
                        viewModel.clearAwaitingSystemIntent()
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.vault_delete_manual_hint),
                        )
                    }
                }

                is VaultEvent.ShowRawError -> {
                    snackbarHostState.showSnackbar(event.text)
                }

                is VaultEvent.ShowMessage -> {
                    val text = when (event.messageKey) {
                        MessageKey.PIN_SETUP_SUCCESS -> context.getString(R.string.setup_success_snackbar)
                        MessageKey.PIN_CHANGED_SUCCESS -> context.getString(R.string.change_pin_success)
                        MessageKey.DISGUISE_APPLIED -> context.getString(R.string.disguise_applied_snackbar, event.label)
                        MessageKey.IMPORT_SUCCESS -> context.getString(R.string.vault_import_success, event.count)
                        MessageKey.ORIGINALS_DELETED -> context.getString(R.string.vault_originals_deleted)
                        MessageKey.ORIGINALS_KEPT -> context.getString(R.string.vault_originals_kept)
                        MessageKey.DELETE_MANUAL_HINT -> context.getString(R.string.vault_delete_manual_hint)
                        MessageKey.EXPORT_SUCCESS -> context.getString(R.string.vault_export_success, event.count)
                        MessageKey.EXPORT_FAILED -> context.getString(R.string.vault_export_failed)
                        MessageKey.MOVE_SUCCESS -> context.getString(R.string.vault_move_success, event.count, event.label)
                        MessageKey.FOLDER_CREATED -> context.getString(R.string.folder_created_snackbar, event.label)
                        MessageKey.FOLDER_RENAMED -> context.getString(R.string.folder_renamed_snackbar, event.label)
                        MessageKey.FOLDER_DELETED -> context.getString(R.string.folder_deleted_snackbar)
                    }
                    snackbarHostState.showSnackbar(text)
                }
            }
        }
    }

    // Direct immediate Main-thread composition switching guarantees zero blank/black frames on PIN unlock
    when (val destination = uiState.destination) {
        AppDestination.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        AppDestination.FirstTimeSetup -> {
            PinSetupScreen(
                pinFlow = uiState.pinFlow,
                isChangePinMode = false,
                onDigitPressed = viewModel::onPinDigitPressed,
                onBackspace = viewModel::onPinBackspace,
                onRestart = viewModel::onPinRestartStage,
            )
        }

        AppDestination.Calculator -> {
            CalculatorScreen(
                state = uiState.calculator,
                snackbarHostState = snackbarHostState,
                onDigit = viewModel::onCalcDigit,
                onDecimal = viewModel::onCalcDecimal,
                onOperator = viewModel::onCalcOperator,
                onClear = viewModel::onCalcClear,
                onBackspace = viewModel::onCalcBackspace,
                onToggleSign = viewModel::onCalcToggleSign,
                onPercent = viewModel::onCalcPercent,
                onEquals = viewModel::onCalcEquals,
            )
        }

        AppDestination.Vault -> {
            BackHandler {
                when {
                    uiState.isSelectionMode -> viewModel.exitSelectionMode()
                    uiState.currentFolderId != ROOT_FOLDER_ID -> viewModel.navigateUpToRoot()
                    else -> viewModel.lockAndResetToCalculator()
                }
            }
            VaultScreen(
                uiState = uiState,
                snackbarHostState = snackbarHostState,
                onOpenImportSheet = viewModel::openImportSheet,
                onDismissImportSheet = viewModel::dismissImportSheet,
                onSelectImportTargetFolder = viewModel::setImportTargetFolder,
                onImportPhotosVideos = {
                    viewModel.dismissImportSheet()
                    viewModel.markAwaitingSystemIntent()
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageAndVideo,
                        ),
                    )
                },
                onImportAnyFile = {
                    viewModel.dismissImportSheet()
                    viewModel.markAwaitingSystemIntent()
                    documentPickerLauncher.launch(arrayOf("*/*"))
                },
                onLockClick = viewModel::lockAndResetToCalculator,
                onChangePinClick = viewModel::openChangePin,
                onOpenDisguiseClick = viewModel::openAppDisguise,
                onOpenFolder = viewModel::openFolder,
                onNavigateUpToRoot = viewModel::navigateUpToRoot,
                onCreateFolderClick = viewModel::showCreateFolderDialog,
                onCreateFolderConfirm = viewModel::createFolder,
                onRenameFolderClick = viewModel::showRenameFolderDialog,
                onRenameFolderConfirm = viewModel::renameFolder,
                onDeleteFolderClick = viewModel::showDeleteFolderDialog,
                onDeleteFolderConfirm = viewModel::confirmDeleteFolder,
                onFilterSelected = viewModel::setFilter,
                onItemClick = viewModel::openMediaItem,
                onItemLongClick = { item -> viewModel.enterSelectionMode(item.id) },
                onEnterSelectionMode = { viewModel.enterSelectionMode(null) },
                onExitSelectionMode = viewModel::exitSelectionMode,
                onToggleSelectAll = viewModel::toggleSelectAllVisible,
                onRequestMoveSelected = viewModel::requestMoveSelected,
                onRequestMoveSingleItem = viewModel::requestMoveSingleItem,
                onConfirmMoveToFolder = viewModel::confirmMoveToFolder,
                onRequestUnhide = viewModel::requestUnhideConfirmation,
                onRequestDelete = viewModel::requestDeleteConfirmation,
                onConfirmUnhide = viewModel::confirmUnhideSelected,
                onConfirmDelete = viewModel::confirmDeleteSelected,
                onUnhideSingleItem = viewModel::unhideSingleItem,
                onDeleteSingleItem = viewModel::deleteSingleItem,
                onConfirmDeleteSafOriginals = viewModel::confirmDeleteSafOriginals,
                onDismissSafDeleteDialog = viewModel::dismissSafDeleteDialog,
                onDismissDialogs = viewModel::dismissDialogs,
            )
        }

        is AppDestination.PhotoViewer -> {
            PhotoViewerScreen(
                photos = uiState.photoItemsInCurrentFolder,
                initialItemId = destination.initialItemId,
                onNavigateBack = viewModel::navigateBackToVault,
                onUnhideItem = viewModel::unhideSingleItem,
                onDeleteItem = viewModel::deleteSingleItem,
            )
        }

        is AppDestination.VideoPlayer -> {
            val videoItem = uiState.vaultItems.firstOrNull { it.id == destination.itemId }
            if (videoItem != null) {
                VideoPlayerScreen(
                    item = videoItem,
                    onNavigateBack = viewModel::navigateBackToVault,
                    onUnhideItem = viewModel::unhideSingleItem,
                    onDeleteItem = viewModel::deleteSingleItem,
                )
            } else {
                LaunchedEffect(destination.itemId) {
                    viewModel.navigateBackToVault()
                }
            }
        }

        AppDestination.ChangePin -> {
            BackHandler {
                viewModel.navigateBackToVault()
            }
            PinSetupScreen(
                pinFlow = uiState.pinFlow,
                isChangePinMode = true,
                onDigitPressed = viewModel::onPinDigitPressed,
                onBackspace = viewModel::onPinBackspace,
                onRestart = viewModel::onPinRestartStage,
                onNavigateBack = viewModel::navigateBackToVault,
            )
        }

        AppDestination.AppDisguise -> {
            AppDisguiseScreen(
                activeDisguise = uiState.activeDisguise,
                snackbarHostState = snackbarHostState,
                onSelectDisguise = viewModel::selectDisguise,
                onNavigateBack = viewModel::navigateBackToVault,
            )
        }
    }
}
