package com.kieling.groceries.presentation.grocery

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kieling.groceries.Logger
import com.kieling.groceries.presentation.auth.AuthViewModel
import com.kieling.groceries.presentation.auth.LoginScreen
import com.kieling.groceries.presentation.model.GroceryGroupUi
import com.kieling.groceries.presentation.model.GroceryItemUi
import grocerieslist.app.shared.generated.resources.Res
import grocerieslist.app.shared.generated.resources.add_group_placeholder
import grocerieslist.app.shared.generated.resources.add_item_placeholder
import grocerieslist.app.shared.generated.resources.cancel
import grocerieslist.app.shared.generated.resources.close
import grocerieslist.app.shared.generated.resources.drag_to_reorder
import grocerieslist.app.shared.generated.resources.empty_list_subtitle
import grocerieslist.app.shared.generated.resources.empty_list_title
import grocerieslist.app.shared.generated.resources.group_name_label
import grocerieslist.app.shared.generated.resources.item_name_label
import grocerieslist.app.shared.generated.resources.rename_group_title
import grocerieslist.app.shared.generated.resources.rename_item_title
import grocerieslist.app.shared.generated.resources.save
import grocerieslist.app.shared.generated.resources.sign_out
import grocerieslist.app.shared.generated.resources.undo
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun GroceryListScreen(
    groceryViewModel: GroceryListViewModel = koinViewModel(),
    authViewModel: AuthViewModel = koinViewModel(),
) {
    val uiState by groceryViewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var groupBeingRenamed by remember { mutableStateOf<String?>(null) }
    var itemBeingRenamed by remember { mutableStateOf<GroceryItemUi?>(null) }
    var renameText by remember { mutableStateOf("") }

    groupBeingRenamed?.let { targetGroup ->
        RenameGroupDialog(
            groupName = targetGroup,
            initialRenameText = renameText,
            onDismiss = { groupBeingRenamed = null },
            onSave = { newName ->
                groceryViewModel.renameGroup(targetGroup, newName)
                groupBeingRenamed = null
            },
        )
    }

    itemBeingRenamed?.let { targetItem ->
        RenameItemDialog(
            itemName = targetItem.name,
            initialRenameText = targetItem.name,
            onDismiss = { itemBeingRenamed = null },
            onSave = { newName ->
                groceryViewModel.renameItem(targetItem.id, newName)
                itemBeingRenamed = null
            },
        )
    }

    if (uiState.currentUser == null) {
        LoginScreen(
            authViewModel = authViewModel,
            onSignInClick = {
                Logger.i("GroceryListScreen", "Sign in with Google button clicked")
                scope.launch {
                    authViewModel.signInWithGoogle()
                }
            },
        )
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        val userName =
                            uiState.currentUser?.displayName?.substringBefore(" ")
                                ?: uiState.currentUser?.email?.substringBefore("@")
                        val titleText = if (!userName.isNullOrBlank()) "Olá, $userName!" else "Olá!"
                        Text(titleText)
                    },
                    actions = {
                        TextButton(
                            onClick = { authViewModel.signOut() },
                        ) {
                            Text(stringResource(Res.string.sign_out), color = MaterialTheme.colorScheme.error)
                        }
                    },
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                )
            },
        ) { paddingValues ->
            GroceryListContent(
                uiState = uiState,
                modifier = Modifier.padding(paddingValues),
                onUndoDelete = { groceryViewModel.undoDelete() },
                onToggleItem = { groceryViewModel.toggleItem(it) },
                onDeleteItem = { groceryViewModel.deleteItem(it) },
                onDeleteGroup = { groceryViewModel.deleteGroup(it) },
                onStartRenameGroup = { groupName ->
                    groupBeingRenamed = groupName
                    renameText = groupName
                },
                onStartRenameItem = { item ->
                    itemBeingRenamed = item
                },
                onAddItemToGroup = { groupName, itemName ->
                    groceryViewModel.addItemToGroup(groupName, itemName)
                },
                onAddGroup = { groupName ->
                    groceryViewModel.addCategory(groupName)
                },
                onSearchQueryChanged = { groceryViewModel.updateSearchQuery(it) },
                onReorderGroups = { newOrder -> groceryViewModel.reorderCategories(newOrder) },
                onMoveItem = { itemId, targetGroup, targetIndex ->
                    groceryViewModel.moveItem(itemId, targetGroup, targetIndex)
                },
            )
        }
    }
}

@Composable
fun CloseIcon(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.error,
) {
    Icon(
        imageVector = Icons.Filled.Close,
        contentDescription = stringResource(Res.string.close),
        tint = tint,
        modifier = modifier.size(18.dp),
    )
}

