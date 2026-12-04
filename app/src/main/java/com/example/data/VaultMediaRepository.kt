package com.example.data

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class VaultMediaRepository(private val context: Context) {

    private val indexMutex = Mutex()

    @Volatile
    private var cachedSnapshot: VaultSnapshot? = null

    private fun ensureVaultDirIo(): File {
        val dir = File(context.filesDir, VAULT_DIR_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val noMedia = File(dir, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
        return dir
    }

    private fun ensureFolderDirIo(vaultRoot: File, folder: VaultFolder?): File {
        if (folder == null) return vaultRoot
        val sub = File(vaultRoot, folder.dirName)
        if (!sub.exists()) {
            sub.mkdirs()
        }
        val noMedia = File(sub, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
        return sub
    }

    suspend fun loadSnapshot(forceReload: Boolean = false): VaultSnapshot = withContext(Dispatchers.IO) {
        if (!forceReload) {
            cachedSnapshot?.let { return@withContext it }
        }
        indexMutex.withLock {
            if (!forceReload) {
                cachedSnapshot?.let { return@withLock it }
            }
            val vaultRoot = ensureVaultDirIo()
            val snapshot = readIndexOrMigrateLocked(vaultRoot)
            // Prune entries whose underlying files no longer exist on disk
            val validItems = snapshot.items
                .filter { File(it.mediaAbsolutePath).exists() }
                .sortedByDescending { it.addedAtEpochMs }
            val cleaned = VaultSnapshot(
                folders = snapshot.folders.sortedBy { it.name.lowercase(Locale.US) },
                items = validItems,
            )
            if (validItems.size != snapshot.items.size) {
                writeIndexLocked(vaultRoot, cleaned)
            }
            cachedSnapshot = cleaned
            cleaned
        }
    }

    suspend fun createFolder(rawName: String): Result<VaultFolder> = withContext(Dispatchers.IO) {
        val trimmed = rawName.trim().take(40)
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Folder name cannot be empty"))
        }
        indexMutex.withLock {
            val vaultRoot = ensureVaultDirIo()
            val current = readIndexOrMigrateLocked(vaultRoot)
            if (current.folders.any { it.name.equals(trimmed, ignoreCase = true) }) {
                return@withLock Result.failure(IllegalStateException("A folder with this name already exists"))
            }
            val id = UUID.randomUUID().toString()
            val slug = buildSafeDirSlug(trimmed, id)
            val folder = VaultFolder(
                id = id,
                name = trimmed,
                dirName = slug,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            ensureFolderDirIo(vaultRoot, folder)
            val updated = current.copy(
                folders = (current.folders + folder).sortedBy { it.name.lowercase(Locale.US) },
            )
            writeIndexLocked(vaultRoot, updated)
            cachedSnapshot = updated
            Result.success(folder)
        }
    }

    suspend fun renameFolder(folderId: String, newRawName: String): Result<VaultFolder> =
        withContext(Dispatchers.IO) {
            val trimmed = newRawName.trim().take(40)
            if (trimmed.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Folder name cannot be empty"))
            }
            indexMutex.withLock {
                val vaultRoot = ensureVaultDirIo()
                val current = readIndexOrMigrateLocked(vaultRoot)
                val target = current.folders.firstOrNull { it.id == folderId }
                    ?: return@withLock Result.failure(IllegalArgumentException("Folder not found"))
                if (current.folders.any { it.id != folderId && it.name.equals(trimmed, ignoreCase = true) }) {
                    return@withLock Result.failure(IllegalStateException("A folder with this name already exists"))
                }
                val renamedFolder = target.copy(name = trimmed)
                val updatedFolders = current.folders
                    .map { if (it.id == folderId) renamedFolder else it }
                    .sortedBy { it.name.lowercase(Locale.US) }
                val updated = current.copy(folders = updatedFolders)
                writeIndexLocked(vaultRoot, updated)
                cachedSnapshot = updated
                Result.success(renamedFolder)
            }
        }

    suspend fun deleteFolder(folderId: String): VaultSnapshot = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            val vaultRoot = ensureVaultDirIo()
            val current = readIndexOrMigrateLocked(vaultRoot)
            val target = current.folders.firstOrNull { it.id == folderId }
                ?: return@withLock current

            // Delete all files inside this folder and the physical subdirectory
            current.items
                .filter { it.folderId == folderId }
                .forEach { File(it.mediaAbsolutePath).delete() }

            val physicalDir = File(vaultRoot, target.dirName)
            if (physicalDir.exists()) {
                physicalDir.deleteRecursively()
            }

            val updated = VaultSnapshot(
                folders = current.folders.filterNot { it.id == folderId },
                items = current.items.filterNot { it.folderId == folderId },
            )
            writeIndexLocked(vaultRoot, updated)
            cachedSnapshot = updated
            updated
        }
    }

    suspend fun moveItemsToFolder(
        itemIds: Set<String>,
        targetFolderId: String,
    ): Pair<Int, VaultSnapshot> = withContext(Dispatchers.IO) {
        indexMutex.withLock {
            val vaultRoot = ensureVaultDirIo()
            val current = readIndexOrMigrateLocked(vaultRoot)
            val targetFolder = if (targetFolderId == ROOT_FOLDER_ID) {
                null
            } else {
                current.folders.firstOrNull { it.id == targetFolderId }
            }
            val destDir = ensureFolderDirIo(vaultRoot, targetFolder)
            val effectiveFolderId = targetFolder?.id ?: ROOT_FOLDER_ID

            var movedCount = 0
            val updatedItems = current.items.map { item ->
                if (item.id !in itemIds || item.folderId == effectiveFolderId) {
                    item
                } else {
                    val srcFile = File(item.mediaAbsolutePath)
                    val destFile = File(destDir, item.vaultFileName)
                    val movedOk = moveFileSafelyIo(srcFile, destFile)
                    if (movedOk) {
                        movedCount++
                        item.copy(
                            folderId = effectiveFolderId,
                            mediaAbsolutePath = destFile.absolutePath,
                        )
                    } else {
                        item
                    }
                }
            }
            val updated = current.copy(items = updatedItems)
            if (movedCount > 0) {
                writeIndexLocked(vaultRoot, updated)
                cachedSnapshot = updated
            }
            movedCount to updated
        }
    }

    suspend fun importFromUris(
        uris: List<Uri>,
        targetFolderId: String,
        isFromSafPicker: Boolean,
    ): VaultImportResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val imported = mutableListOf<VaultMediaItem>()
        val deletableMediaUris = mutableListOf<Uri>()
        val deletableSafUris = mutableListOf<Uri>()
        var hadUnmappedUris = false

        val vaultRoot = ensureVaultDirIo()
        val targetFolder = indexMutex.withLock {
            val snap = readIndexOrMigrateLocked(vaultRoot)
            if (targetFolderId == ROOT_FOLDER_ID) null else snap.folders.firstOrNull { it.id == targetFolderId }
        }
        val destDir = ensureFolderDirIo(vaultRoot, targetFolder)
        val effectiveFolderId = targetFolder?.id ?: ROOT_FOLDER_ID

        for (sourceUri in uris) {
            val rawName = queryDisplayNameIo(sourceUri)
            val mimeType = resolver.getType(sourceUri)
                ?: inferMimeFromNameOrUri(rawName, sourceUri)
            val mediaType = classifyMediaType(mimeType, rawName)
            val originalName = rawName ?: generateFallbackName(mediaType, mimeType)
            val extension = resolveExtension(originalName, mimeType, mediaType)

            val id = UUID.randomUUID().toString()
            val vaultFileName = if (extension.isNotBlank()) "$id.$extension" else id
            val destFile = File(destDir, vaultFileName)

            val copiedBytes = streamUriToPrivateFileIo(sourceUri, destFile)
            if (copiedBytes <= 0L) {
                destFile.delete()
                continue
            }

            val durationMs = if (mediaType == VaultMediaType.VIDEO) {
                extractVideoDurationMsIo(destFile)
            } else {
                0L
            }

            val item = VaultMediaItem(
                id = id,
                vaultFileName = vaultFileName,
                folderId = effectiveFolderId,
                mediaAbsolutePath = destFile.absolutePath,
                originalDisplayName = originalName,
                mimeType = mimeType,
                fileExtension = extension.uppercase(Locale.US),
                mediaType = mediaType,
                sizeBytes = copiedBytes,
                durationMs = durationMs,
                addedAtEpochMs = System.currentTimeMillis(),
            )
            imported.add(item)

            if (isFromSafPicker) {
                if (canDeleteSafDocumentIo(sourceUri)) {
                    deletableSafUris.add(sourceUri)
                } else {
                    val mediaUri = resolveDeletableMediaStoreUriIo(sourceUri, mediaType)
                    if (mediaUri != null) {
                        deletableMediaUris.add(mediaUri)
                    } else {
                        hadUnmappedUris = true
                    }
                }
            } else {
                val resolvedMediaUri = resolveDeletableMediaStoreUriIo(sourceUri, mediaType)
                if (resolvedMediaUri != null) {
                    deletableMediaUris.add(resolvedMediaUri)
                } else {
                    hadUnmappedUris = true
                }
            }
        }

        if (imported.isNotEmpty()) {
            indexMutex.withLock {
                val current = readIndexOrMigrateLocked(vaultRoot)
                val updated = current.copy(
                    items = (imported + current.items).sortedByDescending { it.addedAtEpochMs },
                )
                writeIndexLocked(vaultRoot, updated)
                cachedSnapshot = updated
            }
        }

        VaultImportResult(
            importedItems = imported,
            deletableMediaStoreUris = deletableMediaUris,
            deletableSafDocumentUris = deletableSafUris,
            hadSourceUrisOutsideDeleteScope = hadUnmappedUris,
        )
    }

    suspend fun createDeleteRequestPendingIntent(uris: List<Uri>): PendingIntent? =
        withContext(Dispatchers.IO) {
            if (uris.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@withContext null
            runCatching {
                MediaStore.createDeleteRequest(context.contentResolver, uris)
            }.getOrNull()
        }

    suspend fun deleteSafDocuments(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (uri in uris) {
            val ok = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }.getOrDefault(false)
            if (ok) deleted++
        }
        deleted
    }

    suspend fun deleteOriginalsLegacy(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return@withContext 0
        var deleted = 0
        for (uri in uris) {
            runCatching {
                val rows = context.contentResolver.delete(uri, null, null)
                if (rows > 0) deleted++
            }
        }
        deleted
    }

    suspend fun exportAndUnhide(items: List<VaultMediaItem>): VaultExportResult =
        withContext(Dispatchers.IO) {
            var exportedCount = 0
            var failedCount = 0
            val successfullyExportedIds = mutableSetOf<String>()

            for (item in items) {
                val sourceFile = File(item.mediaAbsolutePath)
                if (!sourceFile.exists()) {
                    failedCount++
                    continue
                }
                val exported = exportSingleFileToPublicStorageIo(sourceFile, item)
                if (exported) {
                    exportedCount++
                    successfullyExportedIds.add(item.id)
                    sourceFile.delete()
                } else {
                    failedCount++
                }
            }

            if (successfullyExportedIds.isNotEmpty()) {
                indexMutex.withLock {
                    val vaultRoot = ensureVaultDirIo()
                    val current = readIndexOrMigrateLocked(vaultRoot)
                    val updated = current.copy(
                        items = current.items.filterNot { it.id in successfullyExportedIds },
                    )
                    writeIndexLocked(vaultRoot, updated)
                    cachedSnapshot = updated
                }
            }

            VaultExportResult(exportedCount = exportedCount, failedCount = failedCount)
        }

    suspend fun deletePermanently(items: List<VaultMediaItem>): VaultSnapshot =
        withContext(Dispatchers.IO) {
            val idsToDelete = items.map { it.id }.toSet()
            for (item in items) {
                File(item.mediaAbsolutePath).delete()
            }
            indexMutex.withLock {
                val vaultRoot = ensureVaultDirIo()
                val current = readIndexOrMigrateLocked(vaultRoot)
                val updated = current.copy(
                    items = current.items.filterNot { it.id in idsToDelete },
                )
                writeIndexLocked(vaultRoot, updated)
                cachedSnapshot = updated
                updated
            }
        }

    /**
     * Zero-OOM 64KB chunked buffered streaming for files of any size (including 4GB+ videos).
     */
    private fun streamCopyBuffered(input: InputStream, output: OutputStream): Long {
        val bufferedIn = BufferedInputStream(input, STREAM_BUFFER_BYTES)
        val bufferedOut = BufferedOutputStream(output, STREAM_BUFFER_BYTES)
        val chunk = ByteArray(STREAM_BUFFER_BYTES)
        var totalBytes = 0L
        while (true) {
            val bytesRead = bufferedIn.read(chunk)
            if (bytesRead == -1) break
            bufferedOut.write(chunk, 0, bytesRead)
            totalBytes += bytesRead
        }
        bufferedOut.flush()
        return totalBytes
    }

    private fun streamUriToPrivateFileIo(sourceUri: Uri, destFile: File): Long {
        return runCatching {
            val input = context.contentResolver.openInputStream(sourceUri) ?: return 0L
            input.use { inStream ->
                FileOutputStream(destFile).use { outStream ->
                    streamCopyBuffered(inStream, outStream)
                }
            }
        }.getOrDefault(0L)
    }

    private fun moveFileSafelyIo(src: File, dest: File): Boolean {
        if (!src.exists()) return false
        if (src.absolutePath == dest.absolutePath) return true
        if (src.renameTo(dest)) return true
        return runCatching {
            FileInputStream(src).use { inStream ->
                FileOutputStream(dest).use { outStream ->
                    streamCopyBuffered(inStream, outStream)
                }
            }
            src.delete()
            true
        }.getOrElse {
            dest.delete()
            false
        }
    }

    private fun exportSingleFileToPublicStorageIo(sourceFile: File, item: VaultMediaItem): Boolean {
        val resolver = context.contentResolver
        val safeDisplayName = sanitizeExportName(item.originalDisplayName, item.vaultFileName)

        return runCatching {
            when (item.mediaType) {
                VaultMediaType.PHOTO -> exportViaMediaStoreIo(
                    sourceFile = sourceFile,
                    displayName = safeDisplayName,
                    mimeType = item.mimeType,
                    collectionApi29Plus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    },
                    legacyCollection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    relativeDir = "${Environment.DIRECTORY_PICTURES}/CalcVault",
                    legacyPublicDirType = Environment.DIRECTORY_PICTURES,
                )

                VaultMediaType.VIDEO -> exportViaMediaStoreIo(
                    sourceFile = sourceFile,
                    displayName = safeDisplayName,
                    mimeType = item.mimeType,
                    collectionApi29Plus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    } else {
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    },
                    legacyCollection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    relativeDir = "${Environment.DIRECTORY_MOVIES}/CalcVault",
                    legacyPublicDirType = Environment.DIRECTORY_MOVIES,
                )

                VaultMediaType.FILE -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        exportViaMediaStoreIo(
                            sourceFile = sourceFile,
                            displayName = safeDisplayName,
                            mimeType = item.mimeType,
                            collectionApi29Plus = MediaStore.Downloads.getContentUri(
                                MediaStore.VOLUME_EXTERNAL_PRIMARY,
                            ),
                            legacyCollection = MediaStore.Files.getContentUri("external"),
                            relativeDir = "${Environment.DIRECTORY_DOWNLOADS}/CalcVault",
                            legacyPublicDirType = Environment.DIRECTORY_DOWNLOADS,
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        val downloadsRoot = Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS,
                        )
                        val targetDir = File(downloadsRoot, "CalcVault").apply { mkdirs() }
                        val targetFile = File(targetDir, safeDisplayName)
                        FileInputStream(sourceFile).use { inStream ->
                            FileOutputStream(targetFile).use { outStream ->
                                streamCopyBuffered(inStream, outStream)
                            }
                        }
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(targetFile.absolutePath),
                            arrayOf(item.mimeType),
                            null,
                        )
                        true
                    }
                }
            }
        }.getOrDefault(false)
    }

    private fun exportViaMediaStoreIo(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        collectionApi29Plus: Uri,
        legacyCollection: Uri,
        relativeDir: String,
        legacyPublicDirType: String,
    ): Boolean {
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val insertedUri = resolver.insert(collectionApi29Plus, values) ?: return false
            try {
                resolver.openOutputStream(insertedUri)?.use { outStream ->
                    FileInputStream(sourceFile).use { inStream ->
                        streamCopyBuffered(inStream, outStream)
                    }
                } ?: run {
                    resolver.delete(insertedUri, null, null)
                    return false
                }
                val publishValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(insertedUri, publishValues, null, null)
                true
            } catch (_: Exception) {
                resolver.delete(insertedUri, null, null)
                false
            }
        } else {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            }
            val insertedUri = resolver.insert(legacyCollection, values)
            if (insertedUri != null) {
                resolver.openOutputStream(insertedUri)?.use { outStream ->
                    FileInputStream(sourceFile).use { inStream ->
                        streamCopyBuffered(inStream, outStream)
                    }
                } ?: return false
                true
            } else {
                @Suppress("DEPRECATION")
                val publicRoot = Environment.getExternalStoragePublicDirectory(legacyPublicDirType)
                val targetDir = File(publicRoot, "CalcVault").apply { mkdirs() }
                val targetFile = File(targetDir, displayName)
                FileInputStream(sourceFile).use { inStream ->
                    FileOutputStream(targetFile).use { outStream ->
                        streamCopyBuffered(inStream, outStream)
                    }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf(mimeType),
                    null,
                )
                true
            }
        }
    }

    private fun canDeleteSafDocumentIo(uri: Uri): Boolean {
        if (!DocumentsContract.isDocumentUri(context, uri)) return false
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                    if (idx >= 0) {
                        val flags = cursor.getInt(idx)
                        (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
                    } else false
                } else false
            } ?: false
        }.getOrDefault(false)
    }

    private fun resolveDeletableMediaStoreUriIo(uri: Uri, mediaType: VaultMediaType): Uri? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mapped = runCatching {
                MediaStore.getMediaUri(context, uri)
            }.getOrNull()
            if (mapped != null) return mapped
        }
        val uriString = uri.toString()
        if (uri.authority == MediaStore.AUTHORITY) {
            if (!uriString.contains("/picker", ignoreCase = true)) {
                return uri
            }
            val localMediaId = uri.lastPathSegment?.toLongOrNull()
            if (localMediaId != null && uriString.contains("photopicker", ignoreCase = true)) {
                val baseUri = when (mediaType) {
                    VaultMediaType.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    VaultMediaType.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    VaultMediaType.FILE -> MediaStore.Files.getContentUri("external")
                }
                return ContentUris.withAppendedId(baseUri, localMediaId)
            }
        }
        return null
    }

    private fun extractVideoDurationMsIo(videoFile: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun queryDisplayNameIo(uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()

    private fun inferMimeFromNameOrUri(displayName: String?, uri: Uri): String {
        val ext = displayName?.substringAfterLast('.', "")?.lowercase(Locale.US)
            ?.takeIf { it.isNotBlank() && it != displayName.lowercase(Locale.US) }
            ?: MimeTypeMap.getFileExtensionFromUrl(uri.toString())?.lowercase(Locale.US)
        if (!ext.isNullOrBlank()) {
            val guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            if (!guessed.isNullOrBlank()) return guessed
        }
        return "application/octet-stream"
    }

    private fun classifyMediaType(mimeType: String, displayName: String?): VaultMediaType {
        if (mimeType.startsWith("image/", ignoreCase = true)) return VaultMediaType.PHOTO
        if (mimeType.startsWith("video/", ignoreCase = true)) return VaultMediaType.VIDEO
        val ext = displayName?.substringAfterLast('.', "")?.lowercase(Locale.US) ?: ""
        return when (ext) {
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp" -> VaultMediaType.PHOTO
            "mp4", "mkv", "mov", "webm", "3gp", "m4v", "avi" -> VaultMediaType.VIDEO
            else -> VaultMediaType.FILE
        }
    }

    private fun resolveExtension(
        displayName: String,
        mimeType: String,
        mediaType: VaultMediaType,
    ): String {
        val fromName = if (displayName.contains('.')) {
            displayName.substringAfterLast('.', "")
                .lowercase(Locale.US)
                .filter { it.isLetterOrDigit() }
                .take(8)
        } else ""
        if (fromName.isNotBlank()) return fromName

        val fromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
        if (!fromMime.isNullOrBlank()) return fromMime.lowercase(Locale.US)

        return when (mediaType) {
            VaultMediaType.PHOTO -> "jpg"
            VaultMediaType.VIDEO -> "mp4"
            VaultMediaType.FILE -> "bin"
        }
    }

    private fun generateFallbackName(mediaType: VaultMediaType, mimeType: String): String {
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            ?: when (mediaType) {
                VaultMediaType.PHOTO -> "jpg"
                VaultMediaType.VIDEO -> "mp4"
                VaultMediaType.FILE -> "bin"
            }
        val prefix = when (mediaType) {
            VaultMediaType.PHOTO -> "IMG"
            VaultMediaType.VIDEO -> "VID"
            VaultMediaType.FILE -> "FILE"
        }
        return "${prefix}_${System.currentTimeMillis()}.$ext"
    }

    private fun sanitizeExportName(originalName: String, fallbackFileName: String): String {
        val cleaned = originalName
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .trim()
        return if (cleaned.isNotBlank()) cleaned else fallbackFileName
    }

    private fun buildSafeDirSlug(name: String, id: String): String {
        val base = name.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(20)
            .ifBlank { "folder" }
        return "dir_${base}_${id.take(6)}"
    }

    private fun readIndexOrMigrateLocked(vaultRoot: File): VaultSnapshot {
        val v2File = File(vaultRoot, INDEX_V2_FILE_NAME)
        if (v2File.exists()) {
            return parseV2Index(vaultRoot, v2File)
        }
        val legacyFile = File(vaultRoot, LEGACY_INDEX_FILE_NAME)
        if (legacyFile.exists()) {
            val migrated = parseLegacyIndex(vaultRoot, legacyFile)
            writeIndexLocked(vaultRoot, migrated)
            legacyFile.delete()
            return migrated
        }
        return VaultSnapshot()
    }

    private fun parseV2Index(vaultRoot: File, file: File): VaultSnapshot {
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val foldersArr = root.optJSONArray("folders") ?: JSONArray()
            val folders = buildList {
                for (i in 0 until foldersArr.length()) {
                    val obj = foldersArr.getJSONObject(i)
                    add(
                        VaultFolder(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            dirName = obj.getString("dirName"),
                            createdAtEpochMs = obj.optLong("createdAtEpochMs", 0L),
                        ),
                    )
                }
            }
            val folderDirMap = folders.associate { it.id to it.dirName }

            val itemsArr = root.optJSONArray("items") ?: JSONArray()
            val items = buildList {
                for (i in 0 until itemsArr.length()) {
                    val obj = itemsArr.getJSONObject(i)
                    val type = runCatching {
                        VaultMediaType.valueOf(obj.getString("mediaType"))
                    }.getOrDefault(VaultMediaType.FILE)
                    val folderId = obj.optString("folderId", ROOT_FOLDER_ID)
                    val vaultFileName = obj.getString("vaultFileName")
                    val resolvedFile = if (folderId.isNotBlank() && folderDirMap.containsKey(folderId)) {
                        File(File(vaultRoot, folderDirMap.getValue(folderId)), vaultFileName)
                    } else {
                        File(vaultRoot, vaultFileName)
                    }
                    val displayName = obj.getString("originalDisplayName")
                    val ext = obj.optString("fileExtension").ifBlank {
                        displayName.substringAfterLast('.', "").uppercase(Locale.US).take(8)
                    }
                    add(
                        VaultMediaItem(
                            id = obj.getString("id"),
                            vaultFileName = vaultFileName,
                            folderId = if (folderDirMap.containsKey(folderId)) folderId else ROOT_FOLDER_ID,
                            mediaAbsolutePath = resolvedFile.absolutePath,
                            originalDisplayName = displayName,
                            mimeType = obj.optString("mimeType", "application/octet-stream"),
                            fileExtension = ext,
                            mediaType = type,
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            durationMs = obj.optLong("durationMs", 0L),
                            addedAtEpochMs = obj.optLong("addedAtEpochMs", 0L),
                        ),
                    )
                }
            }
            VaultSnapshot(folders = folders, items = items)
        }.getOrDefault(VaultSnapshot())
    }

    private fun parseLegacyIndex(vaultRoot: File, legacyFile: File): VaultSnapshot {
        return runCatching {
            val arr = JSONArray(legacyFile.readText(Charsets.UTF_8))
            val items = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val type = runCatching {
                        VaultMediaType.valueOf(obj.getString("mediaType"))
                    }.getOrDefault(VaultMediaType.PHOTO)
                    val vaultFileName = obj.getString("vaultFileName")
                    val displayName = obj.getString("originalDisplayName")
                    add(
                        VaultMediaItem(
                            id = obj.getString("id"),
                            vaultFileName = vaultFileName,
                            folderId = ROOT_FOLDER_ID,
                            mediaAbsolutePath = File(vaultRoot, vaultFileName).absolutePath,
                            originalDisplayName = displayName,
                            mimeType = obj.optString("mimeType", "image/jpeg"),
                            fileExtension = displayName.substringAfterLast('.', "").uppercase(Locale.US).take(8),
                            mediaType = type,
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            durationMs = obj.optLong("durationMs", 0L),
                            addedAtEpochMs = obj.optLong("addedAtEpochMs", 0L),
                        ),
                    )
                }
            }
            VaultSnapshot(folders = emptyList(), items = items)
        }.getOrDefault(VaultSnapshot())
    }

    private fun writeIndexLocked(vaultRoot: File, snapshot: VaultSnapshot) {
        val foldersArr = JSONArray()
        for (folder in snapshot.folders) {
            foldersArr.put(
                JSONObject().apply {
                    put("id", folder.id)
                    put("name", folder.name)
                    put("dirName", folder.dirName)
                    put("createdAtEpochMs", folder.createdAtEpochMs)
                },
            )
        }
        val itemsArr = JSONArray()
        for (item in snapshot.items) {
            itemsArr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("vaultFileName", item.vaultFileName)
                    put("folderId", item.folderId)
                    put("originalDisplayName", item.originalDisplayName)
                    put("mimeType", item.mimeType)
                    put("fileExtension", item.fileExtension)
                    put("mediaType", item.mediaType.name)
                    put("sizeBytes", item.sizeBytes)
                    put("durationMs", item.durationMs)
                    put("addedAtEpochMs", item.addedAtEpochMs)
                },
            )
        }
        val rootObj = JSONObject().apply {
            put("version", 2)
            put("folders", foldersArr)
            put("items", itemsArr)
        }
        val tmpFile = File(vaultRoot, "$INDEX_V2_FILE_NAME.tmp")
        tmpFile.writeText(rootObj.toString(), Charsets.UTF_8)
        val target = File(vaultRoot, INDEX_V2_FILE_NAME)
        if (target.exists()) target.delete()
        tmpFile.renameTo(target)
    }

    companion object {
        const val VAULT_DIR_NAME = "vault_media"
        private const val INDEX_V2_FILE_NAME = ".vault_index_v2.json"
        private const val LEGACY_INDEX_FILE_NAME = ".vault_index.json"
        private const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
