package id.tutur.app.ui.voice

import android.app.Application
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.tutur.app.data.ReaderPreferencesRepository
import id.tutur.app.service.TtsPlaybackService
import id.tutur.app.tts.AudioPlaybackPipeline
import id.tutur.app.tts.PlaybackStatus
import id.tutur.app.tts.SherpaPiperEngine
import id.tutur.app.tts.VoiceDownloadPhase
import id.tutur.app.tts.VoiceDownloadProgress
import id.tutur.app.tts.VoiceModelManager
import id.tutur.app.tts.createTtsEngine
import id.tutur.app.ui.theme.LocalTuturPalette
import id.tutur.app.ui.theme.OnAccentDark
import id.tutur.app.ui.theme.OnAccentLight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VoiceManagerUiState(
    val isPiperInstalled: Boolean = false,
    val installedSizeBytes: Long = 0L,
    val preferSystemTts: Boolean = false,
    val speechSpeed: Float = 1.0f,
    val download: VoiceDownloadProgress = VoiceDownloadProgress(),
    val isTestingVoice: Boolean = false,
    val activeEngineLabel: String = "",
)

class VoiceManagerViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsRepo = ReaderPreferencesRepository(appContext)
    private val modelDir = SherpaPiperEngine.defaultModelDir(appContext)

    private val _uiState = MutableStateFlow(VoiceManagerUiState())
    val uiState: StateFlow<VoiceManagerUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages = _messages.asSharedFlow()

    private var downloadJob: Job? = null
    private var previewPipeline: AudioPlaybackPipeline? = null
    private var previewObserveJob: Job? = null

    init {
        refreshModelStatus()
        viewModelScope.launch {
            prefsRepo.prefs.collect { prefs ->
                _uiState.update { state ->
                    state.copy(
                        preferSystemTts = prefs.preferSystemTts,
                        speechSpeed = prefs.speechSpeed,
                        activeEngineLabel = computeActiveEngineLabel(state.isPiperInstalled, prefs.preferSystemTts),
                    )
                }
            }
        }
    }

    fun refreshModelStatus() {
        viewModelScope.launch {
            val (installed, sizeBytes) = withContext(Dispatchers.IO) {
                val ok = SherpaPiperEngine.isModelAvailable(modelDir)
                val bytes = if (ok) VoiceModelManager.installedSizeBytes(modelDir) else 0L
                ok to bytes
            }
            _uiState.update { state ->
                state.copy(
                    isPiperInstalled = installed,
                    installedSizeBytes = sizeBytes,
                    activeEngineLabel = computeActiveEngineLabel(installed, state.preferSystemTts),
                )
            }
        }
    }

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            try {
                VoiceModelManager.downloadAndInstall(appContext) { progress ->
                    _uiState.update { it.copy(download = progress) }
                }
                prefsRepo.setPreferSystemTts(false)
                prefsRepo.dismissVoiceOnboarding()
                TtsPlaybackService.reloadEngine()
                refreshModelStatus()
                _messages.tryEmit("Paket suara Piper Indonesia siap digunakan offline.")
            } catch (_: CancellationException) {
                _uiState.update { it.copy(download = VoiceDownloadProgress()) }
                _messages.tryEmit("Unduhan dibatalkan.")
            } catch (e: Exception) {
                val msg = e.message ?: "Gagal mengunduh model suara."
                _uiState.update {
                    it.copy(
                        download = VoiceDownloadProgress(
                            phase = VoiceDownloadPhase.ERROR,
                            errorMessage = msg,
                        ),
                    )
                }
                _messages.tryEmit(msg)
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun deletePiperModel() {
        stopVoicePreview()
        TtsPlaybackService.stop(appContext)
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { VoiceModelManager.deleteModel(modelDir) }
            TtsPlaybackService.reloadEngine()
            refreshModelStatus()
            _messages.tryEmit(
                if (deleted) "Model suara Piper dihapus. Beralih ke Android System TTS."
                else "Gagal menghapus model suara.",
            )
        }
    }

    fun setPreferSystemTts(preferSystem: Boolean) {
        stopVoicePreview()
        viewModelScope.launch {
            prefsRepo.setPreferSystemTts(preferSystem)
            TtsPlaybackService.reloadEngine()
        }
    }

    fun toggleVoicePreview() {
        if (_uiState.value.isTestingVoice) {
            stopVoicePreview()
            return
        }
        TtsPlaybackService.stop(appContext)
        stopVoicePreview()

        val preferSystem = _uiState.value.preferSystemTts
        val speed = _uiState.value.speechSpeed
        val engine = createTtsEngine(appContext, preferSystemTts = preferSystem)
        val pipeline = AudioPlaybackPipeline(
            engine = engine,
            externalScope = viewModelScope,
        )
        pipeline.setSpeed(speed)
        pipeline.loadChapter(SAMPLE_TEST_SENTENCE)
        previewPipeline = pipeline
        _uiState.update { it.copy(isTestingVoice = true) }

        previewObserveJob = viewModelScope.launch {
            pipeline.progress.collect { progress ->
                if (progress.status == PlaybackStatus.COMPLETED || progress.status == PlaybackStatus.ERROR) {
                    if (progress.status == PlaybackStatus.ERROR) {
                        _messages.tryEmit(progress.errorMessage ?: "Gagal memutar contoh suara.")
                    }
                    stopVoicePreview()
                }
            }
        }
        pipeline.playFrom(0)
    }

    private fun stopVoicePreview() {
        previewObserveJob?.cancel()
        previewObserveJob = null
        previewPipeline?.release()
        previewPipeline = null
        _uiState.update { it.copy(isTestingVoice = false) }
    }

    private fun computeActiveEngineLabel(isPiperInstalled: Boolean, preferSystem: Boolean): String =
        if (isPiperInstalled && !preferSystem) "Piper Indonesia (Offline)" else "Android System TTS (id-ID)"

    override fun onCleared() {
        downloadJob?.cancel()
        stopVoicePreview()
        super.onCleared()
    }

    companion object {
        private const val SAMPLE_TEST_SENTENCE =
            "Halo, ini contoh suara Tutur. Membaca buku kini lebih tenang dan fokus."
    }
}

