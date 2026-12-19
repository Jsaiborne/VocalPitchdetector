@file:Suppress("MagicNumber")

package com.jsaiborne.vocalpitchdetector

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// Data model for the recorded points.
data class RecordedPitchPoint(
    val timestampMs: Long,
    val frequencyHz: Float,
    val midiNote: Int
)

private const val MIN_LOOP_MS = 300L
private val PLAYBACK_SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f)
private const val POSITION_TICK_MS = 16L

// Which parts of the playback graph are shown, remembered between recordings and app launches
private const val PREF_PLAYBACK_CURVE = "PlaybackShowCurve"
private const val PREF_PLAYBACK_DOTS = "PlaybackShowDots"
private const val PREF_PLAYBACK_BARS = "PlaybackShowBars"
private const val PREF_PLAYBACK_HELD_NOTES = "PlaybackShowHeldNotes"

private val MEDIA_AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA)
    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
    .build()

@Suppress("TooManyFunctions")
class PlaybackViewModel : ViewModel(), PlaybackControls {
    private var mediaPlayer: MediaPlayer? = null
    private var appContext: Context? = null
    private var positionJob: Job? = null
    private var focusRequest: AudioFocusRequest? = null

    // Another app taking the audio (a call, a music app) pauses playback
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            pause()
        }
    }

    var isPlaying by mutableStateOf(false)
        private set
    var currentPositionMs by mutableStateOf(0L)
        private set
    var totalDurationMs by mutableStateOf(0L)
        private set
    var pitchData by mutableStateOf<List<RecordedPitchPoint>>(emptyList())
        private set
    var stableMarkers by mutableStateOf<List<RecordedPitchPoint>>(emptyList())
        private set
    var sessionTitle by mutableStateOf("")
        private set
    var sessionDate by mutableStateOf("")
        private set
    var sessionNote by mutableStateOf<String?>(null)
        private set

    /** True when the recording's audio couldn't be opened (the file is missing or damaged). */
    var loadFailed by mutableStateOf(false)
        private set

    // Speed is kept between recordings; the loop is reset whenever a new recording loads
    var playbackSpeed by mutableFloatStateOf(1f)
        private set
    var loopEnabled by mutableStateOf(false)
        private set
    var loopStartMs by mutableStateOf<Long?>(null)
        private set
    var loopEndMs by mutableStateOf<Long?>(null)
        private set

    private var loadedAudioPath: String? = null
    private var loadJob: Job? = null

    fun loadSession(
        context: Context,
        audioFile: File,
        pitchFile: File
    ) {
        // The screen re-runs this on recomposition; don't rebuild the player for the same file.
        if (loadedAudioPath == audioFile.absolutePath) return
        loadedAudioPath = audioFile.absolutePath
        sessionNote = null
        loadFailed = false

        loadJob?.cancel()
        mediaPlayer?.release()
        mediaPlayer = null
        updatePlaying(false)
        currentPositionMs = 0L
        totalDurationMs = 0L
        clearLoop()

        val appContext = context.applicationContext
        this.appContext = appContext
        PlaybackSession.controls = this
        loadJob = viewModelScope.launch {
            // MediaPlayer.prepare() blocks on file IO, so keep it off the main thread
            val player = withContext(Dispatchers.IO) { createPlayer(appContext, audioFile) }
            if (!isActive) {
                player?.release()
                return@launch
            }

            mediaPlayer = player
            loadFailed = player == null
            totalDurationMs = player?.duration?.toLong() ?: 0L

            val (data, markers) = parsePitchData(pitchFile)
            pitchData = data
            stableMarkers = markers

            val (title, date) = calculateMetadata(appContext, audioFile)
            sessionTitle = title
            sessionDate = date
            publishStatus()

            val sessionId = audioFile.name.substringAfter("session_").substringBefore("_audio.wav")
            sessionNote = withContext(Dispatchers.IO) { readRecordingNote(appContext, sessionId) }
        }
    }

    private fun createPlayer(context: Context, audioFile: File): MediaPlayer? {
        val player = MediaPlayer()
        return try {
            // Keeps the CPU awake while playing so playback carries on with the screen off
            player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            player.setAudioAttributes(MEDIA_AUDIO_ATTRIBUTES)
            player.setDataSource(audioFile.absolutePath)
            player.prepare()
            player.setOnCompletionListener {
                if (loopEnabled) {
                    // Loop from marker A (or the start) once the recording runs out
                    val start = loopStartMs ?: 0L
                    it.seekTo(start.toInt())
                    currentPositionMs = start
                    applySpeed(it)
                    it.start()
                } else {
                    currentPositionMs = 0L
                    it.seekTo(0)
                    updatePlaying(false)
                    abandonAudioFocus()
                }
            }
            player
        } catch (e: java.io.IOException) {
            android.util.Log.e("PlaybackViewModel", "Failed to prepare audio", e)
            player.release()
            null
        } catch (e: IllegalStateException) {
            android.util.Log.e("PlaybackViewModel", "Failed to prepare audio", e)
            player.release()
            null
        }
    }

    private suspend fun calculateMetadata(
        context: Context,
        audioFile: File
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val dir = audioFile.parentFile
        val name = audioFile.name
        val idStr = name.substringAfter("session_").substringBefore("_audio.wav")
        val currentTimestamp = sessionTimestamp(idStr, audioFile)

        // Same persisted numbering the recordings list uses, so titles always agree
        val timestamps = (dir?.let { listSessionFiles(it) } ?: emptyMap())
            .mapValues { (id, files) -> sessionTimestamp(id, files.first) } + (idStr to currentTimestamp)
        val sessionNum = sessionNumbersFor(context, timestamps)[idStr] ?: 1

        val prefs = context.getSharedPreferences("recording_names", Context.MODE_PRIVATE)
        val customName = prefs.getString(idStr, null)
        val titleName = if (!customName.isNullOrBlank()) {
            customName
        } else {
            "Vocal Session $sessionNum"
        }

        val formatter = SimpleDateFormat("MMM dd, yyyy • HH:mm", Locale.getDefault())
        val dateStr = formatter.format(Date(currentTimestamp))

        Pair(titleName, dateStr)
    }

    private suspend fun parsePitchData(
        pitchFile: File
    ): Pair<List<RecordedPitchPoint>, List<RecordedPitchPoint>> = withContext(Dispatchers.IO) {
        parsePitchFile(pitchFile)
    }

    override fun togglePlayPause() {
        val player = mediaPlayer ?: return
        if (player.isPlaying) {
            pause()
        } else {
            if (!requestAudioFocus()) return
            applySpeed(player)
            player.start()
            updatePlaying(true)
            // Keeps playback alive (with a notification) when the screen goes off or the app is left
            appContext?.let { PlaybackService.start(it) }
        }
    }

    override fun pause() {
        mediaPlayer?.let { player ->
            if (player.isPlaying) {
                player.pause()
                updatePlaying(false)
            }
        }
        abandonAudioFocus()
    }

    /** The notification's Stop: back to the start, and the notification goes away. */
    override fun stopPlayback() {
        pause()
        mediaPlayer?.seekTo(0)
        currentPositionMs = 0L
        PlaybackSession.status.value = null
    }

    /**
     * Updates [isPlaying], tells the notification, and runs the position updates from here rather
     * than from the screen, so the A-B loop keeps working while the app is in the background.
     */
    private fun updatePlaying(playing: Boolean) {
        isPlaying = playing
        positionJob?.cancel()
        positionJob = if (playing) {
            viewModelScope.launch {
                while (isActive) {
                    updatePositionFromPlayer()
                    delay(POSITION_TICK_MS)
                }
            }
        } else {
            null
        }
        publishStatus()
    }

    private fun publishStatus() {
        if (PlaybackSession.controls !== this) return
        // Before the first play (or after Stop) there is no notification to update
        if (PlaybackSession.status.value == null && !isPlaying) return
        PlaybackSession.status.value = PlaybackStatus(
            title = sessionTitle,
            isPlaying = isPlaying,
            positionMs = currentPositionMs,
            durationMs = totalDurationMs
        )
    }

    private fun requestAudioFocus(): Boolean {
        val audioManager = appContext?.getSystemService(AudioManager::class.java) ?: return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(MEDIA_AUDIO_ATTRIBUTES)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
                .also { focusRequest = it }
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val audioManager = appContext?.getSystemService(AudioManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    fun seekTo(positionMs: Long) {
        mediaPlayer?.seekTo(positionMs.toInt())
        currentPositionMs = positionMs
        if (!isPlaying) publishStatus()
    }

    fun updatePositionFromPlayer() {
        mediaPlayer?.let { player ->
            if (player.isPlaying) {
                val position = player.currentPosition.toLong()
                val end = loopEndMs
                if (loopEnabled && end != null && position >= end) {
                    seekTo(loopStartMs ?: 0L)
                } else {
                    currentPositionMs = position
                }
            }
        }
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
        // While paused only remember it: on some Android versions changing the playback params of a
        // paused player starts it. It is applied by togglePlayPause when playback begins.
        mediaPlayer?.let { if (it.isPlaying) applySpeed(it) }
    }

    /** Pitch stays the same at any speed, because PlaybackParams leaves the pitch at 1.0. */
    private fun applySpeed(player: MediaPlayer) {
        try {
            player.playbackParams = player.playbackParams.setSpeed(playbackSpeed)
        } catch (e: IllegalStateException) {
            android.util.Log.w("PlaybackViewModel", "Could not set playback speed", e)
        } catch (e: IllegalArgumentException) {
            android.util.Log.w("PlaybackViewModel", "Unsupported playback speed $playbackSpeed", e)
        }
    }

    /** Marks the loop start (A) at the current position. */
    fun setLoopStart() {
        val position = currentPositionMs
        loopStartMs = position
        val end = loopEndMs
        if (end != null && end - position < MIN_LOOP_MS) loopEndMs = null
        if (loopEndMs != null) loopEnabled = true
    }

    /** Marks the loop end (B) at the current position and turns looping on. */
    fun setLoopEnd() {
        val position = currentPositionMs
        val start = loopStartMs ?: 0L
        if (position - start < MIN_LOOP_MS) return
        loopStartMs = start
        loopEndMs = position
        loopEnabled = true
    }

    /** With no markers set this loops the whole recording. */
    fun toggleLoop() {
        loopEnabled = !loopEnabled
    }

    fun clearLoop() {
        loopEnabled = false
        loopStartMs = null
        loopEndMs = null
    }

    override fun onCleared() {
        super.onCleared()
        positionJob?.cancel()
        abandonAudioFocus()
        mediaPlayer?.release()
        mediaPlayer = null
        // Closing the playback screen ends the notification and the service with it
        if (PlaybackSession.controls === this) {
            PlaybackSession.controls = null
            PlaybackSession.status.value = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("LongMethod")
@Composable
fun PlaybackScreen(
    audioFile: File,
    pitchFile: File,
    onNavigateUp: () -> Unit,
    viewModel: PlaybackViewModel = viewModel()
) {
    val context = LocalContext.current
    DisposableEffect(audioFile.absolutePath) {
        viewModel.loadSession(context, audioFile, pitchFile)
        onDispose {
            if (viewModel.isPlaying) viewModel.pause()
        }
    }

    val canShowAds = LocalCanShowAds.current

    // Speed and the A–B loop are Pro (installs from before Pro keep them). A locked player always
    // runs at 1× with no loop, also if Pro goes away while this screen is open
    val playbackExtras = LocalProAccess.current.hasPlaybackExtras
    LaunchedEffect(playbackExtras) {
        if (!playbackExtras) {
            if (viewModel.playbackSpeed != 1f) viewModel.setSpeed(1f)
            viewModel.clearLoop()
        }
    }

    val appPrefs = remember { context.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE) }
    // Android 13+ needs a runtime permission for the playback notification. Playback starts
    // whatever the answer; without it playback just has no visible notification.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { viewModel.togglePlayPause() }
    // What the graph shows is remembered from the last time a recording was open
    var showCurve by remember { mutableStateOf(appPrefs.getBoolean(PREF_PLAYBACK_CURVE, true)) }
    var showDots by remember { mutableStateOf(appPrefs.getBoolean(PREF_PLAYBACK_DOTS, false)) }
    var showBars by remember { mutableStateOf(appPrefs.getBoolean(PREF_PLAYBACK_BARS, false)) }
    var showNoteLabels by remember { mutableStateOf(appPrefs.getBoolean(PREF_PLAYBACK_HELD_NOTES, true)) }
    LaunchedEffect(showCurve, showDots, showBars, showNoteLabels) {
        appPrefs.edit()
            .putBoolean(PREF_PLAYBACK_CURVE, showCurve)
            .putBoolean(PREF_PLAYBACK_DOTS, showDots)
            .putBoolean(PREF_PLAYBACK_BARS, showBars)
            .putBoolean(PREF_PLAYBACK_HELD_NOTES, showNoteLabels)
            .apply()
    }
    // The colours chosen under Graph appearance on the live screen
    val graphColors = remember { readGraphColors(appPrefs) }
    // Not remembered: a recording always opens following the playhead
    var autoCenter by remember { mutableStateOf(true) }
    var showSettingsMenu by remember { mutableStateOf(false) }

    val configuration = LocalConfiguration.current
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT

    Scaffold(
        topBar = {
            if (isPortrait) {
                TopAppBar(
                    title = {
                        SessionTitleWithNote(title = viewModel.sessionTitle, note = viewModel.sessionNote)
                    },
                    navigationIcon = {
                        IconButton(onClick = onNavigateUp) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSettingsMenu = true }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                        DropdownMenu(
                            expanded = showSettingsMenu,
                            onDismissRequest = { showSettingsMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Auto-Center") },
                                trailingIcon = {
                                    Checkbox(
                                        checked = autoCenter,
                                        onCheckedChange = { autoCenter = it }
                                    )
                                },
                                onClick = { autoCenter = !autoCenter }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Show Curve") },
                                trailingIcon = {
                                    Checkbox(
                                        checked = showCurve,
                                        onCheckedChange = { showCurve = it }
                                    )
                                },
                                onClick = { showCurve = !showCurve }
                            )
                            DropdownMenuItem(
                                text = { Text("Show Dots") },
                                trailingIcon = {
                                    Checkbox(
                                        checked = showDots,
                                        onCheckedChange = { showDots = it }
                                    )
                                },
                                onClick = { showDots = !showDots }
                            )
                            DropdownMenuItem(
                                text = { Text("Show Bars") },
                                trailingIcon = {
                                    Checkbox(
                                        checked = showBars,
                                        onCheckedChange = { showBars = it }
                                    )
                                },
                                onClick = { showBars = !showBars }
                            )
                            DropdownMenuItem(
                                text = { Text("Held notes") },
                                trailingIcon = {
                                    Checkbox(
                                        checked = showNoteLabels,
                                        onCheckedChange = { showNoteLabels = it }
                                    )
                                },
                                onClick = { showNoteLabels = !showNoteLabels }
                            )
                        }
                    }
                )
            } else {
                // Custom landscape TopAppBar to hold the ad
                TopAppBarPlaybackLandscape(
                    sessionTitle = viewModel.sessionTitle,
                    sessionNote = viewModel.sessionNote,
                    onNavigateUp = onNavigateUp,
                    canShowAds = canShowAds,
                    showSettingsMenu = showSettingsMenu,
                    onToggleSettingsMenu = { showSettingsMenu = it },
                    autoCenter = autoCenter,
                    onToggleAutoCenter = { autoCenter = it },
                    showCurve = showCurve,
                    onToggleShowCurve = { showCurve = it },
                    showDots = showDots,
                    onToggleShowDots = { showDots = it },
                    showBars = showBars,
                    onToggleShowBars = { showBars = it },
                    showNoteLabels = showNoteLabels,
                    onToggleShowNoteLabels = { showNoteLabels = it }
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                if (isPortrait) {
                    PortraitPlaybackPitchGraph(
                        pitchData = viewModel.pitchData,
                        currentPositionMs = viewModel.currentPositionMs,
                        totalDurationMs = viewModel.totalDurationMs,
                        isPlaying = viewModel.isPlaying,
                        onSeek = viewModel::seekTo,
                        showCurve = showCurve,
                        showWhiteDots = showDots,
                        showBars = showBars,
                        showNoteLabels = showNoteLabels,
                        autoCenter = autoCenter,
                        colors = graphColors
                    )
                } else {
                    LandscapePlaybackPitchGraph(
                        pitchData = viewModel.pitchData,
                        currentPositionMs = viewModel.currentPositionMs,
                        totalDurationMs = viewModel.totalDurationMs,
                        isPlaying = viewModel.isPlaying,
                        onSeek = viewModel::seekTo,
                        showCurve = showCurve,
                        showWhiteDots = showDots,
                        showBars = showBars,
                        showNoteLabels = showNoteLabels,
                        autoCenter = autoCenter,
                        colors = graphColors
                    )
                }
            }

            if (viewModel.loadFailed) {
                Text(
                    text = "This recording's audio couldn't be opened, so it can't be played.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // --- Compact Controls Section ---
            val formatTime = ::formatDuration

            val loopSpeedControls: @Composable (Modifier) -> Unit = { controlsModifier ->
                PlaybackLoopSpeedControls(
                    speed = viewModel.playbackSpeed,
                    onSpeedChange = viewModel::setSpeed,
                    loopStartMs = viewModel.loopStartMs,
                    loopEndMs = viewModel.loopEndMs,
                    loopEnabled = viewModel.loopEnabled,
                    onSetStart = viewModel::setLoopStart,
                    onSetEnd = viewModel::setLoopEnd,
                    onToggleLoop = viewModel::toggleLoop,
                    onClear = viewModel::clearLoop,
                    modifier = controlsModifier
                )
            }

            // Portrait: own row above the transport row, so it never sits next to the banner ad below
            if (isPortrait) loopSpeedControls(Modifier.fillMaxWidth())

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        val alreadyAsked = appPrefs.getBoolean(PREF_ASKED_NOTIFICATIONS, false)
                        if (!viewModel.isPlaying && !notificationPermissionGranted(context) && !alreadyAsked) {
                            appPrefs.edit().putBoolean(PREF_ASKED_NOTIFICATIONS, true).apply()
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.togglePlayPause()
                        }
                    },
                    enabled = !viewModel.loadFailed
                ) {
                    Icon(
                        imageVector = if (viewModel.isPlaying) {
                            Icons.Default.Pause
                        } else {
                            Icons.Default.PlayArrow
                        },
                        contentDescription = if (viewModel.isPlaying) "Pause" else "Play",
                        // No tint when disabled, so the button's own greyed-out colour shows
                        tint = if (viewModel.loadFailed) {
                            LocalContentColor.current
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = formatTime(viewModel.currentPositionMs),
                    style = MaterialTheme.typography.bodySmall
                )

                Slider(
                    value = viewModel.currentPositionMs.toFloat(),
                    valueRange = 0f..(viewModel.totalDurationMs.coerceAtLeast(1L).toFloat()),
                    onValueChange = { newPos -> viewModel.seekTo(newPos.toLong()) },
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = formatTime(viewModel.totalDurationMs),
                    style = MaterialTheme.typography.bodySmall
                )

                // Landscape: share the transport row so the graph keeps its height
                if (!isPortrait) loopSpeedControls(Modifier)
            }

            // --- Portrait Banner Ad ---
            if (isPortrait && canShowAds) {
                Spacer(modifier = Modifier.height(4.dp))
                AdaptiveBannerAd(
                    modifier = Modifier.fillMaxWidth(),
                    adUnitId = BuildConfig.BANNER_AD_UNIT_PLAYBACK_PORTRAIT_ID
                )
            } else if (isPortrait) {
                Spacer(modifier = Modifier.height(60.dp))
            }
        }
    }
}

private fun formatSpeed(speed: Float): String = "${if (speed % 1f == 0f) speed.toInt() else speed}×"

/** Speed picker, A/B loop markers, loop toggle and clear button for the playback screen. */
@Suppress("LongParameterList")
@Composable
private fun PlaybackLoopSpeedControls(
    speed: Float,
    onSpeedChange: (Float) -> Unit,
    loopStartMs: Long?,
    loopEndMs: Long?,
    loopEnabled: Boolean,
    onSetStart: () -> Unit,
    onSetEnd: () -> Unit,
    onToggleLoop: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    var speedMenuOpen by remember { mutableStateOf(false) }
    val buttonPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
    // Locked: every control is still shown, but opens the upgrade screen instead
    val pro = LocalProAccess.current
    val locked = !pro.hasPlaybackExtras
    val guarded: (() -> Unit) -> () -> Unit = { action -> if (locked) pro.openUpgrade else action }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (locked) {
            Icon(
                Icons.Default.Lock,
                contentDescription = "Pro",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
        Box {
            OutlinedButton(
                onClick = guarded { speedMenuOpen = true },
                modifier = Modifier.height(32.dp),
                contentPadding = buttonPadding
            ) {
                Text(formatSpeed(speed), style = MaterialTheme.typography.labelMedium)
            }
            DropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                for (option in PLAYBACK_SPEEDS) {
                    DropdownMenuItem(
                        text = { Text(formatSpeed(option)) },
                        onClick = {
                            onSpeedChange(option)
                            speedMenuOpen = false
                        }
                    )
                }
            }
        }

        OutlinedButton(
            onClick = guarded(onSetStart),
            modifier = Modifier.height(32.dp),
            contentPadding = buttonPadding
        ) {
            Text(
                text = if (loopStartMs != null) "A ${formatDuration(loopStartMs)}" else "A",
                style = MaterialTheme.typography.labelMedium
            )
        }
        OutlinedButton(
            onClick = guarded(onSetEnd),
            modifier = Modifier.height(32.dp),
            contentPadding = buttonPadding
        ) {
            Text(
                text = if (loopEndMs != null) "B ${formatDuration(loopEndMs)}" else "B",
                style = MaterialTheme.typography.labelMedium
            )
        }

        IconButton(onClick = guarded(onToggleLoop), modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Default.Repeat,
                contentDescription = if (loopEnabled) "Turn loop off" else "Turn loop on",
                tint = if (loopEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                }
            )
        }
        if (loopStartMs != null || loopEndMs != null) {
            IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Clear loop markers")
            }
        }
    }
}

/** The recording's title, with its note (if any) underneath in one ellipsized line. */
@Composable
private fun SessionTitleWithNote(title: String, note: String?, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.Center) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            // Leave room for the note line in the fixed-height app bar
            maxLines = if (note == null) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 16.sp
        )
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// --- UPDATED COMPOSABLE: Custom Landscape TopAppBar for Playback Screen ---
@Suppress("LongParameterList")
@Composable
private fun TopAppBarPlaybackLandscape(
    sessionTitle: String,
    sessionNote: String?,
    onNavigateUp: () -> Unit,
    canShowAds: Boolean,
    showSettingsMenu: Boolean,
    onToggleSettingsMenu: (Boolean) -> Unit,
    autoCenter: Boolean,
    onToggleAutoCenter: (Boolean) -> Unit,
    showCurve: Boolean,
    onToggleShowCurve: (Boolean) -> Unit,
    showDots: Boolean,
    onToggleShowDots: (Boolean) -> Unit,
    showBars: Boolean,
    onToggleShowBars: (Boolean) -> Unit,
    showNoteLabels: Boolean,
    onToggleShowNoteLabels: (Boolean) -> Unit
) {
    // Replaced Box with Row so the title automatically respects the ad boundaries
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // LEFT SIDE: Back Button
        IconButton(onClick = onNavigateUp) {
            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
        }

        Spacer(modifier = Modifier.width(4.dp))

        // LEFT/CENTER: Dynamic Title Text that wraps and doesn't push into the ad
        SessionTitleWithNote(
            title = sessionTitle,
            note = sessionNote,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )

        // RIGHT/CENTER: Floating Landscape Ad
        if (canShowAds) {
            val config = LocalConfiguration.current
            val screenWidth = config.screenWidthDp

            // Reserve more space for back button/title and settings to push the ad rightward
            val reservedSpace = 280
            val adWidth = screenWidth - reservedSpace

            if (adWidth >= 320) {
                Box(modifier = Modifier.padding(end = 8.dp)) {
                    AdaptiveBannerAd(
                        adUnitId = BuildConfig.BANNER_AD_UNIT_PLAYBACK_LANDSCAPE_ID,
                        customWidth = adWidth
                    )
                }
            }
        }

        // RIGHT SIDE: Settings Menu
        Box {
            IconButton(onClick = { onToggleSettingsMenu(true) }) {
                Icon(Icons.Default.Menu, contentDescription = "Menu")
            }
            DropdownMenu(
                expanded = showSettingsMenu,
                onDismissRequest = { onToggleSettingsMenu(false) }
            ) {
                DropdownMenuItem(
                    text = { Text("Auto-Center") },
                    trailingIcon = {
                        Checkbox(
                            checked = autoCenter,
                            onCheckedChange = { onToggleAutoCenter(it) }
                        )
                    },
                    onClick = { onToggleAutoCenter(!autoCenter) }
                )
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Show Curve") },
                    trailingIcon = {
                        Checkbox(
                            checked = showCurve,
                            onCheckedChange = { onToggleShowCurve(it) }
                        )
                    },
                    onClick = { onToggleShowCurve(!showCurve) }
                )
                DropdownMenuItem(
                    text = { Text("Show Dots") },
                    trailingIcon = {
                        Checkbox(
                            checked = showDots,
                            onCheckedChange = { onToggleShowDots(it) }
                        )
                    },
                    onClick = { onToggleShowDots(!showDots) }
                )
                DropdownMenuItem(
                    text = { Text("Show Bars") },
                    trailingIcon = {
                        Checkbox(
                            checked = showBars,
                            onCheckedChange = { onToggleShowBars(it) }
                        )
                    },
                    onClick = { onToggleShowBars(!showBars) }
                )
                DropdownMenuItem(
                    text = { Text("Held notes") },
                    trailingIcon = {
                        Checkbox(
                            checked = showNoteLabels,
                            onCheckedChange = { onToggleShowNoteLabels(it) }
                        )
                    },
                    onClick = { onToggleShowNoteLabels(!showNoteLabels) }
                )
            }
        }
    }
}

