package com.openring.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.openring.ui.theme.Spacing
import com.openring.R
import com.openring.data.ChatRepository
import com.openring.security.ApiKeyStore
import com.openring.localmodel.LocalLlmEngine
import com.openring.localmodel.LocalModelCatalog
import com.openring.localmodel.LocalModelDownloader
import com.openring.localmodel.LocalModelSupport
import com.openring.settings.ModelOption
import com.openring.settings.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToLanguageSettings: () -> Unit = {},
    onNavigateToPermissionSettings: () -> Unit = {},
    onNavigateToCloudRelay: () -> Unit = {},
    screenMode: SettingsScreenMode = SettingsScreenMode.GENERAL,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val chatRepository = remember { ChatRepository(context) }
    val keyStore = remember { ApiKeyStore(context) }
    val modelStore = remember { ModelStore(context) }
    val localModelSupported = remember { LocalModelSupport.isSupportedDevice() }
    val localModelUnsupportedReason = remember { LocalModelSupport.unsupportedReason() }

    val models = remember { mutableStateListOf<ModelOption>() }
    val scope = rememberCoroutineScope()
    var downloadingOptionId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(Unit) {
        models.clear()
        models.addAll(modelStore.getModels())
    }

    fun startLocalDownload(item: ModelOption) {
        if (!localModelSupported) {
            Toast.makeText(context, localModelUnsupportedReason, Toast.LENGTH_LONG).show()
            return
        }
        val entry = LocalModelCatalog.byId(item.model) ?: return
        if (downloadingOptionId != null) return
        scope.launch {
            downloadingOptionId = item.id
            downloadProgress = 0f
            val result = withContext(Dispatchers.IO) {
                LocalModelDownloader.download(context, entry) { p ->
                    scope.launch(Dispatchers.Main) { downloadProgress = p }
                }
            }
            downloadingOptionId = null
            downloadProgress = null
            result.onSuccess {
                Toast.makeText(context, "\"${item.label}\" downloaded", Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Dialog states
    var addDialogOpen by remember { mutableStateOf(false) }
    var editDialogModelId by remember { mutableStateOf<String?>(null) }
    var deleteDialogModelId by remember { mutableStateOf<String?>(null) }
    var clearAllChatsDialogOpen by remember { mutableStateOf(false) }

    val isModelMode = screenMode == SettingsScreenMode.AI_MODEL

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isModelMode) context.getString(R.string.ai_model_settings_title)
                        else context.getString(R.string.menu_settings)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = if (isModelMode) {
                    {
                        IconButton(onClick = { addDialogOpen = true }) {
                            Icon(Icons.Default.Add, contentDescription = "Add model")
                        }
                    }
                } else {
                    {}
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            if (!isModelMode) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = context.getString(R.string.settings_section_general),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateToLanguageSettings),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Icon(Icons.Default.Language, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = context.getString(R.string.settings_language_title),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(Spacing.xs))
                            Text(
                                text = context.getString(R.string.settings_language_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateToPermissionSettings),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = context.getString(R.string.settings_permissions_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(modifier = Modifier.height(Spacing.xs))
                            Text(
                                text = context.getString(R.string.settings_permissions_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateToCloudRelay),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Icon(Icons.Default.Cloud, contentDescription = null)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = context.getString(R.string.settings_cloud_relay_title),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(modifier = Modifier.height(Spacing.xs))
                            Text(
                                text = context.getString(R.string.settings_cloud_relay_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = context.getString(R.string.settings_section_chat_data),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = { clearAllChatsDialogOpen = true }),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = context.getString(R.string.settings_clear_all_chats_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(modifier = Modifier.height(Spacing.xs))
                            Text(
                                text = context.getString(R.string.settings_clear_all_chats_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = context.getString(R.string.settings_section_models),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    context.getString(R.string.settings_models_reorder_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                ModelReorderList(
                    models = models,
                    isModelReady = { item ->
                        when (item.provider.lowercase()) {
                            "local" -> localModelSupported && LocalModelCatalog.isDownloaded(context, item.model)
                            else -> keyStore.getGeminiApiKeyForModel(item.id).isNullOrBlank().not()
                        }
                    },
                    localModelSupported = localModelSupported,
                    localModelUnsupportedReason = localModelUnsupportedReason,
                    downloadingOptionId = downloadingOptionId,
                    downloadProgress = downloadProgress,
                    onRequestDownload = { id ->
                        models.firstOrNull { it.id == id }?.let { startLocalDownload(it) }
                    },
                    onReorderCommitted = { modelStore.saveModels(models.toList()) },
                    onRequestEdit = { id -> editDialogModelId = id },
                    onRequestDelete = { id -> deleteDialogModelId = id }
                )
            }
        }
    }

    if (isModelMode && addDialogOpen) {
        ModelUpsertDialog(
            title = "Add model",
            initial = null,
            allowLocalModel = localModelSupported,
            localModelUnsupportedReason = localModelUnsupportedReason,
            onDismiss = { addDialogOpen = false },
            onConfirm = { chosen, key ->
                if (chosen.provider == ModelProvider.LOCAL) {
                    if (!localModelSupported) {
                        Toast.makeText(context, localModelUnsupportedReason, Toast.LENGTH_LONG).show()
                        return@ModelUpsertDialog
                    }
                    if (models.any { it.provider == "local" && it.model == chosen.model }) {
                        Toast.makeText(context, "This local model is already in the list", Toast.LENGTH_SHORT).show()
                        return@ModelUpsertDialog
                    }
                }
                val option = ModelOption(
                    id = UUID.randomUUID().toString(),
                    provider = chosen.provider.name.lowercase(),
                    label = chosen.label,
                    model = chosen.model
                )
                models.add(option)
                modelStore.saveModels(models.toList())
                if (chosen.provider != ModelProvider.LOCAL && key.isNotBlank()) {
                    keyStore.setGeminiApiKeyForModel(option.id, key)
                }
                addDialogOpen = false
            }
        )
    }

    val editTarget = if (isModelMode) editDialogModelId?.let { id -> models.firstOrNull { it.id == id } } else null
    if (editTarget != null) {
        val currentKey = keyStore.getGeminiApiKeyForModel(editTarget.id).orEmpty()
        val editInitial =
            if (editTarget.provider == "local") {
                KNOWN_LOCAL_MODELS.firstOrNull { editTarget.model == it.model }
                    ?: KNOWN_LOCAL_MODELS.first()
            } else {
                KNOWN_MODELS.firstOrNull { editTarget.model == it.model } ?: KNOWN_MODELS.first()
            }
        ModelUpsertDialog(
            title = "Edit model",
            initial = editInitial,
            initialKey = currentKey,
            allowLocalModel = localModelSupported,
            localModelUnsupportedReason = localModelUnsupportedReason,
            onDismiss = { editDialogModelId = null },
            onRequestDelete = {
                val id = editTarget.id
                editDialogModelId = null
                deleteDialogModelId = id
            },
            onConfirm = { chosen, key ->
                if (chosen.provider == ModelProvider.LOCAL) {
                    if (!localModelSupported) {
                        Toast.makeText(context, localModelUnsupportedReason, Toast.LENGTH_LONG).show()
                        return@ModelUpsertDialog
                    }
                    val dup = models.any {
                        it.id != editTarget.id && it.provider == "local" && it.model == chosen.model
                    }
                    if (dup) {
                        Toast.makeText(context, "This local model is already in the list", Toast.LENGTH_SHORT).show()
                        return@ModelUpsertDialog
                    }
                }
                val idx = models.indexOfFirst { it.id == editTarget.id }
                if (idx >= 0) {
                    models[idx] = models[idx].copy(
                        provider = chosen.provider.name.lowercase(),
                        label = chosen.label,
                        model = chosen.model
                    )
                    modelStore.saveModels(models.toList())
                }
                if (chosen.provider == ModelProvider.LOCAL) {
                    keyStore.clearGeminiApiKeyForModel(editTarget.id)
                } else {
                    if (key.isBlank()) keyStore.clearGeminiApiKeyForModel(editTarget.id)
                    else keyStore.setGeminiApiKeyForModel(editTarget.id, key)
                }
                editDialogModelId = null
            }
        )
    }

    val deleteTarget = if (isModelMode) deleteDialogModelId?.let { id -> models.firstOrNull { it.id == id } } else null
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { deleteDialogModelId = null },
            title = { Text("Delete model") },
            text = {
                val extra =
                    if (deleteTarget.provider == "local") "Downloaded local model files will also be deleted from this device."
                    else "The API key for this model will also be removed."
                Text("Delete \"${deleteTarget.label}\"? $extra")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = deleteTarget
                        deleteDialogModelId = null
                        scope.launch {
                            if (target.provider.equals("local", ignoreCase = true)) {
                                LocalLlmEngine.unload()
                                withContext(Dispatchers.IO) {
                                    LocalModelCatalog.deleteDownloaded(context, target.model)
                                }
                            }
                            val idx = models.indexOfFirst { it.id == target.id }
                            if (idx >= 0) {
                                models.removeAt(idx)
                                modelStore.saveModels(models.toList())
                            }
                            keyStore.clearGeminiApiKeyForModel(target.id)
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteDialogModelId = null }) { Text("Cancel") } }
        )
    }

    if (clearAllChatsDialogOpen) {
        AlertDialog(
            onDismissRequest = { clearAllChatsDialogOpen = false },
            title = { Text(context.getString(R.string.settings_clear_all_chats_confirm_title)) },
            text = { Text(context.getString(R.string.settings_clear_all_chats_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearAllChatsDialogOpen = false
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                chatRepository.clearAllChats()
                            }
                            Toast.makeText(
                                context,
                                context.getString(R.string.settings_clear_all_chats_done),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(context.getString(R.string.settings_clear_all_chats_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { clearAllChatsDialogOpen = false }) {
                    Text(context.getString(R.string.cancel))
                }
            }
        )
    }
}

enum class SettingsScreenMode {
    GENERAL,
    AI_MODEL
}

@Composable
private fun ModelReorderList(
    models: androidx.compose.runtime.snapshots.SnapshotStateList<ModelOption>,
    isModelReady: (ModelOption) -> Boolean,
    localModelSupported: Boolean,
    localModelUnsupportedReason: String,
    downloadingOptionId: String?,
    downloadProgress: Float?,
    onRequestDownload: (String) -> Unit,
    onReorderCommitted: () -> Unit,
    onRequestEdit: (String) -> Unit,
    onRequestDelete: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val cardRootTopById = remember { mutableStateMapOf<String, Float>() }
    var draggingItemId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var frozenDragCardRootTop by remember { mutableFloatStateOf(0f) }
    /** 長按當下列高度（px），拖曳期間固定用於座標換算，避免 overlay 與列表行高不一致時跳動 */
    var draggingItemHeightPx by remember { mutableFloatStateOf(0f) }
    var lastMenuFor by remember { mutableStateOf<String?>(null) }
    var boxTopY by remember { mutableStateOf(0f) }
    val cardShape = MaterialTheme.shapes.medium
    val shadowSpotColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val draggingIndex = draggingItemId?.let { id -> models.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }

    fun reorderToTarget(current: Int, targetIndex: Int, persist: Boolean = true) {
        if (targetIndex == current || targetIndex !in models.indices) return
        val moved = models.removeAt(current)
        models.add(targetIndex, moved)
        if (persist) onReorderCommitted()
    }

    /**
     * Maps finger Y (lazy list viewport coords, same as [LazyListItemInfo.offset]) to drop index.
     * Only used on drag end — no reorder during drag, so row heights stay stable while moving.
     */
    fun computeFinalDropIndex(fingerCenterViewportY: Float): Int {
        val infos = listState.layoutInfo.visibleItemsInfo
            .filter { it.index in models.indices }
            .sortedBy { it.index }
        if (infos.isEmpty()) return models.indexOfFirst { it.id == draggingItemId }.coerceAtLeast(0)
        for (info in infos) {
            val top = info.offset.toFloat()
            val mid = top + info.size / 2f
            if (fingerCenterViewportY < mid) return info.index
        }
        return models.lastIndex
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { boxTopY = it.boundsInRoot().top }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                userScrollEnabled = draggingIndex == null,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(models, key = { _, it -> it.id }) { index, item ->
                val isDragging = draggingIndex == index
                val ready = isModelReady(item)
                val menuExpanded = lastMenuFor == item.id

                val dragHandleModifier = Modifier.pointerInput(item.id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            frozenDragCardRootTop = cardRootTopById[item.id] ?: 0f
                            draggingItemId = item.id
                            dragOffsetY = 0f
                            val idx = models.indexOfFirst { it.id == item.id }
                            draggingItemHeightPx = listState.layoutInfo.visibleItemsInfo
                                .find { it.index == idx }
                                ?.size
                                ?.toFloat()
                                ?: 80f
                        },
                        onDragEnd = {
                            val current = models.indexOfFirst { it.id == draggingItemId }.takeIf { it >= 0 } ?: run {
                                draggingItemId = null
                                dragOffsetY = 0f
                                draggingItemHeightPx = 0f
                                return@detectDragGesturesAfterLongPress
                            }
                            val fingerY =
                                frozenDragCardRootTop - boxTopY + dragOffsetY + draggingItemHeightPx / 2f
                            val targetIndex = computeFinalDropIndex(fingerY)
                            if (targetIndex != current) {
                                reorderToTarget(current, targetIndex, persist = false)
                            }
                            onReorderCommitted()
                            draggingItemId = null
                            dragOffsetY = 0f
                            draggingItemHeightPx = 0f
                        },
                        onDragCancel = {
                            onReorderCommitted()
                            draggingItemId = null
                            dragOffsetY = 0f
                            draggingItemHeightPx = 0f
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetY += dragAmount.y
                        }
                    )
                }
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(dragHandleModifier)
                        .onGloballyPositioned { cardRootTopById[item.id] = it.boundsInRoot().top }
                        .graphicsLayer { alpha = if (isDragging) 0f else 1f },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                ) {
                    ModelListCardContent(
                        item = item,
                        readyForUse = ready,
                        localModelSupported = localModelSupported,
                        localModelUnsupportedReason = localModelUnsupportedReason,
                        downloading = downloadingOptionId == item.id,
                        downloadProgress = if (downloadingOptionId == item.id) downloadProgress else null,
                        onRequestDownload = { onRequestDownload(item.id) },
                        menuExpanded = menuExpanded,
                        onMenuClick = { lastMenuFor = if (menuExpanded) null else item.id },
                        onRequestEdit = { onRequestEdit(item.id) },
                        onRequestDelete = { onRequestDelete(item.id) },
                        onDismissMenu = { lastMenuFor = null }
                    )
                }
        }
        }

        DraggingOverlayIfNeeded(
            draggingItemId = draggingItemId,
            models = models,
            isModelReady = isModelReady,
            localModelSupported = localModelSupported,
            localModelUnsupportedReason = localModelUnsupportedReason,
            downloadingOptionId = downloadingOptionId,
            downloadProgress = downloadProgress,
            onRequestDownload = onRequestDownload,
            dragAnchorRootY = frozenDragCardRootTop,
            boxTopY = boxTopY,
            dragOffsetY = dragOffsetY,
            cardShape = cardShape,
            shadowSpotColor = shadowSpotColor,
            overlayMenuVisible = true
        )
    }
}
}

@Composable
private fun DraggingOverlayIfNeeded(
    draggingItemId: String?,
    models: List<ModelOption>,
    isModelReady: (ModelOption) -> Boolean,
    localModelSupported: Boolean,
    localModelUnsupportedReason: String,
    downloadingOptionId: String?,
    downloadProgress: Float?,
    onRequestDownload: (String) -> Unit,
    dragAnchorRootY: Float,
    boxTopY: Float,
    dragOffsetY: Float,
    cardShape: androidx.compose.ui.graphics.Shape,
    shadowSpotColor: androidx.compose.ui.graphics.Color,
    /** Match list row: keep 更多／下載按鈕占位，避免 overlay 文字換行與列表高度不一致 */
    overlayMenuVisible: Boolean = true,
) {
    val item = draggingItemId?.let { id -> models.find { it.id == id } }
    if (item != null) {
        val ready = isModelReady(item)
        DraggingOverlay(
            item = item,
            readyForUse = ready,
            localModelSupported = localModelSupported,
            localModelUnsupportedReason = localModelUnsupportedReason,
            downloading = downloadingOptionId == item.id,
            downloadProgress = if (downloadingOptionId == item.id) downloadProgress else null,
            onRequestDownload = { onRequestDownload(item.id) },
            dragAnchorRootY = dragAnchorRootY,
            boxTopY = boxTopY,
            dragOffsetY = dragOffsetY,
            cardShape = cardShape,
            shadowSpotColor = shadowSpotColor,
            overlayMenuVisible = overlayMenuVisible
        )
    }
}

@Composable
private fun DraggingOverlay(
    item: ModelOption,
    readyForUse: Boolean,
    localModelSupported: Boolean,
    localModelUnsupportedReason: String,
    downloading: Boolean,
    downloadProgress: Float?,
    onRequestDownload: () -> Unit,
    dragAnchorRootY: Float,
    boxTopY: Float,
    dragOffsetY: Float,
    cardShape: androidx.compose.ui.graphics.Shape,
    shadowSpotColor: androidx.compose.ui.graphics.Color,
    overlayMenuVisible: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .pointerInput(Unit) { },
        contentAlignment = Alignment.TopCenter
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, (dragAnchorRootY - boxTopY + dragOffsetY).roundToInt()) }
                .shadow(12.dp, cardShape, spotColor = shadowSpotColor),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            ModelListCardContent(
                item = item,
                readyForUse = readyForUse,
                localModelSupported = localModelSupported,
                localModelUnsupportedReason = localModelUnsupportedReason,
                downloading = downloading,
                downloadProgress = downloadProgress,
                onRequestDownload = onRequestDownload,
                menuExpanded = false,
                onMenuClick = { },
                onRequestEdit = { },
                onRequestDelete = { },
                onDismissMenu = { },
                showMenu = overlayMenuVisible
            )
        }
    }
}

