package ui.components.secvault

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import core.models.UiState
import core.models.view.VaultListEntry
import ui.components.design.*
import ui.theme.*
import viewmodel.SecVaultScreenModel

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VaultList(
    screenModel: SecVaultScreenModel,
    searchFocus: FocusRequester,
    onNew: () -> Unit,
) {
    val menu by screenModel.selectedMenuItem.collectAsState()
    val entries by screenModel.entries.collectAsState()
    val query by screenModel.searchQuery.collectAsState()
    val state by screenModel.secVaultState.collectAsState()
    val selected by screenModel.selectedCredential.collectAsState()
    val showDeleted by screenModel.showDeleted.collectAsState()
    val favoritesOnly by screenModel.favoritesOnly.collectAsState()
    val sort by screenModel.selectedSortItem.collectAsState()
    val sortItems by screenModel.sortItems.collectAsState()
    val checked by screenModel.checked.collectAsState()
    val listState = rememberLazyListState()
    val tags by screenModel.tags.collectAsState()
    val selectedTag by screenModel.selectedTag.collectAsState()
    val selectedGroup by screenModel.selectedGroup.collectAsState()
    // Rows cascade in when a list is opened (section, trash, group or tag); rows scrolled into view later don't.
    val listOpenedAt = remember(menu, showDeleted, selectedGroup, selectedTag, favoritesOnly) { System.currentTimeMillis() }

    // Keep the selected row visible when moving with the keyboard.
    LaunchedEffect(selected.getId(), entries) {
        val index = entries.indexOfFirst { it.id == selected.getId() }
        val visible = listState.layoutInfo.visibleItemsInfo.map { it.index }
        // Only scroll once the list has laid out, and only if the row is off screen.
        if (index >= 0 && visible.isNotEmpty() && index !in visible) {
            listState.animateScrollToItem(index)
        }
    }

    Box(Modifier.width(380.dp).fillMaxHeight().background(SvColors.panel)) {
        Column(Modifier.fillMaxSize()) {
            // Search: Up/Down move through the list without leaving the box.
            SvSearchField(
                value = query,
                onValueChange = screenModel::search,
                placeholder = if (showDeleted) "Search trash" else "Search ${menu.navLabel().lowercase()}",
                focusRequester = searchFocus,
                modifier = Modifier.fillMaxWidth().padding(SvSpace.lg).onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> { screenModel.moveSelection(1); true }
                        Key.DirectionUp -> { screenModel.moveSelection(-1); true }
                        else -> false
                    }
                }
            )

            // Filter row, or the selection bar while several entries are selected.
            if (checked.isNotEmpty()) Row(
                modifier = Modifier.fillMaxWidth().padding(start = SvSpace.xl, end = SvSpace.md, bottom = SvSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
            ) {
                Text("${checked.size} selected", style = SvType.caption.copy(color = SvColors.highlight), modifier = Modifier.weight(1f))
                if (checked.size < entries.size) TextToggle("Select all", false, Icons.Default.DoneAll) { screenModel.checkAllVisible() }
                TextToggle("Clear", false, Icons.Default.Close) { screenModel.clearChecked() }
            } else Row(
                modifier = Modifier.fillMaxWidth().padding(start = SvSpace.xl, end = SvSpace.md, bottom = SvSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SvSpace.md)
            ) {
                Text(
                    if (showDeleted) "Trash · ${menu.navLabel()}" else "${entries.size} ${if (entries.size == 1) menu.noun() else menu.noun() + "s"}",
                    style = SvType.caption.copy(color = SvColors.textMuted),
                    modifier = Modifier.weight(1f)
                )
                if (!showDeleted) {
                    TextToggle("Favorites", favoritesOnly, Icons.Default.Star) { screenModel.setFavoritesOnly(!favoritesOnly) }
                }
                SortMenu(sort.value, sortItems.map { it to it.value }) { screenModel.selectSortItem(it) }
            }
            if (menu == core.models.DefaultMenuItem.PASSWORDS && !showDeleted && (tags.isNotEmpty() || selectedGroup != null)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(start = SvSpace.lg, end = SvSpace.lg, bottom = SvSpace.sm),
                    horizontalArrangement = Arrangement.spacedBy(SvSpace.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    selectedGroup?.let { group ->
                        SvChip("In $group  ✕", selected = true, onClick = { screenModel.selectGroup(null) })
                    }
                    tags.forEach { tag ->
                        SvChip("#$tag", selected = tag.equals(selectedTag, ignoreCase = true), onClick = { screenModel.selectTag(tag) })
                    }
                }
            }
            SvDivider()

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state is UiState.Loading && entries.isEmpty() -> Column { repeat(8) { SvSkeletonRow() } }

                    entries.isEmpty() && query.isNotBlank() -> SvEmptyState(
                        Icons.Default.SearchOff, "No matches", "Nothing matches \"$query\"."
                    ) { SvButton("Clear search", onClick = { screenModel.search("") }, style = SvButtonStyle.Secondary) }

                    entries.isEmpty() && showDeleted -> SvEmptyState(
                        Icons.Default.Delete, "Trash is empty", "Deleted ${menu.navLabel().lowercase()} stay here until you restore or remove them."
                    )

                    entries.isEmpty() && favoritesOnly -> SvEmptyState(
                        Icons.Default.StarOutline, "No favorites yet", "Star a ${menu.noun()} to pin it here."
                    )

                    entries.isEmpty() -> SvEmptyState(
                        menu.icon(), "No ${menu.navLabel().lowercase()} yet", "Add your first ${menu.noun()}. It's encrypted before it's saved."
                    ) { SvButton("Add ${menu.noun()}", onClick = onNew, icon = Icons.Default.Add) }

                    else -> LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                        itemsIndexed(entries, key = { _, it -> it.id }) { index, entry ->
                            val isChecked = entry.id in checked
                            val cascade = remember { index < 14 && System.currentTimeMillis() - listOpenedAt < 600 }
                            VaultRow(
                                modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = tween(svDuration(260), easing = SvEasing.Emphasized), fadeOutSpec = null)
                                    .svEnter(index, play = cascade, stepMs = 28),
                                entry = entry,
                                selected = if (checked.isEmpty()) entry.id == selected.getId() else isChecked,
                                selectionMode = checked.isNotEmpty(),
                                onClick = { toggle, range -> screenModel.clickEntry(entry.id, toggle, range) },
                            )
                        }
                    }
                }
            }
        }

        if (!showDeleted) {
            Box(Modifier.align(Alignment.BottomEnd).padding(SvSpace.xl)) {
                NewButton(menu.noun(), onNew, Modifier)
            }
        }
    }
}