/**
 * Reads a recorded session's pitch file into (pitch points, stable-note markers). Handles both the
 * legacy array format and the newer object format. Blocking, so call it off the main thread.
 */
internal fun parsePitchFile(pitchFile: File): Pair<List<RecordedPitchPoint>, List<RecordedPitchPoint>> {
    val pitchDataList = mutableListOf<RecordedPitchPoint>()
    val stableMarkersList = mutableListOf<RecordedPitchPoint>()

    fun JSONArray.readInto(target: MutableList<RecordedPitchPoint>) {
        for (i in 0 until length()) {
            val obj = getJSONObject(i)
            target.add(
                RecordedPitchPoint(
                    timestampMs = obj.getLong("timestampMs"),
                    frequencyHz = obj.getDouble("frequencyHz").toFloat(),
                    midiNote = obj.getInt("midiNote")
                )
            )
        }
    }

    if (pitchFile.exists()) {
        try {
            val jsonString = pitchFile.readText().trimStart()

            if (jsonString.startsWith("[")) {
                // --- OLD FORMAT (Legacy support for previous recordings) ---
                JSONArray(jsonString).readInto(pitchDataList)
            } else if (jsonString.startsWith("{")) {
                // --- NEW FORMAT (Includes stable markers) ---
                val rootObj = JSONObject(jsonString)
                if (rootObj.has("pitchData")) rootObj.getJSONArray("pitchData").readInto(pitchDataList)
                if (rootObj.has("stableNotes")) rootObj.getJSONArray("stableNotes").readInto(stableMarkersList)
            }
        } catch (e: org.json.JSONException) {
            android.util.Log.e("PlaybackViewModel", "Failed to parse pitch JSON", e)
        } catch (e: java.io.IOException) {
            android.util.Log.e("PlaybackViewModel", "Failed to read pitch file", e)
        }
    }
    return Pair(pitchDataList, stableMarkersList)
}