@Composable
private fun ModelListCardContent(
    item: ModelOption,
    readyForUse: Boolean,
    localModelSupported: Boolean,
    localModelUnsupportedReason: String,
    downloading: Boolean,
    downloadProgress: Float?,
    onRequestDownload: () -> Unit,
    menuExpanded: Boolean,
    onMenuClick: () -> Unit,
    onRequestEdit: () -> Unit,
    onRequestDelete: () -> Unit,
    onDismissMenu: () -> Unit,
    showMenu: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(drawableResForProvider(providerFromString(item.provider))),
            contentDescription = null,
            modifier = Modifier
                .size(24.dp)
                .padding(4.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text("${item.provider.uppercase()} · ${item.label}")
            Text(
                item.model,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.provider.equals("local", ignoreCase = true)) {
                val entry = LocalModelCatalog.byId(item.model)
                val sizeMb = entry?.let { (it.sizeBytesApprox / (1024 * 1024)).toString() } ?: "—"
                Text(
                    "Approx. ${sizeMb} MB · Local file",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                when {
                    !localModelSupported ->
                        Text(
                            localModelUnsupportedReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    downloading -> {
                        Text("Downloading...", style = MaterialTheme.typography.bodySmall)
                        if (downloadProgress != null) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp)
                            )
                        }
                    }
                    readyForUse ->
                        Text(
                            "Local file: downloaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    else ->
                        Text(
                            "Local file: not downloaded",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                }
            } else {
                Text(
                    if (readyForUse) "API key: configured" else "API key: not set",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (readyForUse) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
            }
        }

        if (
            item.provider.equals("local", ignoreCase = true) &&
            localModelSupported &&
            !downloading &&
            !readyForUse &&
            showMenu
        ) {
            IconButton(
                onClick = onRequestDownload,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = "Download local model",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (showMenu) {
            Box {
                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = onDismissMenu
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit") },
                        onClick = { onDismissMenu(); onRequestEdit() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        onClick = { onDismissMenu(); onRequestDelete() },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) }
                    )
                }
            }
        }
    }
}

