package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** False when the file could not be written. */
internal fun Context.writeFile(file: Uri, text: String): Boolean = opening {
    // "wt" also shortens a longer file that is being replaced.
    contentResolver.openOutputStream(file, "wt")?.use { it.write(text.encodeToByteArray()) }
} != null

/** Null when it cannot be read or holds more than [limit]: a film picked by mistake must not fill the memory. */
internal fun Context.readFile(file: Uri, limit: Int): ByteArray? = opening {
    contentResolver.openInputStream(file)?.use { it.readUpTo(limit) }
}

private fun InputStream.readUpTo(limit: Int): ByteArray? {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return bytes.toByteArray()
        if (bytes.size() + count > limit) return null
        bytes.write(buffer, 0, count)
    }
}

/** The file can be on a memory card or in another app, and disappear at any time. */
internal inline fun <T> opening(block: () -> T?): T? = try {
    block()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
} catch (_: IllegalStateException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: UnsupportedOperationException) {
    null
}

internal fun AtomicFile.read(): String? = try {
    readFully().decodeToString()
} catch (_: IOException) {
    null
}

/** A full disk must not stop the music: the last state written stays. */
internal fun AtomicFile.write(text: String) {
    val stream = try {
        startWrite()
    } catch (_: IOException) {
        return
    }
    try {
        stream.write(text.encodeToByteArray())
        finishWrite(stream)
    } catch (_: IOException) {
        failWrite(stream)
    }
}
