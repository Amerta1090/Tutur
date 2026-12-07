package id.tutur.app.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import id.tutur.app.service.SleepTimerPreset
import id.tutur.app.service.SleepTimerState

@Composable
fun SleepTimerSheetContent(
    sleepTimer: SleepTimerState,
    accentColor: Color,
    onAccentColor: Color,
    textPrimary: Color,
    textSecondary: Color,
    onPresetSelected: (SleepTimerPreset) -> Unit,
) {
    val rows = SleepTimerPreset.entries.chunked(2)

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
                text = "Timer Tidur",
                style = MaterialTheme.typography.titleMedium,
                color = textPrimary,
            )
            Text(
                text = if (sleepTimer.isActive) sleepTimer.formatBadge() else "Nonaktif",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (sleepTimer.isActive) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (sleepTimer.isActive) accentColor else textSecondary,
            )
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = "Volume mengecil perlahan 5 detik sebelum berhenti otomatis.",
            style = MaterialTheme.typography.bodySmall,
            color = textSecondary,
        )

        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowPresets.forEach { preset ->
                        val selected = sleepTimer.preset == preset
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) accentColor else textPrimary.copy(alpha = 0.08f),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { onPresetSelected(preset) },
                                ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) onAccentColor else textPrimary,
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
internal fun SleepMoonIcon(
    tint: Color,
    filled: Boolean,
    contentDescription: String,
    iconSize: Dp = 22.dp,
) {
    Canvas(
        modifier = Modifier
            .size(iconSize)
            .semantics {
                if (contentDescription.isNotEmpty()) {
                    this.contentDescription = contentDescription
                }
            },
    ) {
        val w = size.width
        val h = size.height
        val outer = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(w * 0.14f, h * 0.14f, w * 0.86f, h * 0.86f))
        }
        val cutout = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(w * 0.36f, h * 0.06f, w * 0.98f, h * 0.70f))
        }
        val crescent = Path.combine(PathOperation.Difference, outer, cutout)
        if (filled) {
            drawPath(path = crescent, color = tint)
        } else {
            drawPath(path = crescent, color = tint, style = Stroke(width = w * 0.085f))
        }
        if (filled) {
            drawCircle(color = tint, radius = w * 0.06f, center = Offset(w * 0.78f, h * 0.24f))
        }
    }
}