@Composable
fun DragHandleIcon(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
) {
    val description = stringResource(Res.string.drag_to_reorder)
    Canvas(
        modifier =
            modifier
                .size(28.dp)
                .semantics { contentDescription = description },
    ) {
        val dotRadius = 1.6.dp.toPx()
        val colOffset = 3.2.dp.toPx()
        val rowSpacing = 4.5.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        for (row in -1..1) {
            for (col in listOf(-1, 1)) {
                drawCircle(
                    color = tint,
                    radius = dotRadius,
                    center = Offset(cx + col * colOffset, cy + row * rowSpacing),
                )
            }
        }
    }
}

@Composable
fun GroceryListContent(
    uiState: GroceryListUiState,
    modifier: Modifier = Modifier,
    onUndoDelete: () -> Unit = {},
    onToggleItem: (Int) -> Unit = {},
    onDeleteItem: (Int) -> Unit = {},
    onDeleteGroup: (String) -> Unit = {},
    onStartRenameGroup: (String) -> Unit = {},
    onStartRenameItem: (GroceryItemUi) -> Unit = {},
    onAddItemToGroup: (String, String) -> Unit = { _, _ -> },
    onAddGroup: (String) -> Unit = {},
    onSearchQueryChanged: (String) -> Unit = {},
    onReorderGroups: (List<String>) -> Unit = {},
    onMoveItem: (Int, String, Int) -> Unit = { _, _, _ -> },
) {
    val lazyListState = rememberLazyListState()
    val dragDropState = rememberGroceryDragDropState(lazyListState)
    val latestGroups by rememberUpdatedState(uiState.groups)
    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current
    val autoScrollThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }

    val isSearching = uiState.searchQuery.isNotBlank()
    val canDragGroups = !isSearching && uiState.groups.size > 1
    val canDragItems = !isSearching && (uiState.groups.size > 1 || uiState.groups.any { it.items.size > 1 })

    LaunchedEffect(isSearching) {
        if (isSearching && dragDropState.isDragging) {
            dragDropState.cancelDrag()
        }
    }

    LaunchedEffect(dragDropState.draggingGroupName) {
        if (dragDropState.draggingGroupName != null &&
            (dragDropState.pendingGroupScrollIndex > 0 || dragDropState.pendingGroupScrollOffset > 0)
        ) {
            lazyListState.scrollToItem(
                dragDropState.pendingGroupScrollIndex,
                dragDropState.pendingGroupScrollOffset,
            )
            dragDropState.clearPendingGroupScroll()
        }
    }

    LaunchedEffect(dragDropState.isDragging) {
        if (!dragDropState.isDragging) return@LaunchedEffect
        snapshotFlow { lazyListState.layoutInfo }
            .collect {
                dragDropState.onLayoutUpdated()
            }
    }

    LaunchedEffect(dragDropState.isDragging) {
        if (!dragDropState.isDragging) return@LaunchedEffect
        while (isActive) {
            val delta = dragDropState.calculateAutoScrollDelta(autoScrollThresholdPx)
            if (delta != 0f) {
                lazyListState.scrollBy(delta)
                dragDropState.checkForSwaps()
            }
            withFrameNanos { }
        }
    }

    val commitDrag: () -> Unit = {
        when (val result = dragDropState.finishDrag()) {
            is DragResult.GroupReorder -> onReorderGroups(result.groupNames)
            is DragResult.ItemMove -> onMoveItem(result.itemId, result.targetGroup, result.targetIndexInGroup)
            null -> Unit
        }
    }

    val displayedGroups =
        if (dragDropState.isDragging) dragDropState.workingGroups else uiState.groups

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = onSearchQueryChanged,
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            placeholder = { Text("Pesquisar itens e grupos...") },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
        )

        if (uiState.lastDeletedName != null) {
            Spacer(modifier = Modifier.height(2.dp))
            UndoBanner(
                deletedName = uiState.lastDeletedName,
                onUndo = onUndoDelete,
            )
        }

        Spacer(modifier = Modifier.height(2.dp))

        LazyColumn(
            state = lazyListState,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (uiState.items.isEmpty() && displayedGroups.isEmpty()) {
                item(key = "empty_grocery_state") {
                    EmptyGroceryState(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                    )
                }
            }

            if (dragDropState.isDraggingGroup) {
                item(key = "group_drag_top_spacer") {
                    val spacerHeight = with(density) { dragDropState.groupDragTopSpacerPx.toDp() }
                    Spacer(modifier = Modifier.height(spacerHeight))
                }
            }

            displayedGroups.forEach { group ->
                val isGroupDragged = dragDropState.draggingGroupName == group.name
                item(key = groupHeaderKey(group.name)) {
                    val baseModifier =
                        if (isGroupDragged) {
                            Modifier
                                .zIndex(1f)
                                .graphicsLayer {
                                    translationY = dragDropState.translationYForGroup(group.name)
                                    scaleX = 1.02f
                                    scaleY = 1.02f
                                }
                        } else {
                            Modifier.animateItem()
                        }

                    val longPressDragModifier =
                        if (canDragGroups) {
                            Modifier.pointerInput(group.name, canDragGroups) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        if (dragDropState.startGroupDrag(group.name, latestGroups)) {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragDropState.onDrag(dragAmount.y)
                                    },
                                    onDragEnd = commitDrag,
                                    onDragCancel = { dragDropState.cancelDrag() },
                                )
                            }
                        } else {
                            Modifier
                        }

                    val handleDragModifier =
                        if (canDragGroups) {
                            Modifier.pointerInput(group.name, canDragGroups) {
                                detectDragGestures(
                                    onDragStart = {
                                        if (dragDropState.startGroupDrag(group.name, latestGroups)) {
                                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragDropState.onDrag(dragAmount.y)
                                    },
                                    onDragEnd = commitDrag,
                                    onDragCancel = { dragDropState.cancelDrag() },
                                )
                            }
                        } else {
                            Modifier
                        }

                    GroceryGroupHeader(
                        groupName = group.name,
                        itemCount = group.items.size,
                        isDragging = isGroupDragged,
                        showDragHandle = canDragGroups,
                        modifier = baseModifier.then(longPressDragModifier),
                        dragHandleModifier = handleDragModifier,
                        onHeaderClick = {
                            if (!dragDropState.isDragging) {
                                onStartRenameGroup(group.name)
                            }
                        },
                        onDeleteGroup = { onDeleteGroup(group.name) },
                    )
                }

                if (!dragDropState.isDraggingGroup) {
                    items(group.items, key = { it.id }) { item ->
                        val isItemDragged = dragDropState.draggingItemId == item.id
                        val baseModifier =
                            if (isItemDragged) {
                                Modifier
                                    .zIndex(1f)
                                    .graphicsLayer {
                                        translationY = dragDropState.translationYForItem(item.id)
                                        scaleX = 1.02f
                                        scaleY = 1.02f
                                    }
                            } else {
                                Modifier.animateItem()
                            }

                        val longPressDragModifier =
                            if (canDragItems) {
                                Modifier.pointerInput(item.id, canDragItems) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            if (dragDropState.startItemDrag(item.id, latestGroups)) {
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragDropState.onDrag(dragAmount.y)
                                        },
                                        onDragEnd = commitDrag,
                                        onDragCancel = { dragDropState.cancelDrag() },
                                    )
                                }
                            } else {
                                Modifier
                            }

                        val handleDragModifier =
                            if (canDragItems) {
                                Modifier.pointerInput(item.id, canDragItems) {
                                    detectDragGestures(
                                        onDragStart = {
                                            if (dragDropState.startItemDrag(item.id, latestGroups)) {
                                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragDropState.onDrag(dragAmount.y)
                                        },
                                        onDragEnd = commitDrag,
                                        onDragCancel = { dragDropState.cancelDrag() },
                                    )
                                }
                            } else {
                                Modifier
                            }

                        GroceryItemCard(
                            item = item,
                            isDragging = isItemDragged,
                            showDragHandle = canDragItems,
                            modifier = baseModifier.then(longPressDragModifier),
                            dragHandleModifier = handleDragModifier,
                            onToggle = { onToggleItem(item.id) },
                            onItemClick = {
                                if (!dragDropState.isDragging) {
                                    onStartRenameItem(item)
                                }
                            },
                            onDelete = { onDeleteItem(item.id) },
                        )
                    }

                    // Last item of each group: borderless placeholder to add an item
                    item(key = addItemKey(group.name)) {
                        var textValue by remember(group.name) { mutableStateOf("") }
                        TextField(
                            value = textValue,
                            onValueChange = { textValue = it },
                            modifier = Modifier.fillMaxWidth().animateItem(),
                            placeholder = {
                                Text(
                                    stringResource(Res.string.add_item_placeholder),
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                )
                            },
                            singleLine = true,
                            colors =
                                TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    disabledContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions =
                                KeyboardActions(
                                    onDone = {
                                        if (textValue.isNotBlank()) {
                                            onAddItemToGroup(group.name, textValue)
                                            textValue = ""
                                        }
                                    },
                                ),
                        )
                    }
                }
            }

            if (!dragDropState.isDraggingGroup) {
                // Last item in the list: borderless placeholder to add a group
                item(key = "add_group_placeholder") {
                    var groupText by remember { mutableStateOf("") }
                    TextField(
                        value = groupText,
                        onValueChange = { groupText = it },
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        placeholder = {
                            Text(
                                stringResource(Res.string.add_group_placeholder),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                            )
                        },
                        singleLine = true,
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions =
                            KeyboardActions(
                                onDone = {
                                    if (groupText.isNotBlank()) {
                                        onAddGroup(groupText)
                                        groupText = ""
                                    }
                                },
                            ),
                    )
                }
            }
        }
    }
}

