package com.lingyin.player.lyrics

import android.content.Context
import android.net.Uri
import com.lingyin.player.data.model.LrcLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.Charset

object LrcParser {

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    suspend fun parseFromUri(context: Context, uriString: String): List<LrcLine> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(Uri.parse(uriString))
                    ?.use { it.readBytes() }
                    ?: return@withContext emptyList()
                val text = decodeTextSmart(bytes)
                parseText(text)
            } catch (_: Exception) {
                emptyList()
            }
        }

    fun parseText(rawText: String): List<LrcLine> {
        val content = rawText.removePrefix("\uFEFF")
        var offsetMs = 0L
        val result = mutableListOf<LrcLine>()

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            offsetRegex.find(line)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                return@forEach
            }

            val matches = timeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val lyricText = line.replace(timeTagRegex, "").trim()
            if (lyricText.isEmpty()) return@forEach

            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val timestamp = (min * 60_000L + sec * 1_000L + ms + offsetMs).coerceAtLeast(0L)
                result.add(LrcLine(timeMs = timestamp, text = lyricText))
            }
        }

        return result.sortedBy { it.timeMs }
    }

    fun findActiveLineIndex(lines: List<LrcLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var low = 0
        var high = lines.lastIndex
        var ans = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }

    private fun decodeTextSmart(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return try {
            String(bytes, Charset.forName("GB18030"))
        } catch (_: Exception) {
            utf8
        }
    }
}
