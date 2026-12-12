package dev.lobha.remapper.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One group of rows in a picker sheet; a null title renders no header. */
data class PickerGroup<T>(val title: String?, val items: List<T>)

/** Flattened rows, so the sheet stays lazy even with hundreds of apps. */
sealed interface PickerEntry<out T> {
    data class Header(val title: String) : PickerEntry<Nothing>
    data class Item<T>(val value: T) : PickerEntry<T>
}

/**
 * Filters groups case-insensitively and flattens them into rows. Groups that
 * end up empty disappear, header included.
 */
fun <T> pickerEntries(
    groups: List<PickerGroup<T>>,
    query: String,
    searchText: (T) -> String,
): List<PickerEntry<T>> {
    val shown = groups.mapNotNull { group ->
        val items = group.items.filter {
            query.isBlank() || searchText(it).contains(query, ignoreCase = true)
        }
        if (items.isEmpty()) null else group.copy(items = items)
    }
    return shown.flatMap { group ->
        val header = group.title?.let { listOf(PickerEntry.Header(it)) }.orEmpty()
        header + group.items.map { PickerEntry.Item(it) }
    }
}

/**
 * The one searchable bottom sheet behind every picker: modal chrome, search
 * field, grouped lazy list. Callers supply data and a row renderer.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun <T> PickerSheet(
    title: String,
    placeholder: String,
    groups: List<PickerGroup<T>>,
    searchText: (T) -> String,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit,
    subtitle: String? = null,
    rowKey: (T) -> Any = { searchText(it) },
    row: @Composable (T) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val entries = remember(query, groups) { pickerEntries(groups, query, searchText) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(100))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)),
            )
        },
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(
                title,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(placeholder, fontSize = 13.sp) },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor =
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    unfocusedContainerColor =
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                    cursorColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                items(
                    items = entries,
                    key = { entry ->
                        when (entry) {
                            is PickerEntry.Header -> "h:${entry.title}"
                            is PickerEntry.Item -> "i:${rowKey(entry.value)}"
                        }
                    },
                ) { entry ->
                    when (entry) {
                        is PickerEntry.Header -> Text(
                            entry.title.uppercase(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.8.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp, bottom = 2.dp),
                        )

                        is PickerEntry.Item -> Box(
                            Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(entry.value) },
                        ) {
                            row(entry.value)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