@Composable
fun UndoBanner(
    deletedName: String,
    onUndo: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Excluído \"$deletedName\"",
                color = MaterialTheme.colorScheme.inverseOnSurface,
            )
            TextButton(onClick = onUndo) {
                Text(stringResource(Res.string.undo), color = MaterialTheme.colorScheme.inversePrimary)
            }
        }
    }
}

@Composable
fun EmptyGroceryState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "🛒",
            style = MaterialTheme.typography.displayMedium,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(Res.string.empty_list_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(Res.string.empty_list_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}

@Composable
fun GroceryGroupHeader(
    groupName: String,
    itemCount: Int,
    onHeaderClick: () -> Unit,
    onDeleteGroup: () -> Unit,
    modifier: Modifier = Modifier,
    isDragging: Boolean = false,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
) {
    val categoryColors =
        listOf(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.surfaceVariant,
        )
    val categoryContentColors =
        listOf(
            MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
    val colorIndex = kotlin.math.abs(groupName.hashCode()) % categoryColors.size

    Surface(
        color = categoryColors[colorIndex],
        shape = MaterialTheme.shapes.small,
        shadowElevation = if (isDragging) 8.dp else 0.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = 1.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (showDragHandle) {
                    DragHandleIcon(
                        modifier = dragHandleModifier,
                        tint = categoryContentColors[colorIndex].copy(alpha = 0.6f),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable(onClick = onHeaderClick),
                ) {
                    Text(
                        text = groupName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = categoryContentColors[colorIndex],
                    )
                    Text(
                        text = "($itemCount)",
                        style = MaterialTheme.typography.bodySmall,
                        color = categoryContentColors[colorIndex].copy(alpha = 0.7f),
                    )
                }
            }

            IconButton(
                onClick = onDeleteGroup,
                modifier = Modifier.size(28.dp),
            ) {
                CloseIcon(tint = categoryContentColors[colorIndex])
            }
        }
    }
}

@Composable
fun GroceryItemCard(
    item: GroceryItemUi,
    onToggle: () -> Unit,
    onItemClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    isDragging: Boolean = false,
    showDragHandle: Boolean = false,
    dragHandleModifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation =
            CardDefaults.cardElevation(
                defaultElevation = if (isDragging) 8.dp else 0.dp,
            ),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    when {
                        isDragging -> MaterialTheme.colorScheme.surfaceVariant
                        item.isChecked -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        else -> MaterialTheme.colorScheme.surface
                    },
            ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                if (showDragHandle) {
                    DragHandleIcon(
                        modifier = dragHandleModifier,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    )
                }
                Checkbox(
                    checked = item.isChecked,
                    onCheckedChange = { _ -> onToggle() },
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable(onClick = onItemClick),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                        color =
                            if (item.isChecked) {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                    )
                    if (item.authorDisplay.isNotBlank()) {
                        Text(
                            text = item.authorDisplay,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        )
                    }
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(28.dp),
            ) {
                CloseIcon(tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f))
            }
        }
    }
}