/**
 * One list row. [onClick] gets (toggle, range): Ctrl or Cmd-click toggles the row in the multi-selection,
 * Shift-click selects a range. The round check box (shown on hover and while selecting) toggles too.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun VaultRow(
    entry: VaultListEntry,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: (toggle: Boolean, range: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background by animateColorAsState(
        when {
            selected -> SvColors.selected
            hovered -> SvColors.hover
            else -> Color.Transparent
        },
        tween(SvMotion.fast)
    )

    // Accent bar on the selected row grows in from the middle.
    val bar by animateFloatAsState(if (selected) 1f else 0f, svSpring())
    val avatarScale by animateFloatAsState(if (hovered || selected) 1.06f else 1f, svSpring())

    Column(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .background(background)
                .drawBehind {
                    if (bar > 0.01f) {
                        val h = size.height * 0.56f * bar
                        drawRoundRect(
                            SvColors.accent,
                            topLeft = androidx.compose.ui.geometry.Offset(0f, (size.height - h) / 2),
                            size = androidx.compose.ui.geometry.Size(3.dp.toPx(), h),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
                        )
                    }
                }
                .hoverable(interaction)
                .onClick(interactionSource = interaction, keyboardModifiers = { !isShiftPressed && !isCtrlPressed && !isMetaPressed }) { onClick(false, false) }
                .onClick(interactionSource = interaction, keyboardModifiers = { !isShiftPressed && (isCtrlPressed || isMetaPressed) }) { onClick(true, false) }
                .onClick(interactionSource = interaction, keyboardModifiers = { isShiftPressed && !isCtrlPressed && !isMetaPressed }) { onClick(false, true) }
                .onClick(interactionSource = interaction, keyboardModifiers = { isShiftPressed && (isCtrlPressed || isMetaPressed) }) { onClick(true, true) }
                .pointerHoverIcon(PointerIcon.Hand)
                .padding(start = SvSpace.sm, end = SvSpace.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.lg)
        ) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).clickable { onClick(true, false) },
                contentAlignment = Alignment.Center
            ) {
                // The check circle pops in on hover and while selecting.
                val shown by animateFloatAsState(if (selectionMode || hovered) 1f else 0f, svSpring())
                if (shown > 0.01f) {
                    Icon(
                        if (selectionMode && selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        if (selected) "Deselect" else "Select",
                        tint = if (selectionMode && selected) SvColors.highlight else SvColors.textMuted,
                        modifier = Modifier.size(18.dp).graphicsLayer {
                            alpha = shown.coerceIn(0f, 1f)
                            scaleX = shown
                            scaleY = shown
                        }
                    )
                }
            }
            SvAvatar(
                entry.title, size = 44.dp,
                modifier = Modifier.graphicsLayer { scaleX = avatarScale; scaleY = avatarScale },
                icon = if (!entry.readable) Icons.Default.Warning else EntryIcons.forKey(entry.icon),
                iconTint = if (!entry.readable) SvColors.warning else SvColors.highlight
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SvSpace.xxs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SvSpace.xs + 2.dp)) {
                    Text(
                        entry.title,
                        style = SvType.title.copy(color = SvColors.textPrimary, fontSize = 16.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                    )
                    AnimatedVisibility(
                        entry.favorite,
                        enter = scaleIn(svSpring()) + fadeIn(),
                        exit = scaleOut(tween(svDuration(120))) + fadeOut(tween(svDuration(120)))
                    ) {
                        Icon(Icons.Default.Star, "Favorite", tint = SvColors.highlight, modifier = Modifier.size(14.dp))
                    }
                }
                Text(
                    if (!entry.readable) "Can't be decrypted with this master password"
                    else listOfNotNull(entry.description.ifBlank { null }, entry.group.ifBlank { null }).joinToString("  ·  ").ifBlank { " " },
                    style = SvType.body.copy(color = if (entry.readable) SvColors.textSecondary else SvColors.warning),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            // The chevron nudges right on hover.
            val nudge by animateFloatAsState(if (hovered) 4f else 0f, svSpring())
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = if (hovered) SvColors.textSecondary else SvColors.textMuted,
                modifier = Modifier.size(22.dp).graphicsLayer { translationX = nudge * density }
            )
        }
        SvDivider()
    }
}

/** Floating round "+" for adding an entry. */
@Composable
private fun NewButton(noun: String, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val color by animateColorAsState(if (hovered) SvColors.accentHover else SvColors.accent, tween(SvMotion.fast))
    val turn by animateFloatAsState(if (hovered) 90f else 0f, svSpring())
    SvTooltip("New $noun (Ctrl+N)") {
        Box(
            modifier = modifier
                .svEnter(index = 4, offset = 24.dp)
                .svPress(interaction, pressed = 0.9f, hovered = 1.08f)
                .size(56.dp)
                .shadow(16.dp, CircleShape, ambientColor = SvColors.accent, spotColor = SvColors.accent)
                .clip(CircleShape)
                .background(color)
                .hoverable(interaction)
                .clickable(interaction, indication = null, onClick = onClick)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Add, "New $noun", tint = Color.White, modifier = Modifier.size(28.dp).rotate(turn))
        }
    }
}

