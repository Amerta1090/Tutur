package id.tutur.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import id.tutur.app.ui.theme.LocalTuturPalette
import id.tutur.app.ui.theme.TuturThemeMode

@Composable
fun HomeSmokeScreen(
    currentTheme: TuturThemeMode,
    onThemeSelected: (TuturThemeMode) -> Unit,
) {
    val palette = LocalTuturPalette.current
    val animCanvas by animateColorAsState(palette.canvas, tween(200), label = "canvas")
    val animSurface by animateColorAsState(palette.surface, tween(200), label = "surface")
    val animTextPrimary by animateColorAsState(palette.textPrimary, tween(200), label = "textPrimary")

    val highlightedParagraph = buildAnnotatedString {
        append("Di sudut ruang yang tenang, ")
        withStyle(SpanStyle(background = palette.highlightSentence)) {
            append("suara yang mengalir lembut membuat setiap ")
            withStyle(SpanStyle(background = palette.highlightWord)) {
                append("halaman")
            }
            append(" terasa lebih hidup dan mudah diikuti.")
        }
        append(" Mata tak lagi cepat lelah, pikiran pun tetap terjaga hingga akhir bab.")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(animCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Header minimal (editorial, zero clutter)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            Text(
                text = "Tutur",
                style = MaterialTheme.typography.headlineSmall,
                color = animTextPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Pratinjau Tipografi & Tema · Sprint 01",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
            )
        }

        // Area baca dengan margin 24dp dan jarak paragraf 14dp sesuai design.md
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Bab I — Ketenangan Membaca",
                style = MaterialTheme.typography.titleMedium,
                color = palette.accent,
            )
            Text(
                text = highlightedParagraph,
                style = MaterialTheme.typography.bodyLarge,
                color = animTextPrimary,
            )
            Text(
                text = "Tutur dirancang sebagai teman membaca offline berbahasa Indonesia. " +
                    "Palet Sepia hangat meredam cahaya biru layar, sementara mode Malam " +
                    "menghindari hitam pekat agar teks tetap lembut di ruangan redup.",
                style = MaterialTheme.typography.bodyLarge,
                color = animTextPrimary,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Thumb-zone theme switcher (min touch target 48dp)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            color = animSurface,
            shape = RoundedCornerShape(20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TuturThemeMode.entries.forEach { mode ->
                    val selected = mode == currentTheme
                    val chipBg by animateColorAsState(
                        targetValue = if (selected) palette.accent else animCanvas,
                        animationSpec = tween(200),
                        label = "chipBg",
                    )
                    val chipText = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        animTextPrimary
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(chipBg)
                            .clickable(role = Role.RadioButton) { onThemeSelected(mode) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = chipText,
                        )
                    }
                }
            }
        }
    }
}
