package com.pocket.dev.data

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.pocket.dev.model.DocxTextExtractor
import com.pocket.dev.model.StorageFileClassifier
import com.pocket.dev.model.StoragePreviewKind
import java.io.FileNotFoundException
import java.io.InputStream

/** One SAF browser entry (folder or file) under the granted document tree. */
data class StorageEntry(
    val uri: Uri,
    val documentId: String,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String?,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
) {
    val previewKind: StoragePreviewKind
        get() = if (isDirectory) StoragePreviewKind.UNSUPPORTED
        else StorageFileClassifier.previewKind(name, mimeType)
}

/**
 * Read-only SAF browser over a user-granted document tree.
 *
 * Uses [DocumentsContract] directly (platform API, no extra dependency).
 * Every operation is fail-safe: a revoked grant surfaces as an empty list or
 * a null read, never an exception into the UI.
 */
class StorageBrowser(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    fun childrenOf(treeUri: Uri, parentDocumentId: String?, limit: Int = MAX_ENTRIES): List<StorageEntry> {
        val documentId = parentDocumentId ?: DocumentsContract.getTreeDocumentId(treeUri)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val entries = mutableListOf<StorageEntry>()
        runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && entries.size < limit) {
                    val entry = cursor.toEntry(treeUri) ?: continue
                    entries += entry
                }
            }
        }
        return entries.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    }

    fun documentName(uri: Uri): String? {
        val documentId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull() ?: return null
        val queryUri = DocumentsContract.buildDocumentUriUsingTree(uri, documentId)
        return runCatching {
            resolver.query(
                queryUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
    }

    /** Reads up to [maxBytes] of a file; null when unreadable or too large to be useful. */
    fun readText(uri: Uri, maxBytes: Int = MAX_TEXT_BYTES): String? {
        val bytes = readBytes(uri, maxBytes + 1) ?: return null
        if (bytes.size > maxBytes) return null
        return runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull()
    }

    fun readBytes(uri: Uri, maxBytes: Int): ByteArray? = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(maxBytes)
            var read = 0
            while (read < maxBytes) {
                val chunk = input.read(buffer, read, maxBytes - read)
                if (chunk < 0) break
                read += chunk
            }
            if (read == 0) null else buffer.copyOf(read)
        } ?: throw FileNotFoundException("unreadable")
    }.getOrNull()

    fun readDocxText(uri: Uri): String? {
        val bytes = readBytes(uri, MAX_DOCX_BYTES) ?: return null
        return DocxTextExtractor.extract(bytes)
    }

    /** Decodes a downsampled bitmap for the image preview; null on failure. */
    fun loadBitmap(uri: Uri, maxDimension: Int = 1024): Bitmap? = runCatching {
        resolver.openInputStream(uri)?.use { input ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeStream(input, null, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > maxDimension || bounds.outHeight / sample > maxDimension) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeStream(input, null, options)
        }
    }.getOrNull()

    fun openFileDescriptor(uri: Uri): ParcelFileDescriptor? =
        runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()

    fun openStream(uri: Uri): InputStream? =
        runCatching { resolver.openInputStream(uri) }.getOrNull()

    private fun Cursor.toEntry(treeUri: Uri): StorageEntry? {
        val documentId = getString(0) ?: return null
        val name = getString(1) ?: return null
        val mimeType = getString(2)
        val size = if (isNull(3)) -1L else getLong(3)
        val modified = if (isNull(4)) 0L else getLong(4)
        return StorageEntry(
            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId),
            documentId = documentId,
            name = name,
            isDirectory = mimeType == DocumentsContract.Document.MIME_TYPE_DIR,
            mimeType = mimeType,
            sizeBytes = size,
            lastModifiedMillis = modified,
        )
    }

    companion object {
        const val MAX_ENTRIES = 500
        const val MAX_TEXT_BYTES = 512 * 1024
        const val MAX_DOCX_BYTES = 4 * 1024 * 1024
    }
}
