package com.expressive.keyboard

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun FloatingSelectionBar(
    state: KeyboardState,
    actions: KeyboardActions,
    palette: KeyPalette,
    font: FontFamily
) {
    if (!state.floatingSelectionVisible || state.selectionSensitive) return
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        shape = RoundedCornerShape(18.dp),
        color = palette.accentSoft,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionActionPill(Icons.Rounded.ContentCut, "Cut", palette, font) {
                actions.floatingSelectionAction("cut")
            }
            SelectionActionPill(Icons.Rounded.ContentCopy, "Copy", palette, font) {
                actions.floatingSelectionAction("copy")
            }
            SelectionActionPill(Icons.Rounded.ContentPaste, "Paste", palette, font) {
                actions.floatingSelectionAction("paste")
            }
            SelectionActionPill(Icons.Rounded.SelectAll, "All", palette, font) {
                actions.floatingSelectionAction("select_all")
            }
            SelectionActionPill(Icons.Rounded.DeleteOutline, "Del", palette, font) {
                actions.floatingSelectionAction("delete")
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable { actions.floatingSelectionAction("close") },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, "Close", tint = palette.onAccentSoft, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SelectionActionPill(
    icon: ImageVector,
    label: String,
    palette: KeyPalette,
    font: FontFamily,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.letter.copy(alpha = 0.85f))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = palette.onLetter, modifier = Modifier.size(14.dp))
        Text(label, color = palette.onLetter, fontFamily = font, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
internal fun CustomSymbolsPanel(
    actions: KeyboardActions,
    palette: KeyPalette,
    font: FontFamily
) {
    val context = LocalContext.current
    var tabs by remember { mutableStateOf(ZaswixExtrasStore.symbolTabs(context)) }
    var activeTabId by remember { mutableStateOf(ZaswixExtrasStore.activeSymbolTabId(context)) }
    var removeMode by remember { mutableStateOf(false) }

    val currentTab = remember(tabs, activeTabId) {
        tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()
    }

    fun persist(next: List<CustomSymbolTab>, selectedId: String? = null) {
        tabs = next
        ZaswixExtrasStore.saveSymbolTabs(context, next)
        if (selectedId != null) {
            activeTabId = selectedId
            ZaswixExtrasStore.setActiveSymbolTabId(context, selectedId)
        }
    }

    fun importFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val raw = runCatching {
            cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        }.getOrNull().orEmpty()
        if (raw.isBlank()) {
            Toast.makeText(context, "Copy symbols first, then tap + Import", Toast.LENGTH_SHORT).show()
            return
        }
        val target = currentTab ?: return
        val updated = CustomSymbolsHelper.addSymbolsFromBatch(tabs, target.id, raw)
        persist(updated, target.id)
        Toast.makeText(context, "Imported symbols into ${target.name}", Toast.LENGTH_SHORT).show()
    }

    fun addNewTabFromClipboardOrPreset() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = runCatching {
            cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        }.getOrNull().orEmpty()
        val presets = listOf("Custom ✦", "Arrows ➜", "Math ∑", "Boxes ❏", "Notes ♪", "Cute ✿")
        val title = clip.takeIf { it.isNotEmpty() && it.length <= 16 && !it.contains('\n') }
            ?: presets.firstOrNull { p -> tabs.none { it.name == p } }
            ?: "Tab ${tabs.size + 1}"
        val (updated, created) = CustomSymbolsHelper.createTab(tabs, title)
        val finalTabs = if (clip.isNotEmpty() && clip.length > 16) {
            CustomSymbolsHelper.addSymbolsFromBatch(updated, created.id, clip)
        } else updated
        persist(finalTabs, created.id)
    }

    Column(
        Modifier
            .fillMaxSize()
            .panelSurface(palette)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Top action bar
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Custom Symbols (${currentTab?.symbols?.size ?: 0})",
                color = palette.onLetter,
                fontFamily = font,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            PanelChipButton(
                label = if (removeMode) "Done" else "Remove",
                selected = removeMode,
                palette = palette,
                font = font
            ) { removeMode = !removeMode }
            PanelChipButton(
                label = "+ Import",
                selected = false,
                palette = palette,
                font = font
            ) { importFromClipboard() }
        }

        // Tabs row
        LazyRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(tabs, key = { it.id }) { tab ->
                val isSelected = tab.id == currentTab?.id
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) palette.accent else palette.letter)
                        .combinedClickable(
                            onClick = {
                                activeTabId = tab.id
                                ZaswixExtrasStore.setActiveSymbolTabId(context, tab.id)
                            },
                            onLongClick = {
                                if (tabs.size > 1) {
                                    val filtered = CustomSymbolsHelper.deleteTab(tabs, tab.id)
                                    persist(filtered, filtered.firstOrNull()?.id)
                                    Toast.makeText(context, "Removed tab ${tab.name}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        tab.name,
                        color = if (isSelected) palette.onAccent else palette.onLetter,
                        fontFamily = font,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
            item {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.accentSoft)
                        .clickable { addNewTabFromClipboardOrPreset() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Icon(Icons.Rounded.Add, "New Tab", tint = palette.onAccentSoft, modifier = Modifier.size(14.dp))
                        Text("Tab", color = palette.onAccentSoft, fontFamily = font, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Symbols grid
        val symbols = currentTab?.symbols.orEmpty()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (symbols.isEmpty()) {
                Text(
                    "Tab empty — copy symbols anywhere and tap '+ Import'",
                    color = palette.muted,
                    fontFamily = font,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(46.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    gridItems(symbols, key = { "${currentTab?.id}:$it" }) { sym ->
                        Box(
                            Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.letter)
                                .then(
                                    if (removeMode) Modifier.border(1.dp, Color(0xFFE53935), RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .clickable {
                                    if (removeMode && currentTab != null) {
                                        persist(CustomSymbolsHelper.removeSymbol(tabs, currentTab.id, sym))
                                    } else {
                                        actions.commitSymbol(sym)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(sym, color = palette.onLetter, fontSize = 18.sp, maxLines = 1)
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PillButton("ABC", palette.func, palette.onFunc, font) { actions.togglePanel(ActivePanel.KEYBOARD) }
            Text("Long-press tab to remove", color = palette.muted, fontFamily = font, fontSize = 11.sp)
            RepeatingBackspace(palette) { actions.deleteBackward() }
        }
    }
}

@Composable
internal fun TextStylesPanel(
    actions: KeyboardActions,
    palette: KeyPalette,
    font: FontFamily
) {
    val context = LocalContext.current
    var activeId by remember { mutableStateOf(ZaswixExtrasStore.activeStyleId(context)) }
    val customStyles = remember { ZaswixExtrasStore.customStyles(context) }

    Column(
        Modifier
            .fillMaxSize()
            .panelSurface(palette)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Live Text Styles (tap to apply while typing)",
                color = palette.onLetter,
                fontFamily = font,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            PanelChipButton("Builder", selected = false, palette = palette, font = font) {
                actions.openSettings()
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(148.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            gridItems(UnicodeTextStyle.entries, key = { it.id }) { style ->
                val selected = activeId == style.id
                val preview = remember(style.id) { TextStyleTransformer.transform("Zaswix Abc 123", style) }
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) palette.accent else palette.letter)
                        .clickable {
                            activeId = style.id
                            ZaswixExtrasStore.setActiveStyleId(context, style.id)
                            Toast.makeText(context, "Style: ${style.label}", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        style.label,
                        color = if (selected) palette.onAccent else palette.muted,
                        fontFamily = font,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                    Text(
                        preview,
                        color = if (selected) palette.onAccent else palette.onLetter,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            gridItems(customStyles, key = { "custom:${it.id}" }) { custom ->
                val selected = activeId == custom.id
                val preview = remember(custom) { custom.transform("Zaswix Abc") }
                Column(
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) palette.accent else palette.letter)
                        .clickable {
                            activeId = custom.id
                            ZaswixExtrasStore.setActiveStyleId(context, custom.id)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        custom.name,
                        color = if (selected) palette.onAccent else palette.accent,
                        fontFamily = font,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        preview,
                        color = if (selected) palette.onAccent else palette.onLetter,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PillButton("ABC", palette.func, palette.onFunc, font) { actions.togglePanel(ActivePanel.KEYBOARD) }
            PanelChipButton("Reset Normal", selected = false, palette = palette, font = font) {
                activeId = UnicodeTextStyle.NORMAL.id
                ZaswixExtrasStore.setActiveStyleId(context, UnicodeTextStyle.NORMAL.id)
            }
            RepeatingBackspace(palette) { actions.deleteBackward() }
        }
    }
}

@Composable
internal fun UsageStatsPanel(
    actions: KeyboardActions,
    settings: KeyboardSettings,
    palette: KeyPalette,
    font: FontFamily
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) } // 0 = words, 1 = emojis
    val rev = ZaswixUsageStats.revision
    val words = remember(rev) { ZaswixUsageStats.topWords(context, 40) }
    val emojis = remember(rev) { ZaswixUsageStats.topEmojis(context, 40) }

    Column(
        Modifier
            .fillMaxSize()
            .panelSurface(palette)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PanelChipButton("Words (${words.size})", tab == 0, palette, font) { tab = 0 }
            PanelChipButton("Emojis (${emojis.size})", tab == 1, palette, font) { tab = 1 }
            Spacer(Modifier.weight(1f))
            PanelChipButton("Clear", false, palette, font) {
                if (tab == 0) ZaswixUsageStats.clearWords(context) else ZaswixUsageStats.clearEmojis(context)
            }
        }

        if (settings.incognito) {
            Text(
                "Incognito ON: counts are paused",
                color = palette.accent,
                fontFamily = font,
                fontSize = 11.sp
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            val list = if (tab == 0) words else emojis
            if (list.isEmpty()) {
                Text(
                    if (tab == 0) "No recorded words yet" else "No recorded emojis yet",
                    color = palette.muted,
                    fontFamily = font,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (tab == 0) 118.dp else 72.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    gridItems(list, key = { "$tab:${it.value}" }) { item ->
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.letter)
                                .clickable {
                                    if (tab == 0) actions.commitText("${item.value} ")
                                    else actions.commitEmoji(item.value)
                                }
                                .padding(horizontal = 8.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                item.value,
                                color = palette.onLetter,
                                fontFamily = font,
                                fontSize = if (tab == 0) 13.sp else 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${item.count}×",
                                color = palette.accent,
                                fontFamily = font,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PillButton("ABC", palette.func, palette.onFunc, font) { actions.togglePanel(ActivePanel.KEYBOARD) }
            Text("Tap any item to insert", color = palette.muted, fontFamily = font, fontSize = 11.sp)
            RepeatingBackspace(palette) { actions.deleteBackward() }
        }
    }
}

@Composable
private fun PanelChipButton(
    label: String,
    selected: Boolean,
    palette: KeyPalette,
    font: FontFamily,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) palette.accent else palette.letter)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            label,
            color = if (selected) palette.onAccent else palette.onLetter,
            fontFamily = font,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1
        )
    }
}
