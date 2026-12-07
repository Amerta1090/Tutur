package id.tutur.app.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import id.tutur.app.data.db.BookEntity
import id.tutur.app.ui.theme.LiterataFontFamily
import id.tutur.app.ui.theme.LocalTuturPalette
import id.tutur.app.ui.theme.TuturThemeMode
import kotlin.math.ceil

private val SUPPORTED_MIME_TYPES = arrayOf(
    "text/plain",
    "application/epub+zip",
    "application/pdf",
)

@Composable
fun LibraryScreen(
    currentTheme: TuturThemeMode,
    onThemeSelected: (TuturThemeMode) -> Unit,
    onOpenBook: (Long) -> Unit = {},
    onOpenVoiceManager: () -> Unit = {},
    showVoiceOnboarding: Boolean = false,
    onDismissVoiceOnboarding: () -> Unit = {},
    viewModel: LibraryViewModel = viewModel(),
) {
    val booksState by viewModel.books.collectAsState()
    val isImporting by viewModel.isImporting.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var bookToDelete by remember { mutableStateOf<BookEntity?>(null) }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importBook(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val palette = LocalTuturPalette.current
    val animCanvas by animateColorAsState(palette.canvas, tween(200), label = "canvas")
    val animSurface by animateColorAsState(palette.surface, tween(200), label = "surface")
    val animTextPrimary by animateColorAsState(palette.textPrimary, tween(200), label = "textPrimary")
    val animTextSecondary by animateColorAsState(palette.textSecondary, tween(200), label = "textSecondary")
    val animAccent by animateColorAsState(palette.accent, tween(200), label = "accent")
    val animHighlight by animateColorAsState(palette.highlightSentence, tween(200), label = "highlight")

    val triggerImport = { openDocumentLauncher.launch(SUPPORTED_MIME_TYPES) }

    Scaffold(
        containerColor = animCanvas,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            if (!booksState.isNullOrEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { if (!isImporting) triggerImport() },
                    containerColor = animAccent,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    icon = {
                        if (isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                    },
                    text = {
                        Text(
                            text = if (isImporting) "Mengimpor…" else "Impor Buku",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                    },
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LibraryHeader(
                currentTheme = currentTheme,
                onThemeSelected = onThemeSelected,
                onOpenVoiceManager = onOpenVoiceManager,
                surfaceColor = animSurface,
                canvasColor = animCanvas,
                textPrimary = animTextPrimary,
                textSecondary = animTextSecondary,
                accentColor = animAccent,
            )

            val books = booksState
            when {
                books == null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = animAccent)
                    }
                }
                books.isEmpty() -> {
                    EmptyLibraryState(
                        isImporting = isImporting,
                        surfaceColor = animSurface,
                        highlightColor = animHighlight,
                        textPrimary = animTextPrimary,
                        textSecondary = animTextSecondary,
                        accentColor = animAccent,
                        onImportClick = triggerImport,
                        onLoadSampleClick = viewModel::loadSampleBook,
                    )
                }
                else -> {
                    val heroBook = books.first()
                    val otherBooks = books.drop(1)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 20.dp,
                            end = 20.dp,
                            top = 8.dp,
                            bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (showVoiceOnboarding) {
                            item(key = "voice-onboarding") {
                                VoiceOnboardingCard(
                                    surfaceColor = animSurface,
                                    textPrimary = animTextPrimary,
                                    textSecondary = animTextSecondary,
                                    accentColor = animAccent,
                                    onDownloadClick = onOpenVoiceManager,
                                    onUseSystemClick = onDismissVoiceOnboarding,
                                )
                            }
                        }

                        item(key = "hero-${heroBook.id}") {
                            ContinueReadingHeroCard(
                                book = heroBook,
                                surfaceColor = animSurface,
                                highlightColor = animHighlight,
                                textPrimary = animTextPrimary,
                                textSecondary = animTextSecondary,
                                accentColor = animAccent,
                                onOpen = {
                                    viewModel.openBook(heroBook)
                                    onOpenBook(heroBook.id)
                                },
                                onDeleteRequest = { bookToDelete = heroBook },
                            )
                        }

                        if (otherBooks.isNotEmpty()) {
                            item(key = "section-header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Koleksi Lainnya",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = animTextPrimary,
                                    )
                                    Text(
                                        text = "${books.size} buku",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = animTextSecondary,
                                    )
                                }
                            }

                            items(otherBooks, key = { it.id }) { book ->
                                BookListRow(
                                    book = book,
                                    surfaceColor = animSurface,
                                    highlightColor = animHighlight,
                                    textPrimary = animTextPrimary,
                                    textSecondary = animTextSecondary,
                                    accentColor = animAccent,
                                    onOpen = {
                                        viewModel.openBook(book)
                                        onOpenBook(book.id)
                                    },
                                    onDeleteRequest = { bookToDelete = book },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    bookToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { bookToDelete = null },
            containerColor = animSurface,
            titleContentColor = animTextPrimary,
            textContentColor = animTextSecondary,
            title = { Text("Hapus buku?", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    "\"${target.title}\" dan seluruh progres bacanya akan dihapus dari perpustakaan.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteBook(target)
                        bookToDelete = null
                    },
                ) {
                    Text("Hapus", color = animAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { bookToDelete = null }) {
                    Text("Batal", color = animTextSecondary)
                }
            },
        )
    }
}

@Composable
private fun LibraryHeader(
    currentTheme: TuturThemeMode,
    onThemeSelected: (TuturThemeMode) -> Unit,
    onOpenVoiceManager: () -> Unit,
    surfaceColor: Color,
    canvasColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Tutur",
                style = MaterialTheme.typography.headlineSmall,
                color = textPrimary,
            )
            Text(
                text = "Perpustakaan",
                style = MaterialTheme.typography.bodyMedium,
                color = textSecondary,
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onOpenVoiceManager,
                color = surfaceColor,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Pengaturan suara offline" },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    VoiceWaveIcon(tint = textPrimary)
                }
            }

            Surface(
                color = surfaceColor,
                shape = RoundedCornerShape(14.dp),
            ) {
            Row(
                modifier = Modifier
                    .selectableGroup()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TuturThemeMode.entries.forEach { mode ->
                    val selected = mode == currentTheme
                    val chipBg by animateColorAsState(
                        targetValue = if (selected) accentColor else canvasColor.copy(alpha = 0f),
                        animationSpec = tween(200),
                        label = "themeChipBg",
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .selectable(
                                selected = selected,
                                role = Role.RadioButton,
                                onClick = { onThemeSelected(mode) },
                            )
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(chipBg)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else textPrimary,
                            )
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun VoiceWaveIcon(tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val barWidth = size.width * 0.16f
        val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
        val heights = listOf(0.42f, 0.84f, 0.56f)
        val xPositions = listOf(0.18f, 0.42f, 0.66f)
        for (i in heights.indices) {
            val h = size.height * heights[i]
            val top = (size.height - h) / 2f
            drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * xPositions[i], top),
                size = Size(barWidth, h),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun VoiceOnboardingCard(
    surfaceColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onDownloadClick: () -> Unit,
    onUseSystemClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = surfaceColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Pasang Suara Offline Indonesia",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Unduh paket Piper 1x (~64 MB) untuk suara bacaan yang lebih natural tanpa internet, atau pakai suara bawaan HP dulu.",
                style = MaterialTheme.typography.bodySmall,
                color = textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onDownloadClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Unduh (64 MB)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                OutlinedButton(
                    onClick = onUseSystemClick,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "Pakai Sistem",
                        style = MaterialTheme.typography.labelLarge,
                        color = textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: BookEntity,
    surfaceColor: Color,
    highlightColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onOpen: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = surfaceColor,
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookInitialCover(
                    title = book.title,
                    width = 64.dp,
                    height = 88.dp,
                    backgroundColor = highlightColor,
                    spineColor = accentColor,
                    textColor = textPrimary,
                    fontSizeSp = 24,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "LANJUTKAN MEMBACA",
                            style = MaterialTheme.typography.labelSmall.copy(
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = accentColor,
                        )
                        IconButton(
                            onClick = onDeleteRequest,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Hapus ${book.title}",
                                tint = textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = LiterataFontFamily,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                        ),
                        color = textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FormatBadge(
                            format = book.format,
                            backgroundColor = highlightColor,
                            textColor = textPrimary,
                        )
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LinearProgressIndicator(
                    progress = { (book.progressPercent.coerceIn(0, 100)) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = accentColor,
                    trackColor = highlightColor,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
                Text(
                    text = "${book.progressPercent}% · ${formatRemainingTime(book.wordCount, book.progressPercent)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = textSecondary,
                )
            }

            Button(
                onClick = onOpen,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (book.progressPercent > 0) "Lanjutkan Membaca" else "Mulai Membaca",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun BookListRow(
    book: BookEntity,
    surfaceColor: Color,
    highlightColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onOpen: () -> Unit,
    onDeleteRequest: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen),
        color = surfaceColor,
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BookInitialCover(
                title = book.title,
                width = 44.dp,
                height = 60.dp,
                backgroundColor = highlightColor,
                spineColor = accentColor,
                textColor = textPrimary,
                fontSizeSp = 17,
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FormatBadge(
                        format = book.format,
                        backgroundColor = highlightColor,
                        textColor = textPrimary,
                    )
                    Text(
                        text = "${book.totalChapters} bab · ${book.progressPercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = textSecondary,
                    )
                }
            }

            IconButton(
                onClick = onDeleteRequest,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Hapus ${book.title}",
                    tint = textSecondary,
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    isImporting: Boolean,
    surfaceColor: Color,
    highlightColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    accentColor: Color,
    onImportClick: () -> Unit,
    onLoadSampleClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = surfaceColor,
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(highlightColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Aa",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = LiterataFontFamily,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = accentColor,
                    )
                }

                Text(
                    text = "Perpustakaan masih kosong",
                    style = MaterialTheme.typography.titleMedium,
                    color = textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Impor buku TXT, EPUB, atau PDF dari penyimpanan HP Anda, atau langsung coba cerita bawaan.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = textSecondary,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onImportClick,
                    enabled = !isImporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isImporting) "Mengimpor…" else "Impor Buku",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }

                OutlinedButton(
                    onClick = onLoadSampleClick,
                    enabled = !isImporting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text = "Coba Contoh Cerita",
                        style = MaterialTheme.typography.labelLarge,
                        color = textPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BookInitialCover(
    title: String,
    width: Dp,
    height: Dp,
    backgroundColor: Color,
    spineColor: Color,
    textColor: Color,
    fontSizeSp: Int,
) {
    val initials = remember(title) { extractInitials(title) }
    Row(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor),
    ) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .fillMaxHeight()
                .background(spineColor),
        )
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = LiterataFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSizeSp.sp,
                ),
                color = textColor,
            )
        }
    }
}

@Composable
private fun FormatBadge(
    format: String,
    backgroundColor: Color,
    textColor: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = format.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = textColor,
        )
    }
}

internal fun extractInitials(title: String): String {
    val words = title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "B"
        words.size == 1 -> words[0].take(2).uppercase()
        else -> "${words[0].first()}${words[1].first()}".uppercase()
    }
}

internal fun formatRemainingTime(wordCount: Int, progressPercent: Int): String {
    if (wordCount <= 0) return "Estimasi belum tersedia"
    val remainingFraction = (100 - progressPercent.coerceIn(0, 100)) / 100.0
    if (remainingFraction <= 0.0) return "Selesai dibaca"
    // Rata-rata kecepatan baca/TTS Bahasa Indonesia ~165 kata per menit
    val minutes = ceil((wordCount * remainingFraction) / 165.0).toInt().coerceAtLeast(1)
    return if (minutes < 60) {
        "Sisa ~$minutes mnt"
    } else {
        val hours = minutes / 60
        val remMin = minutes % 60
        if (remMin == 0) "Sisa ~$hours jam" else "Sisa ~$hours jam $remMin mnt"
    }
}
