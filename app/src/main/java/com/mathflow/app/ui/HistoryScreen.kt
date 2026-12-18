package com.mathflow.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathflow.app.R
import com.mathflow.app.data.CalculationEntity
import com.mathflow.app.data.HistoryFilter
import com.mathflow.app.engine.MathDisplayFormatter
import com.mathflow.app.ui.components.LiquidPanelCard
import com.mathflow.app.ui.components.LiquidSegmentedSlider
import com.mathflow.app.ui.components.MathFlowChromeTokens
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextAlign
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    items: List<CalculationEntity>,
    onOpenCalculator: () -> Unit,
    onSelectEntry: (CalculationEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onClear: () -> Unit,
    onDelete: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    decimalSeparator: Char = ','
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var favoritesOnly by rememberSaveable { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.ROOT) }
    val filteredItems = remember(items, searchQuery, favoritesOnly) {
        HistoryFilter.filter(items, searchQuery, favoritesOnly)
    }
    val favoriteCount = remember(items) { items.count { it.isFavorite } }

    Column(modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.history_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSettings) { Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings_title)) }
            IconButton(onClick = { showClearDialog = true }, enabled = items.isNotEmpty()) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.history_clear_cd))
            }
        }
        if (items.isNotEmpty()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                placeholder = { Text(stringResource(R.string.history_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.history_clear_search_cd))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp)
            )
            val favLabel = stringResource(R.string.history_filter_favorites, favoriteCount)
            val allLabel = stringResource(R.string.history_filter_all, items.size)
            LiquidSegmentedSlider(
                options = listOf(false, true),
                selected = favoritesOnly,
                label = { fav -> if (fav) favLabel else allLabel },
                onSelect = { favoritesOnly = it },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                height = MathFlowChromeTokens.SegmentedHeight,
                cornerRadius = MathFlowChromeTokens.SegmentedCornerRadius,
                fontSize = 12.sp
            )
        }
        if (items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(bottom = 48.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.history_empty_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(R.string.history_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                TextButton(onClick = { keyboardController?.hide(); onOpenCalculator() }) { Text(stringResource(R.string.history_open_calc)) }
            }
        } else if (filteredItems.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(bottom = 48.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.history_not_found_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    if (favoritesOnly) stringResource(R.string.history_not_found_fav) else stringResource(R.string.history_not_found_query),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.padding(top = 10.dp)
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    LiquidPanelCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .clickable { keyboardController?.hide(); onSelectEntry(item) }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(MathDisplayFormatter.format(item.expression, decimalSeparator), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                IconButton(onClick = { onToggleFavorite(item.id, !item.isFavorite) }) {
                                    Icon(
                                        painterResource(if (item.isFavorite) R.drawable.ic_star else R.drawable.ic_star_border),
                                        contentDescription = stringResource(R.string.history_favorite_cd),
                                        tint = if (item.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onDelete(item.id) }) {
                                    Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.common_delete))
                                }
                            }
                            Text(MathDisplayFormatter.format(item.result, decimalSeparator), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            item.decimalResult?.let {
                                Text(MathDisplayFormatter.format(it, decimalSeparator), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                dateFormat.format(Date(item.createdAt)) + " · " + item.angleMode,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.history_clear_dialog_title)) },
            text = { Text(stringResource(R.string.history_clear_dialog_body)) },
            confirmButton = {
                TextButton(onClick = { onClear(); showClearDialog = false }) { Text(stringResource(R.string.common_clear)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}
