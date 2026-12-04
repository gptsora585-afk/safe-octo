package com.example.data

import android.net.Uri
import androidx.compose.runtime.Immutable

enum class VaultMediaType {
    PHOTO,
    VIDEO,
    FILE,
}

enum class VaultFilter {
    ALL,
    PHOTOS,
    VIDEOS,
    FILES,
}

@Immutable
data class VaultFolder(
    val id: String,
    val name: String,
    val dirName: String,
    val createdAtEpochMs: Long,
)

@Immutable
data class VaultMediaItem(
    val id: String,
    val vaultFileName: String,
    val folderId: String,
    val mediaAbsolutePath: String,
    val originalDisplayName: String,
    val mimeType: String,
    val fileExtension: String,
    val mediaType: VaultMediaType,
    val sizeBytes: Long,
    val durationMs: Long,
    val addedAtEpochMs: Long,
)

@Immutable
data class VaultSnapshot(
    val folders: List<VaultFolder> = emptyList(),
    val items: List<VaultMediaItem> = emptyList(),
)

data class VaultImportResult(
    val importedItems: List<VaultMediaItem>,
    val deletableMediaStoreUris: List<Uri>,
    val deletableSafDocumentUris: List<Uri>,
    val hadSourceUrisOutsideDeleteScope: Boolean,
)

data class VaultExportResult(
    val exportedCount: Int,
    val failedCount: Int,
)

const val ROOT_FOLDER_ID: String = ""
