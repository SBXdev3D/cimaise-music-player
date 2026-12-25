package io.github.sbxdev3d.cimaise.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.AtomicFile
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/** Where the automatic backups go, and how they went. */
data class AutoBackupState(
    val folder: String,
    val folderName: String,
    /** When the last backup was made. 0 before the first one. */
    val savedAt: Long = 0,
    /** Later than [savedAt] when the last try failed. */
    val triedAt: Long = 0,
    /** The backups made in [folder], oldest first. */
    val files: List<String> = emptyList(),
) {
    val hasFailed: Boolean get() = triedAt != savedAt

    /** Once a week, or the next day after a failure. Also when the clock was put back. */
    fun isDue(now: Long): Boolean = now - savedAt !in 0..<WEEK_MS && now - triedAt !in 0..<DAY_MS

    fun saved(file: String, now: Long) = copy(savedAt = now, triedAt = now, files = files + file)

    fun failed(now: Long) = copy(triedAt = now)

    fun encode(): String = JSONObject()
        .put("folder", folder)
        .put("folderName", folderName)
        .put("savedAt", savedAt)
        .put("triedAt", triedAt)
        .put("files", JSONArray(files))
        .toString()

    companion object {
        /** How many backups stay in the folder. */
        const val KEPT = 4
        private const val DAY_MS = 86_400_000L
        private const val WEEK_MS = 7 * DAY_MS

        fun decode(text: String): AutoBackupState? = try {
            val root = JSONObject(text)
            AutoBackupState(
                folder = root.getString("folder"),
                folderName = root.getString("folderName"),
                savedAt = root.getLong("savedAt"),
                triedAt = root.getLong("triedAt"),
                files = root.getJSONArray("files").let { files -> List(files.length(), files::getString) },
            )
        } catch (_: JSONException) {
            null
        }
    }
}

/**
 * Saves a backup every week in a folder chosen by the user. What it saves only changes while the app is used, so
 * it is enough to look then whether one is due.
 */
class AutoBackup(private val context: Context, private val backups: BackupFiles) {
    /** Not backed up by Android: another phone has no access to the folder. */
    private val file = AtomicFile(File(context.noBackupFilesDir, "auto-backup"))
    private val oneAtATime = Mutex()

    /** Null when it is off. */
    private val _state = MutableStateFlow(file.read()?.let(AutoBackupState::decode))
    val state: StateFlow<AutoBackupState?> = _state

    /** Turns it on, or changes the folder, and makes the first backup. False when that failed. */
    suspend fun start(folder: Uri): Boolean = change { old ->
        opening { context.contentResolver.takePersistableUriPermission(folder, ACCESS) }
        if (old?.folder == folder.toString()) {
            save(old)
        } else {
            old?.release()
            save(AutoBackupState(folder.toString(), nameOf(folder)))
        }
    }?.hasFailed == false

    /** The backups already made stay in the folder. */
    suspend fun stop() {
        change { old ->
            old?.release()
            null
        }
    }

    /** False when a backup was due and could not be saved. */
    suspend fun saveIfDue(): Boolean {
        var tried = false
        val state = change { old ->
            tried = old != null && old.isDue(System.currentTimeMillis())
            if (old != null && tried) save(old) else old
        }
        return !tried || state?.hasFailed == false
    }

    private suspend fun change(new: suspend (AutoBackupState?) -> AutoBackupState?): AutoBackupState? =
        withContext(Dispatchers.IO) {
            oneAtATime.withLock {
                val old = _state.value
                val state = new(old)
                if (state != old) {
                    if (state == null) file.delete() else file.write(state.encode())
                    _state.value = state
                }
                state
            }
        }

    /** Only ever deletes backups that it made itself, and only once a newer one is there. */
    private suspend fun save(state: AutoBackupState): AutoBackupState {
        val now = System.currentTimeMillis()
        val new = opening {
            DocumentsContract.createDocument(
                context.contentResolver,
                folderDocument(state.folder.toUri()),
                "application/json",
                "cimaise-auto-${LocalDate.now()}.json",
            )
        } ?: return state.failed(now)
        if (!backups.save(new)) {
            delete(new)
            return state.failed(now)
        }
        val saved = state.saved(new.toString(), now)
        saved.files.dropLast(AutoBackupState.KEPT).forEach { delete(it.toUri()) }
        return saved.copy(files = saved.files.takeLast(AutoBackupState.KEPT))
    }

    private fun delete(file: Uri) {
        opening { DocumentsContract.deleteDocument(context.contentResolver, file) }
    }

    private fun AutoBackupState.release() {
        opening { context.contentResolver.releasePersistableUriPermission(folder.toUri(), ACCESS) }
    }

    private fun nameOf(folder: Uri): String = opening {
        context.contentResolver.query(folderDocument(folder), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    } ?: folder.lastPathSegment.orEmpty().substringAfterLast('/').substringAfterLast(':')

    private fun folderDocument(folder: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))

    private companion object {
        const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