@Composable
fun RenameGroupDialog(
    groupName: String,
    initialRenameText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var renameText by remember { mutableStateOf(initialRenameText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${stringResource(Res.string.rename_group_title)}: $groupName") },
        text = {
            OutlinedTextField(
                value = renameText,
                onValueChange = { renameText = it },
                label = { Text(stringResource(Res.string.group_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(renameText) },
                enabled = renameText.isNotBlank(),
            ) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Composable
fun RenameItemDialog(
    itemName: String,
    initialRenameText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var renameText by remember { mutableStateOf(initialRenameText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${stringResource(Res.string.rename_item_title)}: $itemName") },
        text = {
            OutlinedTextField(
                value = renameText,
                onValueChange = { renameText = it },
                label = { Text(stringResource(Res.string.item_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(renameText) },
                enabled = renameText.isNotBlank(),
            ) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

@Preview
@Composable
fun ItemsContentPreview() {
    MaterialTheme {
        GroceryListContent(
            uiState =
                GroceryListUiState(
                    groups =
                        persistentListOf(
                            GroceryGroupUi(
                                name = "Produce",
                                items =
                                    persistentListOf(
                                        GroceryItemUi(1, "Apples", false, "Produce", "Partner"),
                                        GroceryItemUi(2, "Bananas", true, "Produce", ""),
                                    ),
                            ),
                            GroceryGroupUi(
                                name = "Dairy",
                                items =
                                    persistentListOf(
                                        GroceryItemUi(3, "Milk", false, "Dairy", "Partner"),
                                    ),
                            ),
                        ),
                ),
        )
    }
}

@Preview
@Composable
fun EmptyContentPreview() {
    MaterialTheme {
        GroceryListContent(
            uiState =
                GroceryListUiState(groups = persistentListOf()),
        )
    }
}
