package io.github.sbxdev3d.cimaise.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sbxdev3d.cimaise.R
import io.github.sbxdev3d.cimaise.data.Track
import io.github.sbxdev3d.cimaise.data.TrackDetails
import java.text.NumberFormat

/** Gives what deletes the file of a track, once Android has asked. Before Android 11, the app asks. */
@Composable
fun rememberDeletion(viewModel: MusicViewModel): (Track) -> Unit {
    val deleting by viewModel.deleting.collectAsStateWithLifecycle()
    val question = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) viewModel.onDeleted(true) else viewModel.deleting.value = null
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) viewModel.deleteFile() else viewModel.onDeleted(false)
    }

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        deleting?.takeIf { !it.confirmed }?.let { (track) ->
            PlainDialog(
                R.string.delete,
                onDismiss = { viewModel.deleting.value = null },
                onConfirm = {
                    viewModel.deleting.value = TrackToDelete(track, confirmed = true)
                    permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                },
                confirm = R.string.delete,
            ) {
                Text(stringResource(R.string.delete_question, track.title), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }

    return { track ->
        viewModel.deleting.value = TrackToDelete(track)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            question.launch(IntentSenderRequest.Builder(viewModel.files.deletionRequest(track.id)).build())
        }
    }
}

@Composable
fun DetailsDialog(details: TrackDetails, onDismiss: () -> Unit) {
    val context = LocalContext.current
    PlainDialog(R.string.details, onDismiss, dismiss = R.string.close) {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val sampleRate = details.sampleRate.takeIf { it > 0 }
                ?.let { stringResource(R.string.kilohertz, NumberFormat.getInstance().format(it / 1000.0)) }
            val bitrate = details.bitsPerSecond.takeIf { it > 0 }
                ?.let { stringResource(R.string.kilobits, NumberFormat.getInstance().format((it + 500) / 1000)) }
            Detail(R.string.file, details.fileName)
            Detail(R.string.format, listOfNotNull(details.format.ifEmpty { null }, sampleRate).joinToString())
            Detail(R.string.bitrate, bitrate.orEmpty())
            Detail(R.string.size, Formatter.formatShortFileSize(context, details.size))
            Detail(R.string.folder, details.folder.ifEmpty { stringResource(R.string.no_folder) })
        }
    }
}

/** Nothing when the value is not known. */
@Composable
private fun Detail(label: Int, value: String) {
    if (value.isEmpty()) return
    Column(Modifier.semantics(mergeDescendants = true) { }) {
        SmallLine(stringResource(label))
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
