package com.lingyin.player.data.importer

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.lingyin.player.data.db.MusicDao
import com.lingyin.player.data.db.SongEntity
import com.lingyin.player.data.model.ImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

class LocalMusicImporter(
    private val context: Context,
    private val dao: MusicDao
) {

    private val audioExtensions = setOf(
        "mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma", "ape", "alac", "aiff", "amr"
    )

    suspend fun importFiles(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        var imported = 0
        var skipped = 0

        for (uri in uris) {
            takePersistableReadPermission(uri)
            val existing = dao.getSongByUri(uri.toString())
            if (existing != null) {
                skipped++
                continue
            }
            val song = extractSongEntity(uri = uri, lrcUri = null, fallbackName = null, fallbackSize = null)
            if (song != null && dao.insertSong(song) != -1L) {
                imported++
            } else {
                skipped++
            }
        }
        ImportResult(importedCount = imported, skippedCount = skipped, lyricsMatchedCount = 0)
    }

    suspend fun importFolder(treeUri: Uri): ImportResult = withContext(Dispatchers.IO) {
        takePersistableReadPermission(treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext ImportResult(0, 0, 0)

        var imported = 0
        var skipped = 0
        var lyricsMatched = 0

        suspend fun scanDir(dir: DocumentFile) {
            val children = dir.listFiles()
            val lrcMap = mutableMapOf<String, Uri>()
            val audioFiles = mutableListOf<DocumentFile>()

            for (child in children) {
                if (child.isDirectory) {
                    scanDir(child)
                } else if (child.isFile) {
                    val name = child.name ?: continue
                    val ext = name.substringAfterLast('.', "").lowercase()
                    if (ext == "lrc") {
                        val base = name.substringBeforeLast('.').lowercase()
                        lrcMap[base] = child.uri
                    } else if (isAudioFile(name, child.type)) {
                        audioFiles.add(child)
                    }
                }
            }

            for (audio in audioFiles) {
                val fileName = audio.name ?: continue
                val baseName = fileName.substringBeforeLast('.').lowercase()
                val matchedLrc = lrcMap[baseName]?.toString()

                val existing = dao.getSongByUri(audio.uri.toString())
                if (existing != null) {
                    if (existing.lrcUri == null && matchedLrc != null) {
                        dao.updateLrcUri(existing.id, matchedLrc)
                        lyricsMatched++
                    }
                    skipped++
                    continue
                }

                val song = extractSongEntity(
                    uri = audio.uri,
                    lrcUri = matchedLrc,
                    fallbackName = fileName,
                    fallbackSize = audio.length()
                )
                if (song != null && dao.insertSong(song) != -1L) {
                    imported++
                    if (matchedLrc != null) lyricsMatched++
                } else {
                    skipped++
                }
            }
        }

        scanDir(root)
        ImportResult(importedCount = imported, skippedCount = skipped, lyricsMatchedCount = lyricsMatched)
    }

    suspend fun scanMediaStore(): ImportResult = withContext(Dispatchers.IO) {
        var imported = 0
        var skipped = 0
        var lyricsMatched = 0

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 5000"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)

            while (cursor.moveToNext()) {
                val mediaId = cursor.getLong(idCol)
                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    mediaId
                )
                val uriStr = contentUri.toString()
                if (dao.getSongByUri(uriStr) != null) {
                    skipped++
                    continue
                }

                val displayName = cursor.getString(nameCol) ?: "未知歌曲"
                val rawTitle = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                val rawArtist = cursor.getString(artistCol)?.takeIf {
                    it.isNotBlank() && !it.equals("<unknown>", ignoreCase = true)
                }
                val (parsedArtist, parsedTitle) = parseFileName(displayName)

                val artworkPath = extractArtworkOnly(contentUri)
                val song = SongEntity(
                    uri = uriStr,
                    title = rawTitle ?: parsedTitle,
                    artist = rawArtist ?: parsedArtist,
                    album = cursor.getString(albumCol)?.takeIf { it.isNotBlank() } ?: "未知专辑",
                    durationMs = cursor.getLong(durationCol).coerceAtLeast(0L),
                    artworkPath = artworkPath,
                    lrcUri = null,
                    fileSize = cursor.getLong(sizeCol).coerceAtLeast(0L),
                    mimeType = cursor.getString(mimeCol)
                )
                if (dao.insertSong(song) != -1L) {
                    imported++
                } else {
                    skipped++
                }
            }
        }

        ImportResult(importedCount = imported, skippedCount = skipped, lyricsMatchedCount = lyricsMatched)
    }

    suspend fun saveCustomBackground(sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val skinsDir = File(context.filesDir, "skins").apply { mkdirs() }
            // Read bounds first to safely downsample huge gallery photos
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, boundsOpts)
            }
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return@withContext null

            val maxDim = 1600
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = context.contentResolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return@withContext null

            // Clean up previous custom background files
            skinsDir.listFiles()?.forEach { it.delete() }

            val outFile = File(skinsDir, "custom_bg_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, fos)
            }
            bitmap.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    fun deleteCustomBackgroundFiles() {
        val skinsDir = File(context.filesDir, "skins")
        skinsDir.listFiles()?.forEach { it.delete() }
    }

    fun takePersistableReadPermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some providers do not grant persistable permissions; ignore safely
        }
    }

    private fun extractSongEntity(
        uri: Uri,
        lrcUri: String?,
        fallbackName: String?,
        fallbackSize: Long?
    ): SongEntity? {
        val (displayName, fileSize) = queryDisplayNameAndSize(uri, fallbackName, fallbackSize)
        val mimeType = context.contentResolver.getType(uri)
        val (parsedArtist, parsedTitle) = parseFileName(displayName)

        var title = parsedTitle
        var artist = parsedArtist
        var album = "未知专辑"
        var durationMs = 0L
        var artworkPath: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }
                ?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotEmpty() }?.let { album = it }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

            retriever.embeddedPicture?.let { bytes ->
                artworkPath = saveArtworkBytes(uri.toString(), bytes)
            }
        } catch (_: Exception) {
            // Fallback to filename metadata if retriever fails on unusual container
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        return SongEntity(
            uri = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkPath = artworkPath,
            lrcUri = lrcUri,
            fileSize = fileSize,
            mimeType = mimeType
        )
    }

    private fun extractArtworkOnly(uri: Uri): String? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture?.let { saveArtworkBytes(uri.toString(), it) }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun saveArtworkBytes(key: String, bytes: ByteArray): String? {
        return try {
            val artDir = File(context.filesDir, "artwork").apply { mkdirs() }
            val hash = MessageDigest.getInstance("MD5")
                .digest(key.toByteArray())
                .joinToString("") { "%02x".format(it) }
            val target = File(artDir, "$hash.jpg")
            if (target.exists() && target.length() > 0L) return target.absolutePath

            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            val scaled = scaleBitmapIfNeeded(bitmap, 640)
            FileOutputStream(target).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, fos)
            }
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            target.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxSize: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxSize && h <= maxSize) return bitmap
        val ratio = maxSize.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun queryDisplayNameAndSize(
        uri: Uri,
        fallbackName: String?,
        fallbackSize: Long?
    ): Pair<String, Long> {
        var name = fallbackName ?: uri.lastPathSegment ?: "未知歌曲"
        var size = fallbackSize ?: 0L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return name to size
    }

    private fun isAudioFile(fileName: String, mimeType: String?): Boolean {
        if (mimeType?.startsWith("audio/") == true) return true
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in audioExtensions
    }

    private fun parseFileName(fileName: String): Pair<String, String> {
        val clean = fileName.substringBeforeLast('.').trim()
        val parts = clean.split(" - ", limit = 2)
        return if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
            parts[0].trim() to parts[1].trim()
        } else {
            "未知歌手" to clean.ifBlank { "未知歌曲" }
        }
    }
}
