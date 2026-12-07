package id.tutur.app.ui.reader

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import id.tutur.app.data.HighlightMode
import id.tutur.app.data.ReaderFont
import id.tutur.app.data.ReaderPrefs
import id.tutur.app.data.db.ChapterEntity
import id.tutur.app.service.SleepTimerState
import id.tutur.app.tts.AudioPlaybackPipeline
import id.tutur.app.tts.PlaybackStatus
import id.tutur.app.tts.TextProcessor
import id.tutur.app.ui.theme.LiterataFontFamily
import id.tutur.app.ui.theme.LocalTuturPalette
import id.tutur.app.ui.theme.OnAccentDark
import id.tutur.app.ui.theme.OnAccentLight
import id.tutur.app.ui.theme.PlusJakartaSansFontFamily
import id.tutur.app.ui.theme.TuturThemeMode
import id.tutur.app.ui.theme.paletteFor
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private enum class ReaderSheet {
    SPEED,
    DISPLAY,
    TOC,
    SLEEP_TIMER,
}

private val SPEED_PRESETS = listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.8f, 2.0f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: ReaderViewModel = viewModel(
        key = "reader_$bookId",
        factory = ReaderViewModel.factory(context.applicationContext as Application, bookId),
    )
    val state by viewModel.uiState.collectAsState()
    val haptic = LocalHapticFeedback.current

    val palette = LocalTuturPalette.current
    val animCanvas by animateColorAsState(palette.canvas, tween(200), label = "readerCanvas")
    val animSurface by animateColorAsState(palette.surface, tween(200), label = "readerSurface")
    val animTextPrimary by animateColorAsState(palette.textPrimary, tween(200), label = "readerTextPrimary")
    val animTextSecondary by animateColorAsState(palette.textSecondary, tween(200), label = "readerTextSecondary")
    val animAccent by animateColorAsState(palette.accent, tween(200), label = "readerAccent")
    val animHighlightSentence by animateColorAsState(palette.highlightSentence, tween(200), label = "readerHlSent")
    val animHighlightWord by animateColorAsState(palette.highlightWord, tween(200), label = "readerHlWord")
    val onAccent = if (state.prefs.themeMode.isDark) OnAccentDark else OnAccentLight

    var chromeVisible by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf<ReaderSheet?>(null) }
    var isAutoScrollPausedByUser by remember { mutableStateOf(false) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var scrolledInitialKey by remember { mutableStateOf<String?>(null) }
    var askedNotifPermission by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    fun ensureNotificationPermissionOnce() {
        if (askedNotifPermission || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            askedNotifPermission = true
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val listState = rememberLazyListState()

    // Auto-Resume: jump immediately to last saved sentence when opening a book or chapter
    LaunchedEffect(state.book?.id, state.currentChapterIndex, state.paragraphs.isNotEmpty()) {
        val id = state.book?.id ?: return@LaunchedEffect
        if (state.paragraphs.isEmpty()) return@LaunchedEffect
        val key = "${id}_${state.currentChapterIndex}"
        if (scrolledInitialKey == key) return@LaunchedEffect
        scrolledInitialKey = key

        if (state.activeSentenceIndex > 0) {
            val viewportHeight = listState.layoutInfo.viewportSize.height
            val topAnchorOffset = if (viewportHeight > 0) -(viewportHeight * 0.30f).roundToInt() else 0
            isProgrammaticScroll = true
            try {
                listState.scrollToItem(
                    index = state.activeParagraphIndex + 1,
                    scrollOffset = topAnchorOffset,
                )
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    // Auto-hide top bar in immersive focus mode while audio is actively playing
    LaunchedEffect(state.playbackStatus, activeSheet) {
        if (state.playbackStatus == PlaybackStatus.PLAYING && activeSheet == null) {
            delay(2_500L)
            chromeVisible = false
        } else {
            chromeVisible = true
        }
    }

    // Detect manual user scrolling so smart auto-scroll never fights the user
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress &&
            !isProgrammaticScroll &&
            state.playbackStatus == PlaybackStatus.PLAYING
        ) {
            isAutoScrollPausedByUser = true
        }
    }

    // Smart Auto-Scroll: keep active paragraph at ~30% from the top of the viewport
    LaunchedEffect(state.activeParagraphIndex, state.currentChapterIndex, state.playbackStatus, isAutoScrollPausedByUser) {
        val shouldFollow = !isAutoScrollPausedByUser &&
            state.paragraphs.isNotEmpty() &&
            (state.playbackStatus == PlaybackStatus.PLAYING || state.playbackStatus == PlaybackStatus.BUFFERING)
        if (!shouldFollow) return@LaunchedEffect

        val viewportHeight = listState.layoutInfo.viewportSize.height
        val topAnchorOffset = if (viewportHeight > 0) -(viewportHeight * 0.30f).roundToInt() else 0
        isProgrammaticScroll = true
        try {
            // +1 accounts for the chapter header item at index 0
            listState.animateScrollToItem(
                index = state.activeParagraphIndex + 1,
                scrollOffset = topAnchorOffset,
            )
        } finally {
            isProgrammaticScroll = false
        }
    }

    val bodyFontFamily = when (state.prefs.font) {
        ReaderFont.LITERATA -> LiterataFontFamily
        ReaderFont.JAKARTA_SANS -> PlusJakartaSansFontFamily
    }
    val bodyTextStyle = TextStyle(
        fontFamily = bodyFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = state.prefs.fontSizeSp.sp,
        lineHeight = (state.prefs.fontSizeSp * 1.55f).sp,
        color = animTextPrimary,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(animCanvas),
    ) {
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = animAccent)
                }
            }

            state.book == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.errorMessage ?: "Buku tidak ditemukan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = animTextSecondary,
                    )
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 96.dp,
                        bottom = 168.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "chapter_header_${state.currentChapterIndex}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { chromeVisible = !chromeVisible }
                                .padding(bottom = 8.dp),
                        ) {
                            Text(
                                text = "BAB ${state.currentChapterIndex + 1} DARI ${state.chapters.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = animTextSecondary,
                                letterSpacing = 1.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.currentChapter?.title ?: state.book!!.title,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = bodyFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = animTextPrimary,
                            )
                            Spacer(Modifier.height(12.dp))
                            HorizontalDivider(color = animTextSecondary.copy(alpha = 0.2f))
                        }
                    }

                    items(
                        items = state.paragraphs,
                        key = { "c${state.currentChapterIndex}_p${it.paragraphIndex}" },
                    ) { paragraph ->
                        val isActiveParagraph = paragraph.segments.any { it.index == state.activeSentenceIndex }
                        val effectiveSentenceIndex = if (isActiveParagraph) state.activeSentenceIndex else -1
                        val effectiveWordIndex = if (isActiveParagraph) state.activeWordIndex else -1

                        val annotated = remember(
                            paragraph,
                            effectiveSentenceIndex,
                            effectiveWordIndex,
                            state.prefs.highlightMode,
                            animHighlightSentence,
                            animHighlightWord,
                        ) {
                            buildParagraphAnnotatedString(
                                paragraph = paragraph,
                                activeSentenceIndex = effectiveSentenceIndex,
                                activeWordIndex = effectiveWordIndex,
                                highlightMode = state.prefs.highlightMode,
                                sentenceHighlightColor = animHighlightSentence,
                                wordHighlightColor = animHighlightWord,
                            )
                        }

                        var layoutResult by remember(paragraph) { mutableStateOf<TextLayoutResult?>(null) }

                        Text(
                            text = annotated,
                            style = bodyTextStyle,
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(paragraph, state.activeSentenceIndex, state.playbackStatus) {
                                    detectTapGestures { tapOffset ->
                                        val layout = layoutResult
                                        if (layout == null) {
                                            chromeVisible = !chromeVisible
                                            return@detectTapGestures
                                        }
                                        val charOffset = layout.getOffsetForPosition(tapOffset)
                                        val tappedSentence = findSentenceAtOffset(paragraph, charOffset)
                                        if (tappedSentence == null ||
                                            (tappedSentence == state.activeSentenceIndex &&
                                                state.playbackStatus == PlaybackStatus.PLAYING)
                                        ) {
                                            chromeVisible = !chromeVisible
                                        } else {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            isAutoScrollPausedByUser = false
                                            ensureNotificationPermissionOnce()
                                            viewModel.jumpToSentence(tappedSentence, autoPlay = true)
                                        }
                                    }
                                },
                        )
                    }
                }
            }
        }

        // Top Bar (Auto-Hide in focus reading mode)
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { -it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopBar(
                chapterTitle = state.currentChapter?.title ?: state.book?.title.orEmpty(),
                bookTitle = state.book?.title.orEmpty(),
                surfaceColor = animSurface,
                textPrimary = animTextPrimary,
                textSecondary = animTextSecondary,
                onBack = onBack,
                onOpenToc = { activeSheet = ReaderSheet.TOC },
                onOpenDisplay = { activeSheet = ReaderSheet.DISPLAY },
            )
        }

        // Floating "Kembali ke suara" pill when user scrolls away during playback
        AnimatedVisibility(
            visible = isAutoScrollPausedByUser && state.playbackStatus == PlaybackStatus.PLAYING,
            enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 128.dp),
        ) {
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isAutoScrollPausedByUser = false
                },
                shape = RoundedCornerShape(999.dp),
                color = animAccent,
                shadowElevation = 4.dp,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = onAccent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Kembali ke suara",
                        style = MaterialTheme.typography.labelLarge,
                        color = onAccent,
                    )
                }
            }
        }

        // Bottom Audio Dock (One-Handed Thumb Zone)
        if (!state.isLoading && state.book != null) {
            ReaderAudioDock(
                modifier = Modifier.align(Alignment.BottomCenter),
                status = state.playbackStatus,
                speed = state.prefs.speechSpeed,
                sentenceIndex = state.activeSentenceIndex,
                totalSentences = state.segments.size,
                engineName = state.engineName,
                errorMessage = state.errorMessage,
                sleepTimer = state.sleepTimer,
                surfaceColor = animSurface,
                textPrimary = animTextPrimary,
                textSecondary = animTextSecondary,
                accentColor = animAccent,
                onAccentColor = onAccent,
                onSpeedClick = { activeSheet = ReaderSheet.SPEED },
                onPreviousSentence = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isAutoScrollPausedByUser = false
                    viewModel.previousSentence()
                },
                onTogglePlayPause = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (state.playbackStatus != PlaybackStatus.PLAYING &&
                        state.playbackStatus != PlaybackStatus.BUFFERING
                    ) {
                        ensureNotificationPermissionOnce()
                    }
                    viewModel.togglePlayPause()
                },
                onNextSentence = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    isAutoScrollPausedByUser = false
                    viewModel.nextSentence()
                },
                onSleepTimerClick = { activeSheet = ReaderSheet.SLEEP_TIMER },
            )
        }
    }

    // Bottom Sheets (Speed / Aa Display Settings / Chapter TOC)
    when (activeSheet) {
        ReaderSheet.SPEED -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = animSurface,
                contentColor = animTextPrimary,
            ) {
                SpeedPickerSheetContent(
                    currentSpeed = state.prefs.speechSpeed,
                    accentColor = animAccent,
                    onAccentColor = onAccent,
                    textPrimary = animTextPrimary,
                    textSecondary = animTextSecondary,
                    onSpeedSelected = { newSpeed ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setSpeed(newSpeed)
                    },
                )
            }
        }

        ReaderSheet.DISPLAY -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = animSurface,
                contentColor = animTextPrimary,
            ) {
                DisplaySettingsSheetContent(
                    prefs = state.prefs,
                    accentColor = animAccent,
                    onAccentColor = onAccent,
                    textPrimary = animTextPrimary,
                    textSecondary = animTextSecondary,
                    onThemeSelected = viewModel::setThemeMode,
                    onFontSizeSelected = viewModel::setFontSizeSp,
                    onFontSelected = viewModel::setFont,
                    onHighlightModeSelected = viewModel::setHighlightMode,
                )
            }
        }

        ReaderSheet.TOC -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = animSurface,
                contentColor = animTextPrimary,
            ) {
                ChapterListSheetContent(
                    chapters = state.chapters,
                    currentChapterIndex = state.currentChapterIndex,
                    accentColor = animAccent,
                    textPrimary = animTextPrimary,
                    textSecondary = animTextSecondary,
                    onChapterSelected = { idx ->
                        activeSheet = null
                        isAutoScrollPausedByUser = false
                        viewModel.selectChapter(idx)
                    },
                )
            }
        }

        ReaderSheet.SLEEP_TIMER -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = animSurface,
                contentColor = animTextPrimary,
            ) {
                SleepTimerSheetContent(
                    sleepTimer = state.sleepTimer,
                    accentColor = animAccent,
                    onAccentColor = onAccent,
                    textPrimary = animTextPrimary,
                    textSecondary = animTextSecondary,
                    onPresetSelected = { preset ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.setSleepTimer(preset)
                        activeSheet = null
                    },
                )
            }
        }

        null -> Unit
    }
}