@Composable
fun VoiceManagerScreen(
    onBack: () -> Unit,
    isDarkTheme: Boolean,
    viewModel: VoiceManagerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDeleteDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val palette = LocalTuturPalette.current
    val animCanvas by animateColorAsState(palette.canvas, tween(200), label = "voiceCanvas")
    val animSurface by animateColorAsState(palette.surface, tween(200), label = "voiceSurface")
    val animTextPrimary by animateColorAsState(palette.textPrimary, tween(200), label = "voiceTextPrimary")
    val animTextSecondary by animateColorAsState(palette.textSecondary, tween(200), label = "voiceTextSecondary")
    val animAccent by animateColorAsState(palette.accent, tween(200), label = "voiceAccent")
    val onAccent = if (isDarkTheme) OnAccentDark else OnAccentLight

    val isBusyDownloading = state.download.phase == VoiceDownloadPhase.DOWNLOADING ||
        state.download.phase == VoiceDownloadPhase.EXTRACTING

    Scaffold(
        containerColor = animCanvas,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Surface(color = animSurface, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Kembali ke perpustakaan",
                            tint = animTextPrimary,
                        )
                    }
                    Column(modifier = Modifier.padding(start = 4.dp)) {
                        Text(
                            text = "Manajer Suara Offline",
                            style = MaterialTheme.typography.titleMedium,
                            color = animTextPrimary,
                        )
                        Text(
                            text = "Aktif: ${state.activeEngineLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = animTextSecondary,
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Card 1: Piper Indonesian Offline Neural Model
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = animSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = VoiceModelManager.MODEL_DISPLAY_NAME,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = animTextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        val statusText = if (state.isPiperInstalled) {
                            "Siap · ${VoiceModelManager.formatSizeMb(state.installedSizeBytes)}"
                        } else {
                            "Belum diunduh"
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (state.isPiperInstalled) animAccent.copy(alpha = 0.16f) else animTextPrimary.copy(alpha = 0.08f),
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (state.isPiperInstalled) animAccent else animTextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Suara neural Bahasa Indonesia 100% offline. Unduh 1x (~${VoiceModelManager.APPROX_DOWNLOAD_MB} MB) agar bacaan mengalir natural tanpa koneksi internet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = animTextSecondary,
                    )

                    if (isBusyDownloading) {
                        Spacer(Modifier.height(16.dp))
                        val fraction = state.download.fraction
                        if (state.download.phase == VoiceDownloadPhase.DOWNLOADING && fraction != null) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = animAccent,
                                trackColor = animTextSecondary.copy(alpha = 0.2f),
                                strokeCap = StrokeCap.Round,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = animAccent,
                                trackColor = animTextSecondary.copy(alpha = 0.2f),
                                strokeCap = StrokeCap.Round,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val progressLabel = when (state.download.phase) {
                            VoiceDownloadPhase.DOWNLOADING -> {
                                val dl = VoiceModelManager.formatSizeMb(state.download.bytesDownloaded)
                                val tot = if (state.download.totalBytes > 0) {
                                    VoiceModelManager.formatSizeMb(state.download.totalBytes)
                                } else {
                                    "~${VoiceModelManager.APPROX_DOWNLOAD_MB} MB"
                                }
                                "Mengunduh paket suara… $dl / $tot"
                            }
                            VoiceDownloadPhase.EXTRACTING -> "Mengekstrak & memverifikasi model…"
                            else -> ""
                        }
                        Text(
                            text = progressLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = animTextSecondary,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = viewModel::cancelDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Batalkan Unduhan", color = animTextPrimary)
                        }
                    } else if (!state.isPiperInstalled) {
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = viewModel::startDownload,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = animAccent,
                                contentColor = onAccent,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = "Unduh Paket Suara (${VoiceModelManager.APPROX_DOWNLOAD_MB} MB)",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                        if (state.download.phase == VoiceDownloadPhase.ERROR && state.download.errorMessage != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = state.download.errorMessage!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = animAccent,
                            )
                        }
                    } else {
                        Spacer(Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { showDeleteDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = animTextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Hapus Model Offline", color = animTextPrimary)
                        }
                    }
                }
            }

            // Card 2: Fallback Android System TTS
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = animSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gunakan Android System TTS",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = animTextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Fallback bawaan HP (0 MB). Aktif otomatis jika paket Piper belum diunduh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = animTextSecondary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.preferSystemTts,
                        onCheckedChange = viewModel::setPreferSystemTts,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = onAccent,
                            checkedTrackColor = animAccent,
                            uncheckedThumbColor = animTextSecondary,
                            uncheckedTrackColor = animCanvas,
                            uncheckedBorderColor = animTextSecondary.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier.semantics {
                            contentDescription = "Aktifkan fallback Android System TTS"
                        },
                    )
                }
            }

            // Card 3: Voice Preview ("Tes Suara")
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = animSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Uji Kualitas Suara",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = animTextPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Dengarkan satu kalimat contoh menggunakan engine aktif: ${state.activeEngineLabel}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = animTextSecondary,
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = viewModel::toggleVoicePreview,
                        enabled = !isBusyDownloading,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = animAccent,
                            contentColor = onAccent,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        if (state.isTestingVoice) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = onAccent,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Hentikan Tes Suara",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Tes Suara",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = animSurface,
            titleContentColor = animTextPrimary,
            textContentColor = animTextSecondary,
            title = { Text("Hapus Paket Suara Piper?") },
            text = {
                Text("Anda dapat mengunduhnya kembali kapan saja. Tanpa paket ini, Tutur akan memakai Android System TTS.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deletePiperModel()
                    },
                ) {
                    Text("Hapus", color = animAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Batal", color = animTextPrimary)
                }
            },
        )
    }
}