/** 全螢幕模型選擇器（參考 App 選擇器：搜尋 + 網格圖示與名稱） */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ModelPickerSheet(
    models: List<KnownModel>,
    selected: KnownModel?,
    onDismiss: () -> Unit,
    onSelect: (KnownModel) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(models, searchQuery) {
        if (searchQuery.isBlank()) models
        else models.filter { opt ->
            opt.provider.displayName.contains(searchQuery, ignoreCase = true) ||
                opt.label.contains(searchQuery, ignoreCase = true) ||
                opt.model.contains(searchQuery, ignoreCase = true)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Select model") },
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        placeholder = { Text("Search models...") },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null)
                        },
                        singleLine = true
                    )

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        contentPadding = PaddingValues(Spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { "${it.provider}-${it.model}" }) { opt ->
                            val isSelected = selected?.model == opt.model && selected?.provider == opt.provider
                            Column(
                                modifier = Modifier
                                    .clickable {
                                        onSelect(opt)
                                        onDismiss()
                                    }
                                    .padding(Spacing.sm),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(drawableResForProvider(opt.provider)),
                                        contentDescription = null,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "${opt.provider.displayName} · ${opt.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class ModelSourceMode { CLOUD, LOCAL }

@Composable
private fun ModelUpsertDialog(
    title: String,
    initial: KnownModel?,
    initialKey: String = "",
    allowLocalModel: Boolean = true,
    localModelUnsupportedReason: String = "",
    onDismiss: () -> Unit,
    onConfirm: (KnownModel, String) -> Unit,
    onRequestDelete: (() -> Unit)? = null,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showModelPicker by remember { mutableStateOf(false) }
    var sourceMode by remember {
        mutableStateOf(
            if (initial?.provider == ModelProvider.LOCAL) ModelSourceMode.LOCAL else ModelSourceMode.CLOUD
        )
    }
    var selected by remember {
        mutableStateOf(
            initial ?: KNOWN_MODELS.first()
        )
    }
    var apiKey by remember { mutableStateOf(initialKey) }
    var reveal by remember { mutableStateOf(false) }

    LaunchedEffect(initial?.model, initial?.provider) {
        if (initial != null) {
            sourceMode = if (initial.provider == ModelProvider.LOCAL) ModelSourceMode.LOCAL else ModelSourceMode.CLOUD
            selected = initial
        }
    }

    val pickerModels = if (sourceMode == ModelSourceMode.LOCAL) KNOWN_LOCAL_MODELS else KNOWN_MODELS
    val effectivePickerModels = if (allowLocalModel) pickerModels else KNOWN_MODELS

    if (showModelPicker) {
        ModelPickerSheet(
            models = effectivePickerModels,
            selected = selected,
            onDismiss = { showModelPicker = false },
            onSelect = { selected = it; showModelPicker = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RadioButton(
                        selected = sourceMode == ModelSourceMode.CLOUD,
                        onClick = {
                            sourceMode = ModelSourceMode.CLOUD
                            selected = KNOWN_MODELS.first()
                        }
                    )
                    Text("Cloud API", style = MaterialTheme.typography.bodyMedium)
                    RadioButton(
                        selected = sourceMode == ModelSourceMode.LOCAL,
                        enabled = allowLocalModel,
                        onClick = {
                            if (allowLocalModel) {
                                sourceMode = ModelSourceMode.LOCAL
                                selected = KNOWN_LOCAL_MODELS.first()
                            }
                        }
                    )
                    Text("Local model", style = MaterialTheme.typography.bodyMedium)
                }
                if (!allowLocalModel) {
                    Text(
                        localModelUnsupportedReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                OutlinedTextField(
                    value = "${selected.provider.displayName} · ${selected.label}",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Model") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showModelPicker = true },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(drawableResForProvider(selected.provider)),
                            contentDescription = null
                        )
                    },
                    trailingIcon = {
                        IconButton(onClick = { showModelPicker = true }) {
                            Icon(Icons.Default.Search, contentDescription = "Select model")
                        }
                    }
                )

                if (sourceMode == ModelSourceMode.CLOUD) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { reveal = !reveal }) {
                                Icon(
                                    imageVector = if (reveal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (reveal) "Hide" else "Show"
                                )
                            }
                        }
                    )

                    TextButton(
                        onClick = {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(selected.provider.apiKeyUrl)))
                        }
                    ) { Text("Get API key") }
                } else {
                    Text(
                        "Local models require downloading a GGUF file before chatting. Models are tried from top to bottom; drag to reorder priority. Local mode supports text chat only (no ReAct/tools or cloud vision); Gemini remains available for automation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (initial != null && onRequestDelete != null) {
                    TextButton(
                        onClick = onRequestDelete,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Delete this model")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val keyOut = if (sourceMode == ModelSourceMode.LOCAL) "" else apiKey
                    onConfirm(selected, keyOut)
                }
            ) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