@Composable
private fun ReaderTopBar(
    chapterTitle: String,
    bookTitle: String,
    surfaceColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onBack: () -> Unit,
    onOpenToc: () -> Unit,
    onOpenDisplay: () -> Unit,
) {
    Surface(
        color = surfaceColor,
        shadowElevation = 2.dp,
    ) {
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
                    tint = textPrimary,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
            ) {
                Text(
                    text = chapterTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (bookTitle.isNotBlank() && bookTitle != chapterTitle) {
                    Text(
                        text = bookTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            IconButton(
                onClick = onOpenToc,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.List,
                    contentDescription = "Daftar bab",
                    tint = textPrimary,
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenDisplay)
                    .semantics { contentDescription = "Pengaturan tampilan teks" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Aa",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = textPrimary,
                )
            }
        }
    }
}

@Composable
private fun ReaderAudioDock(
    modifier: Modifier = Modifier,
    status: PlaybackStatus,
    speed: Float,
    sentenceIndex: Int,
    totalSentences: Int,
    engineName: String,
    errorMessage: String?,
    sleepTimer: SleepTimerState,
    surfaceColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onAccentColor: Color,
    onSpeedClick: () -> Unit,
    onPreviousSentence: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextSentence: () -> Unit,
    onSleepTimerClick: () -> Unit,
) {
    val progressFraction = if (totalSentences <= 1) {
        if (totalSentences == 1) 1f else 0f
    } else {
        (sentenceIndex.toFloat() / (totalSentences - 1).toFloat()).coerceIn(0f, 1f)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = surfaceColor,
        shadowElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = accentColor,
                trackColor = textSecondary.copy(alpha = 0.18f),
                strokeCap = StrokeCap.Butt,
                drawStopIndicator = {},
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val statusLabel = when {
                    errorMessage != null -> errorMessage
                    totalSentences > 0 -> "Kalimat ${sentenceIndex + 1} / $totalSentences"
                    else -> "Siap dibaca"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (errorMessage != null) accentColor else textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (sleepTimer.isActive) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SleepMoonIcon(
                            tint = accentColor,
                            filled = true,
                            contentDescription = "",
                            iconSize = 14.dp,
                        )
                        Text(
                            text = sleepTimer.formatBadge(),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = accentColor,
                        )
                    }
                } else if (engineName.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = engineName,
                        style = MaterialTheme.typography.labelSmall,
                        color = textSecondary.copy(alpha = 0.85f),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Speed button (min 48dp touch target)
                Surface(
                    onClick = onSpeedClick,
                    shape = RoundedCornerShape(12.dp),
                    color = textPrimary.copy(alpha = 0.07f),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "Atur kecepatan suara ${formatSpeed(speed)}" },
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = formatSpeed(speed),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = textPrimary,
                        )
                    }
                }

                // Previous sentence (48dp)
                IconButton(
                    onClick = onPreviousSentence,
                    modifier = Modifier.size(48.dp),
                ) {
                    SkipSentenceIcon(
                        isNext = false,
                        tint = textPrimary,
                        contentDescription = "Kalimat sebelumnya",
                    )
                }

                // Primary Play / Pause button (56dp)
                Surface(
                    onClick = onTogglePlayPause,
                    shape = CircleShape,
                    color = accentColor,
                    modifier = Modifier
                        .size(56.dp)
                        .semantics {
                            contentDescription = if (status == PlaybackStatus.PLAYING) "Jeda bacaan" else "Putar bacaan"
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when (status) {
                            PlaybackStatus.BUFFERING -> {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    color = onAccentColor,
                                    strokeWidth = 2.5.dp,
                                )
                            }
                            PlaybackStatus.PLAYING -> {
                                PauseBarsIcon(tint = onAccentColor)
                            }
                            else -> {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = onAccentColor,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                    }
                }

                // Next sentence (48dp)
                IconButton(
                    onClick = onNextSentence,
                    modifier = Modifier.size(48.dp),
                ) {
                    SkipSentenceIcon(
                        isNext = true,
                        tint = textPrimary,
                        contentDescription = "Kalimat berikutnya",
                    )
                }

                // Sleep Timer button (48dp)
                Surface(
                    onClick = onSleepTimerClick,
                    shape = CircleShape,
                    color = if (sleepTimer.isActive) accentColor.copy(alpha = 0.14f) else Color.Transparent,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        SleepMoonIcon(
                            tint = if (sleepTimer.isActive) accentColor else textPrimary,
                            filled = sleepTimer.isActive,
                            contentDescription = if (sleepTimer.isActive) {
                                "Timer tidur aktif ${sleepTimer.formatBadge()}"
                            } else {
                                "Atur timer tidur"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedPickerSheetContent(
    currentSpeed: Float,
    accentColor: Color,
    onAccentColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onSpeedSelected: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Kecepatan Suara",
                style = MaterialTheme.typography.titleMedium,
                color = textPrimary,
            )
            Text(
                text = formatSpeed(currentSpeed),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SPEED_PRESETS.forEach { preset ->
                val selected = kotlin.math.abs(currentSpeed - preset) < 0.03f
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) accentColor else textPrimary.copy(alpha = 0.08f),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSpeedSelected(preset) },
                        ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = formatSpeed(preset),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) onAccentColor else textPrimary,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Slider(
            value = currentSpeed,
            onValueChange = { raw ->
                val stepped = (raw * 20f).roundToInt() / 20f
                onSpeedSelected(stepped)
            },
            valueRange = AudioPlaybackPipeline.MIN_SPEED..AudioPlaybackPipeline.MAX_SPEED,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = textSecondary.copy(alpha = 0.25f),
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("0.75x", style = MaterialTheme.typography.labelSmall, color = textSecondary)
            Text("1.0x", style = MaterialTheme.typography.labelSmall, color = textSecondary)
            Text("2.0x", style = MaterialTheme.typography.labelSmall, color = textSecondary)
        }
    }
}

@Composable
private fun DisplaySettingsSheetContent(
    prefs: ReaderPrefs,
    accentColor: Color,
    onAccentColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onThemeSelected: (TuturThemeMode) -> Unit,
    onFontSizeSelected: (Int) -> Unit,
    onFontSelected: (ReaderFont) -> Unit,
    onHighlightModeSelected: (HighlightMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(
            text = "Tampilan Membaca",
            style = MaterialTheme.typography.titleMedium,
            color = textPrimary,
        )

        // Theme selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tema Kertas", style = MaterialTheme.typography.labelLarge, color = textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TuturThemeMode.entries.forEach { mode ->
                    val modePalette = paletteFor(mode)
                    val selected = prefs.themeMode == mode
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = modePalette.canvas,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) accentColor else textSecondary.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onThemeSelected(mode) },
                            ),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = modePalette.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Font size selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Ukuran Teks", style = MaterialTheme.typography.labelLarge, color = textSecondary)
                Text("${prefs.fontSizeSp} sp", style = MaterialTheme.typography.labelLarge, color = textPrimary)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    onClick = { onFontSizeSelected(prefs.fontSizeSp - 2) },
                    shape = RoundedCornerShape(12.dp),
                    color = textPrimary.copy(alpha = 0.08f),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("A-", style = MaterialTheme.typography.labelLarge, color = textPrimary)
                    }
                }

                Slider(
                    value = prefs.fontSizeSp.toFloat(),
                    onValueChange = { onFontSizeSelected(it.roundToInt()) },
                    valueRange = ReaderPrefs.MIN_FONT_SIZE_SP.toFloat()..ReaderPrefs.MAX_FONT_SIZE_SP.toFloat(),
                    steps = (ReaderPrefs.MAX_FONT_SIZE_SP - ReaderPrefs.MIN_FONT_SIZE_SP) / 2 - 1,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = textSecondary.copy(alpha = 0.25f),
                    ),
                )

                Surface(
                    onClick = { onFontSizeSelected(prefs.fontSizeSp + 2) },
                    shape = RoundedCornerShape(12.dp),
                    color = textPrimary.copy(alpha = 0.08f),
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("A+", style = MaterialTheme.typography.titleMedium, color = textPrimary)
                    }
                }
            }
        }

        // Font family selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Jenis Huruf", style = MaterialTheme.typography.labelLarge, color = textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ReaderFont.entries.forEach { font ->
                    val selected = prefs.font == font
                    val family = if (font == ReaderFont.LITERATA) LiterataFontFamily else PlusJakartaSansFontFamily
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accentColor else textPrimary.copy(alpha = 0.08f),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onFontSelected(font) },
                            ),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp)) {
                            Text(
                                text = font.label,
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = family),
                                color = if (selected) onAccentColor else textPrimary,
                            )
                        }
                    }
                }
            }
        }

        // Highlight mode selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sorotan Suara", style = MaterialTheme.typography.labelLarge, color = textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HighlightMode.entries.forEach { mode ->
                    val selected = prefs.highlightMode == mode
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accentColor else textPrimary.copy(alpha = 0.08f),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onHighlightModeSelected(mode) },
                            ),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) onAccentColor else textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterListSheetContent(
    chapters: List<ChapterEntity>,
    currentChapterIndex: Int,
    accentColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onChapterSelected: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = "Daftar Bab (${chapters.size})",
            style = MaterialTheme.typography.titleMedium,
            color = textPrimary,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp),
        ) {
            items(chapters, key = { it.id }) { chapter ->
                val isCurrent = chapter.index == currentChapterIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable { onChapterSelected(chapter.index) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${chapter.index + 1}.",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isCurrent) accentColor else textSecondary,
                    )
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isCurrent) accentColor else textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PauseBarsIcon(tint: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val barWidth = size.width * 0.26f
        val barHeight = size.height * 0.78f
        val top = (size.height - barHeight) / 2f
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.16f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(size.width * 0.58f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = radius,
        )
    }
}

