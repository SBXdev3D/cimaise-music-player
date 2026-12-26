package io.github.sbxdev3d.cimaise

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.coroutineScope
import io.github.sbxdev3d.cimaise.data.ThemeChoice
import io.github.sbxdev3d.cimaise.playback.voiceRequest
import io.github.sbxdev3d.cimaise.ui.CimaiseNavigation
import io.github.sbxdev3d.cimaise.ui.CimaiseTheme
import io.github.sbxdev3d.cimaise.ui.MusicViewModel
import io.github.sbxdev3d.cimaise.ui.VolumeBar
import io.github.sbxdev3d.cimaise.ui.VolumeBarState
import io.github.sbxdev3d.cimaise.ui.rememberPosture
import kotlinx.coroutines.launch

private val audioPermission =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

class MainActivity : ComponentActivity() {

    private val viewModel: MusicViewModel by viewModels()
    private val volumeBar = VolumeBarState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Not again when the screen is turned, or when the app is brought back from the recent ones.
        val isNew = savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0
        if (isNew) follow(intent)
        setContent {
            val theme by viewModel.settings.theme.collectAsStateWithLifecycle()
            val dark = when (theme) {
                ThemeChoice.System -> isSystemInDarkTheme()
                ThemeChoice.Light -> false
                ThemeChoice.Dark -> true
            }
            // Keeps the status bar icons readable when the app theme differs from the phone's.
            LaunchedEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                val bars = SystemBarStyle.auto(transparent, transparent) { dark }
                enableEdgeToEdge(bars, bars)
            }
            CimaiseTheme(dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box {
                        Content(viewModel)
                        VolumeBar(volumeBar, viewModel.volume)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    /** The phone's volume buttons take Cimaise's own steps while it is on the screen. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isForMusic(keyCode)) return super.onKeyDown(keyCode, event)
        viewModel.volume.step(up = keyCode == KeyEvent.KEYCODE_VOLUME_UP)
        volumeBar.show()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = isForMusic(keyCode) || super.onKeyUp(keyCode, event)

    /** False during a call, whose volume the buttons then change. */
    private fun isForMusic(keyCode: Int): Boolean =
        (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            viewModel.settings.volume.value.cuts > 1 &&
            getSystemService(AudioManager::class.java).mode == AudioManager.MODE_NORMAL

    /** Plays the file that another app has asked to open, or what the assistant has been asked for. */
    private fun follow(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let(viewModel::open)
            MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> viewModel.play(voiceRequest(words = null, intent.extras))
        }
    }
}

@Composable
private fun Content(viewModel: MusicViewModel) {
    val context = LocalContext.current
    fun allowed() =
        ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(allowed()) }
    var refused by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        refused = !it
    }

    // Also covers access given in the phone's settings and music copied while the app was closed.
    LifecycleStartEffect(granted) {
        granted = allowed()
        val following = if (granted) lifecycle.coroutineScope.launch { viewModel.followChanges() } else null
        onStopOrDispose { following?.cancel() }
    }

    if (granted) {
        // Measured, as the size that Android announces can lag behind while a phone is unfolded.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            CimaiseNavigation(viewModel, rememberPosture(IntSize(constraints.maxWidth, constraints.maxHeight)))
        }
    } else {
        PermissionScreen(refused) {
            if (refused) {
                // Android stops showing its own dialog after repeated refusals.
                context.startActivity(
                    Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            } else {
                request.launch(audioPermission)
            }
        }
    }
}

@Composable
private fun PermissionScreen(refused: Boolean, onClick: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp, alignment = androidx.compose.ui.Alignment.Bottom),
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.headlineLarge)
        Text(
            stringResource(R.string.permission_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick, shape = RoundedCornerShape(8.dp)) {
            Text(
                stringResource(if (refused) R.string.permission_open_settings else R.string.permission_allow),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}
