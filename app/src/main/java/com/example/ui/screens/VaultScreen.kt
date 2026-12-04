package com.example.ui.screens

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import coil.size.Precision
import coil.size.Scale
import com.example.R
import com.example.data.ROOT_FOLDER_ID
import com.example.data.VaultFilter
import com.example.data.VaultFolder
import com.example.data.VaultImageLoader
import com.example.data.VaultMediaItem
import com.example.data.VaultMediaType
import com.example.ui.CalcVaultUiState
import com.example.ui.VaultBusyMode
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    uiState: CalcVaultUiState,
    snackbarHostState: SnackbarHostState,
    onOpenImportSheet: () -> Unit,
    onDismissImportSheet: () -> Unit,
    onSelectImportTargetFolder: (String) -> Unit,
    onImportPhotosVideos: () -> Unit,
    onImportAnyFile: () -> Unit,
    onLockClick: () -> Unit,
    onChangePinClick: () -> Unit,
    onOpenDisguiseClick: () -> Unit,
    onOpenFolder: (String) -> Unit,
    onNavigateUpToRoot: () -> Unit,
    onCreateFolderClick: () -> Unit,
    onCreateFolderConfirm: (String) -> Unit,
    onRenameFolderClick: (VaultFolder) -> Unit,
    onRenameFolderConfirm: (String, String) -> Unit,
    onDeleteFolderClick: (VaultFolder) -> Unit,
    onDeleteFolderConfirm: () -> Unit,
    onFilterSelected: (VaultFilter) -> Unit,
    onItemClick: (VaultMediaItem) -> Unit,
    onItemLongClick: (VaultMediaItem) -> Unit,
    onEnterSelectionMode: () -> Unit,
    onExitSelectionMode: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onRequestMoveSelected: () -> Unit,
    onRequestMoveSingleItem: (VaultMediaItem) -> Unit,
    onConfirmMoveToFolder: (String, String) -> Unit,
    onRequestUnhide: () -> Unit,
    onRequestDelete: () -> Unit,
    onConfirmUnhide: () -> Unit,
    onConfirmDelete: () -> Unit,
    onUnhideSingleItem: (VaultMediaItem) -> Unit,
    onDeleteSingleItem: (VaultMediaItem) -> Unit,
    onConfirmDeleteSafOriginals: () -> Unit,
    onDismissSafDeleteDialog: () -> Unit,
    onDismissDialogs: () -> Unit,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { VaultImageLoader.get(context) }

    val itemsInFolder = uiState.itemsInCurrentFolder
    val visibleItems = uiState.filteredItems
    val activeFolder = uiState.currentFolder
    val rootLabel = stringResource(R.string.vault_root_name)
    val formattedFolderSize = remember(uiState.totalCurrentFolderBytes) {
        Formatter.formatShortFileSize(context, uiState.totalCurrentFolderBytes)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("vault_screen_root"),
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                if (uiState.isSelectionMode) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onExitSelectionMode,
                                modifier = Modifier.testTag("vault_cancel_select_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = stringResource(R.string.vault_cd_cancel_select),
                                )
                            }
                        },
                        title = {
                            Text(
                                text = stringResource(R.string.vault_selected_count, uiState.selectedIds.size),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.testTag("vault_selected_count_text"),
                            )
                        },
                        actions = {
                            IconButton(
                                onClick = onToggleSelectAll,
                                modifier = Modifier.testTag("vault_select_all_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SelectAll,
                                    contentDescription = stringResource(R.string.vault_cd_select_all),
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        },
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                        ),
                        navigationIcon = {
                            if (activeFolder != null) {
                                IconButton(
                                    onClick = onNavigateUpToRoot,
                                    modifier = Modifier.testTag("vault_folder_back_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.cd_back),
                                    )
                                }
                            }
                        },
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (activeFolder == null) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        border = BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                                        ),
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Outlined.Shield,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                }
                                Column {
                                    Text(
                                        text = activeFolder?.name ?: stringResource(R.string.vault_title),
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("vault_top_title"),
                                    )
                                    Text(
                                        text = if (itemsInFolder.isEmpty()) {
                                            stringResource(R.string.vault_subtitle_hidden)
                                        } else {
                                            "${itemsInFolder.size} items • $formattedFolderSize"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            if (itemsInFolder.isNotEmpty()) {
                                IconButton(
                                    onClick = onEnterSelectionMode,
                                    modifier = Modifier.testTag("vault_select_mode_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckBox,
                                        contentDescription = stringResource(R.string.vault_cd_select_mode),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (activeFolder == null) {
                                IconButton(
                                    onClick = onOpenDisguiseClick,
                                    modifier = Modifier.testTag("vault_disguise_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Apps,
                                        contentDescription = stringResource(R.string.vault_cd_disguise),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = onChangePinClick,
                                    modifier = Modifier.testTag("vault_change_pin_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Key,
                                        contentDescription = stringResource(R.string.vault_cd_settings),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                var folderMenuExpanded by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(
                                        onClick = { folderMenuExpanded = true },
                                        modifier = Modifier.testTag("vault_active_folder_menu"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = stringResource(R.string.cd_folder_options),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = folderMenuExpanded,
                                        onDismissRequest = { folderMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.folder_rename_action)) },
                                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                            onClick = {
                                                folderMenuExpanded = false
                                                onRenameFolderClick(activeFolder)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.folder_delete_action),
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                folderMenuExpanded = false
                                                onDeleteFolderClick(activeFolder)
                                            },
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = onLockClick,
                                modifier = Modifier.testTag("vault_lock_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = stringResource(R.string.vault_cd_lock),
                                    tint = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        },
                    )
                }
            },
            floatingActionButton = {
                AnimatedVisibility(
                    visible = !uiState.isSelectionMode && uiState.busyMode == VaultBusyMode.NONE,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    FloatingActionButton(
                        onClick = onOpenImportSheet,
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.testTag("vault_import_fab"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.vault_cd_import),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = uiState.isSelectionMode,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        tonalElevation = 6.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onRequestMoveSelected,
                                enabled = uiState.selectedIds.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("vault_move_selected_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DriveFileMove,
                                    contentDescription = stringResource(R.string.vault_cd_move),
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.vault_action_move),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }

                            OutlinedButton(
                                onClick = onRequestUnhide,
                                enabled = uiState.selectedIds.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (uiState.selectedIds.isNotEmpty()) {
                                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.secondary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("vault_unhide_selected_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = stringResource(R.string.vault_cd_unhide),
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.vault_action_unhide),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }

                            Button(
                                onClick = onRequestDelete,
                                enabled = uiState.selectedIds.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("vault_delete_selected_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.vault_cd_delete),
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.vault_action_delete),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = 4.dp,
                    bottom = if (uiState.isSelectionMode) 24.dp else 96.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("vault_media_grid"),
            ) {
                // Custom Folders Strip (shown at Root)
                if (activeFolder == null && !uiState.isSelectionMode) {
                    item(
                        key = "folders_header_strip",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "folders_strip",
                    ) {
                        FoldersStripSection(
                            folders = uiState.folders,
                            itemCountProvider = { folderId -> uiState.itemCountInFolder(folderId) },
                            onOpenFolder = onOpenFolder,
                            onCreateFolderClick = onCreateFolderClick,
                            onRenameFolder = onRenameFolderClick,
                            onDeleteFolder = onDeleteFolderClick,
                        )
                    }
                }

                // Filter Strip (when current folder has items)
                if (itemsInFolder.isNotEmpty()) {
                    item(
                        key = "filter_chips_strip",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "filter_strip",
                    ) {
                        val photoCount = itemsInFolder.count { it.mediaType == VaultMediaType.PHOTO }
                        val videoCount = itemsInFolder.count { it.mediaType == VaultMediaType.VIDEO }
                        val fileCount = itemsInFolder.count { it.mediaType == VaultMediaType.FILE }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            item(key = "filter_all") {
                                VaultFilterChip(
                                    label = "${stringResource(R.string.vault_filter_all)} (${itemsInFolder.size})",
                                    selected = uiState.activeFilter == VaultFilter.ALL,
                                    onClick = { onFilterSelected(VaultFilter.ALL) },
                                    tag = "vault_filter_all",
                                )
                            }
                            item(key = "filter_photos") {
                                VaultFilterChip(
                                    label = "${stringResource(R.string.vault_filter_photos)} ($photoCount)",
                                    selected = uiState.activeFilter == VaultFilter.PHOTOS,
                                    onClick = { onFilterSelected(VaultFilter.PHOTOS) },
                                    tag = "vault_filter_photos",
                                )
                            }
                            item(key = "filter_videos") {
                                VaultFilterChip(
                                    label = "${stringResource(R.string.vault_filter_videos)} ($videoCount)",
                                    selected = uiState.activeFilter == VaultFilter.VIDEOS,
                                    onClick = { onFilterSelected(VaultFilter.VIDEOS) },
                                    tag = "vault_filter_videos",
                                )
                            }
                            item(key = "filter_files") {
                                VaultFilterChip(
                                    label = "${stringResource(R.string.vault_filter_files)} ($fileCount)",
                                    selected = uiState.activeFilter == VaultFilter.FILES,
                                    onClick = { onFilterSelected(VaultFilter.FILES) },
                                    tag = "vault_filter_files",
                                )
                            }
                        }
                    }
                }

                // Empty State or Grid Items
                if (visibleItems.isEmpty() && !uiState.isVaultHydrating) {
                    item(
                        key = "empty_folder_state",
                        span = { GridItemSpan(maxLineSpan) },
                        contentType = "empty_state",
                    ) {
                        VaultEmptyState(
                            isFilteredEmpty = itemsInFolder.isNotEmpty(),
                            onImportClick = onOpenImportSheet,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 28.dp),
                        )
                    }
                } else {
                    items(
                        items = visibleItems,
                        key = { it.id },
                        contentType = { it.mediaType },
                    ) { item ->
                        VaultGridTile(
                            item = item,
                            imageLoader = imageLoader,
                            isSelectionMode = uiState.isSelectionMode,
                            isSelected = item.id in uiState.selectedIds,
                            onClick = { onItemClick(item) },
                            onLongClick = { onItemLongClick(item) },
                        )
                    }
                }
            }
        }

        // Busy Progress Overlay
        AnimatedVisibility(
            visible = uiState.busyMode != VaultBusyMode.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.secondary,
                            strokeWidth = 3.dp,
                        )
                        Text(
                            text = when (uiState.busyMode) {
                                VaultBusyMode.IMPORTING -> stringResource(R.string.vault_importing)
                                VaultBusyMode.EXPORTING -> stringResource(R.string.vault_exporting)
                                VaultBusyMode.MOVING -> stringResource(R.string.vault_moving)
                                VaultBusyMode.NONE -> ""
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        // Import ModalBottomSheet
        if (uiState.showImportSheet) {
            ImportMediaBottomSheet(
                folders = uiState.folders,
                selectedTargetFolderId = uiState.importTargetFolderId,
                onSelectTargetFolder = onSelectImportTargetFolder,
                onCreateNewFolderClick = onCreateFolderClick,
                onImportPhotosVideos = onImportPhotosVideos,
                onImportAnyFile = onImportAnyFile,
                onDismiss = onDismissImportSheet,
            )
        }

        // Create Folder Dialog
        if (uiState.showCreateFolderDialog) {
            FolderNameDialog(
                title = stringResource(R.string.folder_create_title),
                initialName = "",
                confirmLabel = stringResource(R.string.action_create),
                onConfirm = onCreateFolderConfirm,
                onDismiss = onDismissDialogs,
            )
        }

        // Rename Folder Dialog
        uiState.renamingFolder?.let { folder ->
            FolderNameDialog(
                title = stringResource(R.string.folder_rename_title),
                initialName = folder.name,
                confirmLabel = stringResource(R.string.action_save),
                onConfirm = { newName -> onRenameFolderConfirm(folder.id, newName) },
                onDismiss = onDismissDialogs,
            )
        }

        // Delete Folder Dialog
        uiState.deletingFolder?.let { folder ->
            DeleteFolderDialog(
                folder = folder,
                itemCount = uiState.itemCountInFolder(folder.id),
                onConfirm = onDeleteFolderConfirm,
                onDismiss = onDismissDialogs,
            )
        }

        // Move Items to Folder Dialog
        if (uiState.showMoveItemsDialog) {
            val sourceFolderId = uiState.singleMoveItem?.folderId ?: uiState.currentFolderId
            MoveToFolderDialog(
                folders = uiState.folders,
                currentFolderId = sourceFolderId,
                onSelectFolder = onConfirmMoveToFolder,
                onCreateNewFolderClick = onCreateFolderClick,
                onDismiss = onDismissDialogs,
            )
        }

        // Inspect Non-Media File Bottom Sheet
        uiState.inspectingFileItem?.let { fileItem ->
            FileDetailBottomSheet(
                item = fileItem,
                folderName = uiState.folderNameById(fileItem.folderId, rootLabel),
                onExportToDownloads = { onUnhideSingleItem(fileItem) },
                onMoveToFolder = { onRequestMoveSingleItem(fileItem) },
                onDeletePermanently = { onDeleteSingleItem(fileItem) },
                onDismiss = onDismissDialogs,
            )
        }

        // SAF Original Document Delete Prompt
        if (uiState.pendingSafDeleteUris.isNotEmpty()) {
            SafDeleteOriginalsDialog(
                count = uiState.pendingSafDeleteUris.size,
                onConfirmDeleteOriginals = onConfirmDeleteSafOriginals,
                onKeepCopies = onDismissSafDeleteDialog,
            )
        }

        // Confirm Unhide Dialog
        if (uiState.showUnhideConfirmDialog) {
            AlertDialog(
                onDismissRequest = onDismissDialogs,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                title = {
                    Text(
                        text = stringResource(R.string.vault_unhide_confirm_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.vault_unhide_confirm_body, uiState.selectedIds.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onConfirmUnhide,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        modifier = Modifier.testTag("dialog_confirm_unhide_button"),
                    ) {
                        Text(stringResource(R.string.action_confirm_unhide))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissDialogs) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }

        // Confirm Permanent Delete Dialog
        if (uiState.showDeleteConfirmDialog) {
            AlertDialog(
                onDismissRequest = onDismissDialogs,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                title = {
                    Text(
                        text = stringResource(R.string.vault_delete_confirm_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.vault_delete_confirm_body, uiState.selectedIds.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onConfirmDelete,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.testTag("dialog_confirm_delete_button"),
                    ) {
                        Text(stringResource(R.string.action_confirm_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissDialogs) {
                        Text(stringResource(R.string.action_cancel))
                    }
                },
            )
        }
    }
}

@Composable
private fun FoldersStripSection(
    folders: List<VaultFolder>,
    itemCountProvider: (String) -> Int,
    onOpenFolder: (String) -> Unit,
    onCreateFolderClick: () -> Unit,
    onRenameFolder: (VaultFolder) -> Unit,
    onDeleteFolder: (VaultFolder) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.folders_section_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
            TextButton(
                onClick = onCreateFolderClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("vault_new_folder_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CreateNewFolder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.folder_new),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        if (folders.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_folders_row"),
            ) {
                items(items = folders, key = { it.id }) { folder ->
                    FolderCard(
                        folder = folder,
                        itemCount = itemCountProvider(folder.id),
                        onClick = { onOpenFolder(folder.id) },
                        onRename = { onRenameFolder(folder) },
                        onDelete = { onDeleteFolder(folder) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: VaultFolder,
    itemCount: Int,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("vault_folder_card_${folder.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.folder_items_count, itemCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.cd_folder_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.folder_rename_action)) },
                        leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.folder_delete_action),
                                color = MaterialTheme.colorScheme.error,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.secondary,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outlineVariant,
            selectedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f),
        ),
        modifier = Modifier.testTag(tag),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultGridTile(
    item: VaultMediaItem,
    imageLoader: ImageLoader,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    val insetPadding by animateDpAsState(
        targetValue = if (isSelected) 5.dp else 0.dp,
        label = "vault_tile_inset",
    )

    val outerShape = RoundedCornerShape(14.dp)
    val innerShape = RoundedCornerShape(if (isSelected) 10.dp else 14.dp)

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(outerShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .testTag("vault_tile_${item.id}"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(insetPadding)
                .clip(innerShape)
                .border(
                    width = if (isSelected) 2.dp else 0.75.dp,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = innerShape,
                ),
        ) {
            when (item.mediaType) {
                VaultMediaType.PHOTO, VaultMediaType.VIDEO -> {
                    // Strict 300x300 downsampling + Coil disk/memory cache + VideoFrameDecoder (0 main-thread disk I/O)
                    val request = remember(item.mediaAbsolutePath, item.mediaType) {
                        ImageRequest.Builder(context)
                            .data(File(item.mediaAbsolutePath))
                            .size(300, 300)
                            .precision(Precision.INEXACT)
                            .scale(Scale.FILL)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .apply {
                                if (item.mediaType == VaultMediaType.VIDEO) {
                                    videoFrameMillis(1_000L)
                                }
                            }
                            .build()
                    }

                    AsyncImage(
                        model = request,
                        imageLoader = imageLoader,
                        contentDescription = if (item.mediaType == VaultMediaType.VIDEO) {
                            stringResource(R.string.cd_vault_video)
                        } else {
                            stringResource(R.string.cd_vault_photo)
                        },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (item.mediaType == VaultMediaType.VIDEO) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)),
                                    ),
                                ),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Black.copy(alpha = 0.68f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_video_play_badge),
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = formatVideoDuration(item.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }

                VaultMediaType.FILE -> {
                    val style = remember(item.id) { resolveFileVisualStyle(item) }
                    val sizeText = remember(item.sizeBytes) {
                        Formatter.formatShortFileSize(context, item.sizeBytes)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(style.tint.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = style.icon,
                                    contentDescription = stringResource(R.string.cd_vault_file),
                                    tint = style.tint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = style.tint.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = style.badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = style.tint,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.originalDisplayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = sizeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.secondary else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultEmptyState(
    isFilteredEmpty: Boolean,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.testTag("vault_empty_state"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 340.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_vault_empty_1796409556755),
                    contentDescription = stringResource(R.string.cd_vault_empty_art),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
                text = stringResource(R.string.vault_empty_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (isFilteredEmpty) {
                    stringResource(R.string.vault_empty_filtered_subtitle)
                } else {
                    stringResource(R.string.vault_empty_subtitle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("vault_empty_subtitle_text"),
            )

            Spacer(modifier = Modifier.height(22.dp))

            Button(
                onClick = onImportClick,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                modifier = Modifier.testTag("vault_empty_import_button"),
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.vault_empty_cta),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

fun formatVideoDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