@Composable
private fun SkipSentenceIcon(
    isNext: Boolean,
    tint: Color,
    contentDescription: String,
) {
    Canvas(
        modifier = Modifier
            .size(22.dp)
            .semantics { this.contentDescription = contentDescription },
    ) {
        val barWidth = size.width * 0.12f
        val top = size.height * 0.18f
        val bottom = size.height * 0.82f
        val midY = size.height * 0.5f

        if (isNext) {
            val tri = Path().apply {
                moveTo(size.width * 0.16f, top)
                lineTo(size.width * 0.68f, midY)
                lineTo(size.width * 0.16f, bottom)
                close()
            }
            drawPath(tri, color = tint)
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.74f, top),
                size = Size(barWidth, bottom - top),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        } else {
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.14f, top),
                size = Size(barWidth, bottom - top),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
            val tri = Path().apply {
                moveTo(size.width * 0.84f, top)
                lineTo(size.width * 0.32f, midY)
                lineTo(size.width * 0.84f, bottom)
                close()
            }
            drawPath(tri, color = tint)
        }
    }
}

internal fun buildParagraphAnnotatedString(
    paragraph: ReaderParagraph,
    activeSentenceIndex: Int,
    activeWordIndex: Int,
    highlightMode: HighlightMode,
    sentenceHighlightColor: Color,
    wordHighlightColor: Color,
): AnnotatedString = buildAnnotatedString {
    append(paragraph.text)
    if (highlightMode == HighlightMode.OFF) return@buildAnnotatedString

    val activeSeg = paragraph.segments.firstOrNull { it.index == activeSentenceIndex }
        ?: return@buildAnnotatedString

    val sentStart = (activeSeg.startChar - paragraph.startCharInChapter).coerceIn(0, paragraph.text.length)
    val sentEnd = (activeSeg.endChar - paragraph.startCharInChapter).coerceIn(sentStart, paragraph.text.length)
    if (sentStart >= sentEnd) return@buildAnnotatedString

    addStyle(
        style = SpanStyle(background = sentenceHighlightColor),
        start = sentStart,
        end = sentEnd,
    )

    if (highlightMode == HighlightMode.WORD_AND_SENTENCE) {
        val timings = TextProcessor.estimateWordTimings(activeSeg.text)
        val activeWord = timings.getOrNull(activeWordIndex)
        if (activeWord != null) {
            val wStart = (sentStart + activeWord.startCharInSentence).coerceIn(sentStart, sentEnd)
            val wEnd = (sentStart + activeWord.endCharInSentence).coerceIn(wStart, sentEnd)
            if (wStart < wEnd) {
                addStyle(
                    style = SpanStyle(
                        background = wordHighlightColor,
                        fontWeight = FontWeight.Medium,
                    ),
                    start = wStart,
                    end = wEnd,
                )
            }
        }
    }
}

internal fun findSentenceAtOffset(paragraph: ReaderParagraph, charOffsetInParagraph: Int): Int? {
    val chapterOffset = paragraph.startCharInChapter + charOffsetInParagraph
    val exact = paragraph.segments.firstOrNull { chapterOffset in it.startChar..it.endChar }
    if (exact != null) return exact.index
    return paragraph.segments.minByOrNull { seg ->
        when {
            chapterOffset < seg.startChar -> seg.startChar - chapterOffset
            chapterOffset > seg.endChar -> chapterOffset - seg.endChar
            else -> 0
        }
    }?.index
}

internal fun formatSpeed(speed: Float): String {
    val rounded = (speed * 100f).roundToInt()
    return if (rounded % 10 == 0) {
        String.format(Locale.US, "%.1fx", speed)
    } else {
        String.format(Locale.US, "%.2fx", speed)
    }
}
