package com.example.dramaautoswipe.ui.main

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.dramaautoswipe.core.AdCountdownDetector
import com.example.dramaautoswipe.core.DetectionResult
import com.example.dramaautoswipe.core.NormalizedRect
import com.example.dramaautoswipe.core.ScreenOcrHelper
import com.example.dramaautoswipe.core.SwipeProfile
import kotlin.math.hypot
import kotlin.math.max

private enum class DragMode {
    NONE,
    MOVE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT
}

private data class OcrTestUiState(
    val isRunning: Boolean = false,
    val elapsedMs: Long = 0L,
    val lines: List<String> = emptyList(),
    val statusBadge: String? = null,
    val errorText: String? = null
)

@Composable
fun ProfileEditorDialog(
    initialProfile: SwipeProfile,
    isNewProfile: Boolean,
    onDismiss: () -> Unit,
    onSave: (SwipeProfile) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    val context = LocalContext.current

    var name by remember(initialProfile.id) { mutableStateOf(initialProfile.name) }
    var triggerKeywords by remember(initialProfile.id) { mutableStateOf(initialProfile.triggerKeywords) }
    var requireAdMarker by remember(initialProfile.id) { mutableStateOf(initialProfile.requireAdMarker) }
    var adAnchorKeywords by remember(initialProfile.id) { mutableStateOf(initialProfile.adAnchorKeywords) }
    var portraitRegion by remember(initialProfile.id) { mutableStateOf(initialProfile.portraitRegion) }
    var landscapeRegion by remember(initialProfile.id) { mutableStateOf(initialProfile.landscapeRegion) }

    var editingLandscape by remember { mutableStateOf(false) }
    var portraitBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var landscapeBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var testState by remember { mutableStateOf(OcrTestUiState()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showFullScreenCrop by remember { mutableStateOf(false) }

    val activeBitmap = if (editingLandscape) landscapeBitmap else portraitBitmap
    val activeRegion = if (editingLandscape) {
        (landscapeRegion ?: NormalizedRect.DEFAULT_LANDSCAPE).sanitized()
    } else {
        (portraitRegion ?: NormalizedRect.DEFAULT_PORTRAIT).sanitized()
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val decoded = decodeSampledBitmap(context, uri, maxSide = 1600) ?: return@rememberLauncherForActivityResult
        val isLandImage = decoded.width > decoded.height
        editingLandscape = isLandImage
        if (isLandImage) {
            landscapeBitmap = decoded
        } else {
            portraitBitmap = decoded
        }
        testState = OcrTestUiState()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Compact Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", maxLines = 1, softWrap = false)
                    }
                    Text(
                        text = if (isNewProfile) "新建方案" else "编辑方案",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Button(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp),
                        onClick = {
                            val updated = initialProfile.copy(
                                name = name.trim().ifEmpty { "自定义平台" },
                                triggerKeywords = triggerKeywords.trim().ifEmpty { "上滑继续观看" },
                                requireAdMarker = requireAdMarker,
                                adAnchorKeywords = adAnchorKeywords.trim().ifEmpty { SwipeProfile.DEFAULT_AD_ANCHORS },
                                portraitRegion = portraitRegion?.sanitized(),
                                landscapeRegion = landscapeRegion?.sanitized()
                            )
                            onSave(updated)
                        }
                    ) {
                        Text("保存", maxLines = 1, softWrap = false)
                    }
                }

                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CompactInputField(
                        label = "方案名称",
                        value = name,
                        onValueChange = { name = it },
                        placeholder = "如：平台 A / 自定义方案"
                    )

                    CompactInputField(
                        label = "触发关键字（逗号分隔）",
                        value = triggerKeywords,
                        onValueChange = { triggerKeywords = it },
                        placeholder = "上滑继续观看"
                    )

                    // Ad marker switch + anchors (keep explanation here per user request!)
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        "仅在检测到「广告」标识时触发",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        "在全屏界面检测广告标识，防误触且省电；纯自绘无文字App可关闭此项",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = requireAdMarker,
                                    onCheckedChange = { requireAdMarker = it }
                                )
                            }

                            if (requireAdMarker) {
                                CompactInputField(
                                    label = "广告锚点词（逗号分隔）",
                                    value = adAnchorKeywords,
                                    onValueChange = { adAnchorKeywords = it },
                                    placeholder = SwipeProfile.DEFAULT_AD_ANCHORS
                                )
                            }
                        }
                    }

                    // Orientation & Interactive Region Crop Editor
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "识别区域框选",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = !editingLandscape,
                                    onClick = {
                                        editingLandscape = false
                                        testState = OcrTestUiState()
                                    },
                                    label = {
                                        val suffix = if (portraitRegion == null) "默认" else "自定义"
                                        Text("竖屏($suffix)", maxLines = 1, softWrap = false)
                                    }
                                )
                                FilterChip(
                                    selected = editingLandscape,
                                    onClick = {
                                        editingLandscape = true
                                        testState = OcrTestUiState()
                                    },
                                    label = {
                                        val suffix = if (landscapeRegion == null) "默认" else "自定义"
                                        Text("横屏($suffix)", maxLines = 1, softWrap = false)
                                    }
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { imagePickerLauncher.launch("image/*") },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                ) {
                                    Text("导入截图框选", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (editingLandscape) {
                                            landscapeRegion = null
                                        } else {
                                            portraitRegion = null
                                        }
                                        testState = OcrTestUiState()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text("恢复默认框", maxLines = 1, softWrap = false)
                                }
                            }

                            RegionCropCanvas(
                                bitmap = activeBitmap,
                                isLandscape = editingLandscape,
                                region = activeRegion,
                                isFullScreen = false,
                                onDoubleTap = if (activeBitmap != null) {
                                    { showFullScreenCrop = true }
                                } else {
                                    null
                                },
                                onRegionChange = { updated ->
                                    if (editingLandscape) {
                                        landscapeRegion = updated
                                    } else {
                                        portraitRegion = updated
                                    }
                                }
                            )

                            Text(
                                text = activeRegion.formatPercentLabel(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Button(
                                enabled = activeBitmap != null && !testState.isRunning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                onClick = {
                                    val bmp = activeBitmap ?: return@Button
                                    testState = OcrTestUiState(isRunning = true)
                                    val previewProfile = initialProfile.copy(
                                        triggerKeywords = triggerKeywords,
                                        requireAdMarker = requireAdMarker,
                                        adAnchorKeywords = adAnchorKeywords
                                    )
                                    ScreenOcrHelper.testRecognizeCropped(
                                        context = context,
                                        fullBitmap = bmp,
                                        cropRegion = activeRegion,
                                        onResult = { lines, elapsedMs ->
                                            val eval = AdCountdownDetector.evaluate(
                                                visibleTexts = if (requireAdMarker) lines + "广告" else lines,
                                                triggerKeywords = previewProfile.parsedTriggerKeywords(),
                                                requireAdMarker = previewProfile.requireAdMarker,
                                                allowOcrFuzzy = true,
                                                adAnchorKeywords = previewProfile.parsedAdAnchors()
                                            )
                                            val badge = when (eval) {
                                                is DetectionResult.ReadyToSwipe ->
                                                    "✅ 命中触发词「${eval.matchedText}」，将自动翻页"
                                                is DetectionResult.CountingDown ->
                                                    "⏳ 识别为倒计时中「${eval.matchedText}」，会等待结束"
                                                is DetectionResult.None ->
                                                    "⚠️ 暂未命中触发词，请微调选框或检查关键字"
                                            }
                                            testState = OcrTestUiState(
                                                isRunning = false,
                                                elapsedMs = elapsedMs,
                                                lines = lines,
                                                statusBadge = badge
                                            )
                                        },
                                        onError = { msg ->
                                            testState = OcrTestUiState(
                                                isRunning = false,
                                                errorText = msg
                                            )
                                        }
                                    )
                                }
                            ) {
                                Text("测试 PP-OCRv6 识别", maxLines = 1, softWrap = false)
                            }

                            if (testState.isRunning || testState.statusBadge != null || testState.errorText != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    when {
                                        testState.isRunning -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                Text("正在识别…", style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                        testState.errorText != null -> {
                                            Text(
                                                text = testState.errorText ?: "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        else -> {
                                            Text(
                                                text = "${testState.statusBadge}（耗时 ${testState.elapsedMs}ms）",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = if (testState.lines.isEmpty()) {
                                                    "框内文字：未检测到清晰文字"
                                                } else {
                                                    "框内文字：${testState.lines.joinToString(" | ")}"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!initialProfile.isBuiltIn && onDelete != null) {
                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("删除此方案")
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    if (showFullScreenCrop && activeBitmap != null) {
        FullScreenCropDialog(
            bitmap = activeBitmap,
            isLandscape = editingLandscape,
            region = activeRegion,
            onRegionChange = { updated ->
                if (editingLandscape) {
                    landscapeRegion = updated
                } else {
                    portraitRegion = updated
                }
                testState = OcrTestUiState()
            },
            onResetDefault = {
                if (editingLandscape) {
                    landscapeRegion = null
                } else {
                    portraitRegion = null
                }
                testState = OcrTestUiState()
            },
            onDismiss = { showFullScreenCrop = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("确认删除方案") },
            text = { Text("确定要删除「${initialProfile.name}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete?.invoke(initialProfile.id)
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun CompactInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

@Composable
private fun FullScreenCropDialog(
    bitmap: Bitmap,
    isLandscape: Boolean,
    region: NormalizedRect,
    onRegionChange: (NormalizedRect) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A0B0E)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isLandscape) "全屏框选（横屏）" else "全屏框选（竖屏）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = region.formatPercentLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                    }
                    TextButton(onClick = onResetDefault) {
                        Text("恢复默认", color = Color.White.copy(alpha = 0.85f), maxLines = 1, softWrap = false)
                    }
                    Button(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        onClick = onDismiss
                    ) {
                        Text("完成", maxLines = 1, softWrap = false)
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    RegionCropCanvas(
                        bitmap = bitmap,
                        isLandscape = isLandscape,
                        region = region,
                        isFullScreen = true,
                        onDoubleTap = null,
                        onRegionChange = onRegionChange
                    )
                }
            }
        }
    }
}

@Composable
private fun RegionCropCanvas(
    bitmap: Bitmap?,
    isLandscape: Boolean,
    region: NormalizedRect,
    isFullScreen: Boolean = false,
    onDoubleTap: (() -> Unit)? = null,
    onRegionChange: (NormalizedRect) -> Unit
) {
    val latestRegion by rememberUpdatedState(region)
    val latestOnChange by rememberUpdatedState(onRegionChange)
    val density = LocalDensity.current
    val hitRadiusPx = with(density) { (if (isFullScreen) 36.dp else 28.dp).toPx() }

    val aspect = when {
        bitmap != null && bitmap.height > 0 -> bitmap.width.toFloat() / bitmap.height.toFloat()
        isLandscape -> 20f / 9f
        else -> 9f / 20f
    }.coerceIn(0.35f, 2.8f)

    BoxWithConstraints(
        modifier = if (isFullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val frameModifier = if (isFullScreen) {
            val containerW = maxWidth
            val containerH = maxHeight
            val targetW = if (containerW / aspect <= containerH) containerW else containerH * aspect
            val targetH = targetW / aspect
            Modifier.width(targetW).height(targetH)
        } else if (aspect >= 1f) {
            Modifier.fillMaxWidth().aspectRatio(aspect)
        } else {
            Modifier.heightIn(max = 280.dp).aspectRatio(aspect)
        }

        Box(
            modifier = frameModifier
                .clip(RoundedCornerShape(if (isFullScreen) 8.dp else 10.dp))
                .background(Color(0xFF14161B))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(if (isFullScreen) 8.dp else 10.dp))
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "待框选截图",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "导入截图后拖动绿框，双击可全屏框选",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            var dragMode by remember { mutableStateOf(DragMode.NONE) }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .let { base ->
                        if (onDoubleTap != null) {
                            base.pointerInput(onDoubleTap) {
                                detectTapGestures(onDoubleTap = { onDoubleTap() })
                            }
                        } else {
                            base
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val r = latestRegion.sanitized()
                                val lx = r.left * w
                                val rx = r.right * w
                                val ty = r.top * h
                                val by = r.bottom * h

                                val corners = listOf(
                                    DragMode.TOP_LEFT to Offset(lx, ty),
                                    DragMode.TOP_RIGHT to Offset(rx, ty),
                                    DragMode.BOTTOM_LEFT to Offset(lx, by),
                                    DragMode.BOTTOM_RIGHT to Offset(rx, by)
                                )
                                val nearest = corners.minByOrNull { (_, pt) ->
                                    hypot(offset.x - pt.x, offset.y - pt.y)
                                }
                                dragMode = when {
                                    nearest != null && hypot(offset.x - nearest.second.x, offset.y - nearest.second.y) <= hitRadiusPx ->
                                        nearest.first
                                    offset.x in lx..rx && offset.y in ty..by ->
                                        DragMode.MOVE
                                    else -> DragMode.NONE
                                }
                            },
                            onDragEnd = { dragMode = DragMode.NONE },
                            onDragCancel = { dragMode = DragMode.NONE },
                            onDrag = { change, dragAmount ->
                                if (dragMode == DragMode.NONE) return@detectDragGestures
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val dx = dragAmount.x / w
                                val dy = dragAmount.y / h
                                val cur = latestRegion.sanitized()
                                val minSpan = 0.06f

                                val next = when (dragMode) {
                                    DragMode.MOVE -> {
                                        val bw = cur.right - cur.left
                                        val bh = cur.bottom - cur.top
                                        val nl = (cur.left + dx).coerceIn(0f, 1f - bw)
                                        val nt = (cur.top + dy).coerceIn(0f, 1f - bh)
                                        NormalizedRect(nl, nt, nl + bw, nt + bh)
                                    }
                                    DragMode.TOP_LEFT -> cur.copy(
                                        left = (cur.left + dx).coerceIn(0f, cur.right - minSpan),
                                        top = (cur.top + dy).coerceIn(0f, cur.bottom - minSpan)
                                    )
                                    DragMode.TOP_RIGHT -> cur.copy(
                                        right = (cur.right + dx).coerceIn(cur.left + minSpan, 1f),
                                        top = (cur.top + dy).coerceIn(0f, cur.bottom - minSpan)
                                    )
                                    DragMode.BOTTOM_LEFT -> cur.copy(
                                        left = (cur.left + dx).coerceIn(0f, cur.right - minSpan),
                                        bottom = (cur.bottom + dy).coerceIn(cur.top + minSpan, 1f)
                                    )
                                    DragMode.BOTTOM_RIGHT -> cur.copy(
                                        right = (cur.right + dx).coerceIn(cur.left + minSpan, 1f),
                                        bottom = (cur.bottom + dy).coerceIn(cur.top + minSpan, 1f)
                                    )
                                    DragMode.NONE -> cur
                                }.sanitized()
                                latestOnChange(next)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val r = latestRegion.sanitized()
                val lx = r.left * w
                val ty = r.top * h
                val rx = r.right * w
                val by = r.bottom * h

                val maskColor = Color.Black.copy(alpha = 0.45f)
                if (ty > 0f) drawRect(maskColor, Offset.Zero, Size(w, ty))
                if (by < h) drawRect(maskColor, Offset(0f, by), Size(w, h - by))
                if (lx > 0f) drawRect(maskColor, Offset(0f, ty), Size(lx, by - ty))
                if (rx < w) drawRect(maskColor, Offset(rx, ty), Size(w - rx, by - ty))

                drawRect(
                    color = Color(0xFF4ADE80),
                    topLeft = Offset(lx, ty),
                    size = Size(rx - lx, by - ty),
                    style = Stroke(width = (if (isFullScreen) 3.5.dp else 3.dp).toPx())
                )

                val handleRadius = (if (isFullScreen) 10.dp else 7.dp).toPx()
                val handleStroke = 2.dp.toPx()
                listOf(
                    Offset(lx, ty),
                    Offset(rx, ty),
                    Offset(lx, by),
                    Offset(rx, by)
                ).forEach { corner ->
                    drawCircle(color = Color(0xFF6128FB), radius = handleRadius, center = corner)
                    drawCircle(
                        color = Color.White,
                        radius = handleRadius,
                        center = corner,
                        style = Stroke(width = handleStroke)
                    )
                }
            }

            if (bitmap != null && !isFullScreen) {
                Text(
                    text = "双击全屏框选",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

private fun decodeSampledBitmap(context: Context, uri: Uri, maxSide: Int): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val rawMax = max(boundsOpts.outWidth, boundsOpts.outHeight)
        if (rawMax <= 0) return null

        var sampleSize = 1
        while (rawMax / sampleSize > maxSide) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    } catch (_: Throwable) {
        null
    }
}