@Composable
private fun TextToggle(label: String, active: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier.clip(SvShapes.sm).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = SvSpace.sm, vertical = SvSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)
    ) {
        Icon(icon, null, tint = if (active) SvColors.highlight else SvColors.textMuted, modifier = Modifier.size(15.dp))
        Text(label, style = SvType.caption.copy(color = if (active) SvColors.textPrimary else SvColors.textSecondary))
    }
}

@Composable
private fun <T> SortMenu(current: String, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier.clip(SvShapes.sm).clickable { open = true }.pointerHoverIcon(PointerIcon.Hand)
                .padding(horizontal = SvSpace.sm, vertical = SvSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SvSpace.xs)
        ) {
            Icon(Icons.AutoMirrored.Filled.Sort, "Sort", tint = SvColors.textMuted, modifier = Modifier.size(15.dp))
            Text(current, style = SvType.caption.copy(color = SvColors.textSecondary))
        }
        DropdownMenu(open, onDismissRequest = { open = false }, modifier = Modifier.background(SvColors.surfaceSolid)) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label, style = SvType.bodySmall.copy(color = SvColors.textPrimary)) },
                    trailingIcon = if (label == current) {
                        { Icon(Icons.Default.Check, null, tint = SvColors.highlight, modifier = Modifier.size(16.dp)) }
                    } else null,
                    onClick = { onSelect(value); open = false }
                )
            }
        }
    }
}
