package dev.lobha.remapper.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lobha.remapper.ActionSpec
import dev.lobha.remapper.AppFormatters
import dev.lobha.remapper.ActionType

@Composable
internal fun ActionSheet(
    title: String,
    subtitle: String,
    current: ActionSpec,
    onDismiss: () -> Unit,
    onPick: (ActionType) -> Unit,
) {
    PickerSheet(
        title = title,
        subtitle = subtitle,
        placeholder = "> Search actions",
        groups = ActionType.categories.mapIndexed { index, category ->
            PickerGroup(
                "${(index + 1).toString().padStart(2, '0')} · $category",
                ActionType.entries.filter { it.category == category },
            )
        },
        searchText = { it.label },
        onDismiss = onDismiss,
        onPick = onPick,
    ) { type ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                type.label,
                fontSize = 15.sp,
                fontWeight = if (type == current.type) FontWeight.SemiBold else FontWeight.Normal,
                color = if (type == current.type) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
            )
            if (type == current.type) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "✓",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AppSheet(
    apps: List<AppEntry>,
    onDismiss: () -> Unit,
    onPick: (AppEntry) -> Unit,
    title: String = "Open an app",
) {
    PickerSheet(
        title = title,
        placeholder = "> Search apps",
        groups = listOf(PickerGroup(null, apps)),
        searchText = { it.label },
        rowKey = { it.pkg },
        onDismiss = onDismiss,
        onPick = onPick,
    ) { app ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(app.label, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(
                AppFormatters.disclosureChevron(
                    LocalLayoutDirection.current == LayoutDirection.Rtl,
                ),
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

