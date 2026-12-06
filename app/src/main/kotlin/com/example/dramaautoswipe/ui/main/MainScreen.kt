package com.example.dramaautoswipe.ui.main

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.dramaautoswipe.R
import com.example.dramaautoswipe.core.AutoSwipeStore
import com.example.dramaautoswipe.core.HumanSwipeGenerator
import com.example.dramaautoswipe.core.HumanSwipePlan
import com.example.dramaautoswipe.core.SpeedProfile
import com.example.dramaautoswipe.core.SwipeDistance
import com.example.dramaautoswipe.core.SwipeProfile
import com.example.dramaautoswipe.ui.theme.AmbientDiffuseBackground
import com.example.dramaautoswipe.ui.theme.ExpressiveGlowSlider
import com.example.dramaautoswipe.ui.theme.GlassGradientButton
import com.example.dramaautoswipe.ui.theme.GlassSegmentedBar
import com.example.dramaautoswipe.ui.theme.LiquidGlassCard
import com.example.dramaautoswipe.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch

@Composable
fun DramaAutoSwipeScreen(
    onOpenAccessibilitySettings: () -> Unit,
    onStartWatching: () -> Unit,
    onStopWatching: () -> Unit
) {
    val uiState by AutoSwipeStore.state.collectAsState()
    val scrollState = rememberScrollState()
    val activeProfile = uiState.activeProfile
    val isDark = LocalIsDarkTheme.current

    var editingProfile by remember { mutableStateOf<SwipeProfile?>(null) }
    var editingIsNew by remember { mutableStateOf(false) }
    var pendingDeleteProfile by remember { mutableStateOf<SwipeProfile?>(null) }

    AmbientDiffuseBackground(
        isRunning = uiState.isMonitoringActive,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Compact Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_app_logo_preview),
                    contentDescription = "应用图标",
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Text(
                    text = "短剧自动翻页",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // Status Card (Original Layout + Liquid Glass + Red Stop Button)
            StatusHeroCard(
                isConnected = uiState.isAccessibilityConnected,
                isMonitoring = uiState.isMonitoringActive,
                swipeCount = uiState.swipeCount,
                lastHint = uiState.lastDetectedHint,
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onStartWatching = onStartWatching,
                onStopWatching = onStopWatching
            )

            // Profile Switcher Card (Style 1 Layout: inline pills in header + glass dropdown)
            ProfileSwitcherCard(
                profiles = uiState.profiles,
                activeProfile = activeProfile,
                onSelectProfile = { AutoSwipeStore.selectProfile(it.id) },
                onEditCurrent = {
                    editingIsNew = false
                    editingProfile = activeProfile
                },
                onCreateNew = {
                    editingIsNew = true
                    editingProfile = SwipeProfile.createBlank("自定义平台 ${uiState.profiles.size}")
                },
                onDeleteCurrent = {
                    if (!activeProfile.isBuiltIn) {
                        pendingDeleteProfile = activeProfile
                    }
                }
            )

            // Delay & Speed Settings Card (placed BEFORE preview card)
            LiquidGlassCard(
                cornerRadius = 20.dp,
                contentPadding = 12.dp
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "滑动节奏",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${uiState.settings.minDelayMs}ms ~ ${uiState.settings.maxDelayMs}ms",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "最短 ${uiState.settings.minDelayMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(76.dp)
                        )
                        ExpressiveGlowSlider(
                            value = uiState.settings.minDelayMs.toFloat(),
                            onValueChange = { snapped ->
                                val step = snapped.toInt()
                                AutoSwipeStore.updateSettings {
                                    it.copy(
                                        minDelayMs = step,
                                        maxDelayMs = maxOf(it.maxDelayMs, step)
                                    )
                                }
                            },
                            valueRange = 0f..1500f,
                            step = 50f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "最长 ${uiState.settings.maxDelayMs}ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(76.dp)
                        )
                        ExpressiveGlowSlider(
                            value = uiState.settings.maxDelayMs.toFloat(),
                            onValueChange = { snapped ->
                                val step = snapped.toInt()
                                AutoSwipeStore.updateSettings {
                                    it.copy(
                                        minDelayMs = minOf(it.minDelayMs, step),
                                        maxDelayMs = step
                                    )
                                }
                            },
                            valueRange = 0f..2500f,
                            step = 50f,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(
                        color = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFF94A3B8).copy(alpha = 0.2f)
                    )

                    Text(
                        text = "手指滑屏速度",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    val speedLabels = remember {
                        SpeedProfile.entries.map { it.label.replace("（推荐）", "") }
                    }
                    val selectedIdx = SpeedProfile.entries.indexOf(uiState.settings.speedProfile).coerceAtLeast(0)
                    GlassSegmentedBar(
                        options = speedLabels,
                        selectedIndex = selectedIdx,
                        onSelect = { idx ->
                            AutoSwipeStore.updateSettings {
                                it.copy(speedProfile = SpeedProfile.entries[idx])
                            }
                        }
                    )

                    Text(
                        text = "滑屏距离",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    val distanceLabels = remember {
                        SwipeDistance.entries.map { it.label }
                    }
                    val selectedDistIdx = SwipeDistance.entries.indexOf(uiState.settings.swipeDistance).coerceAtLeast(0)
                    GlassSegmentedBar(
                        options = distanceLabels,
                        selectedIndex = selectedDistIdx,
                        onSelect = { idx ->
                            AutoSwipeStore.updateSettings {
                                it.copy(swipeDistance = SwipeDistance.entries[idx])
                            }
                        }
                    )
                }
            }

            // Human Swipe Preview Card (placed BELOW 滑动节奏)
            HumanSwipePreviewCard(
                speedProfile = uiState.settings.speedProfile,
                swipeDistance = uiState.settings.swipeDistance
            )

            // Logs Card
            LiquidGlassCard(
                cornerRadius = 20.dp,
                contentPadding = 12.dp
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "运行日志",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (uiState.logs.isEmpty()) {
                        Text(
                            text = "暂无记录",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.logs.take(15).forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = entry.timeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = entry.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (entry.isHighlight) FontWeight.Medium else FontWeight.Normal,
                                    color = if (entry.isHighlight) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }

    editingProfile?.let { target ->
        ProfileEditorDialog(
            initialProfile = target,
            isNewProfile = editingIsNew,
            onDismiss = { editingProfile = null },
            onSave = { saved ->
                AutoSwipeStore.saveProfile(saved)
                editingProfile = null
            },
            onDelete = if (!target.isBuiltIn) {
                { id ->
                    AutoSwipeStore.deleteProfile(id)
                    editingProfile = null
                }
            } else {
                null
            }
        )
    }

    pendingDeleteProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteProfile = null },
            title = { Text("确认删除方案") },
            text = { Text("确定要删除「${target.name}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        AutoSwipeStore.deleteProfile(target.id)
                        pendingDeleteProfile = null
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteProfile = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileSwitcherCard(
    profiles: List<SwipeProfile>,
    activeProfile: SwipeProfile,
    onSelectProfile: (SwipeProfile) -> Unit,
    onEditCurrent: () -> Unit,
    onCreateNew: () -> Unit,
    onDeleteCurrent: () -> Unit
) {
    var dropdownExpanded by remember { mutableStateOf(false) }
    val isDark = LocalIsDarkTheme.current

    val pillBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.80f)
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.96f)
    val dropdownBg = if (isDark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.65f)
    val dropdownBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.90f)

    LiquidGlassCard(
        cornerRadius = 20.dp,
        contentPadding = 12.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "识别方案",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeaderGlassPill(
                        text = "编辑",
                        textColor = MaterialTheme.colorScheme.onSurface,
                        bgColor = pillBg,
                        borderColor = pillBorder,
                        enabled = true,
                        onClick = onEditCurrent
                    )
                    HeaderGlassPill(
                        text = "+ 新建",
                        textColor = MaterialTheme.colorScheme.primary,
                        bgColor = pillBg,
                        borderColor = pillBorder,
                        enabled = true,
                        onClick = onCreateNew
                    )
                    HeaderGlassPill(
                        text = "删除",
                        textColor = MaterialTheme.colorScheme.error,
                        bgColor = pillBg,
                        borderColor = pillBorder,
                        enabled = !activeProfile.isBuiltIn,
                        onClick = onDeleteCurrent
                    )
                }
            }

            ExposedDropdownMenuBox(
                expanded = dropdownExpanded,
                onExpandedChange = { dropdownExpanded = it }
            ) {
                Row(
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(dropdownBg)
                        .border(1.dp, dropdownBorder, RoundedCornerShape(14.dp))
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = activeProfile.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = dropdownExpanded)
                }

                ExposedDropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false }
                ) {
                    profiles.forEach { profile ->
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = profile.name,
                                        fontWeight = if (profile.id == activeProfile.id) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = if (profile.isBuiltIn) "默认" else "自定义",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            onClick = {
                                onSelectProfile(profile)
                                dropdownExpanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderGlassPill(
    text: String,
    textColor: Color,
    bgColor: Color,
    borderColor: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val alpha = if (enabled) 1f else 0.36f
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor.copy(alpha = bgColor.alpha * alpha))
            .border(1.dp, borderColor.copy(alpha = borderColor.alpha * alpha), RoundedCornerShape(999.dp))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = textColor.copy(alpha = alpha),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun StatusHeroCard(
    isConnected: Boolean,
    isMonitoring: Boolean,
    swipeCount: Int,
    lastHint: String,
    onOpenAccessibilitySettings: () -> Unit,
    onStartWatching: () -> Unit,
    onStopWatching: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val (badgeColor, statusTitle) = when {
        !isConnected -> Color(0xFFF59E0B) to "未开启无障碍权限"
        isMonitoring -> Color(0xFF10B981) to "自动翻页运行中"
        else -> Color(0xFF6366F1) to "已就绪（未启动）"
    }

    val pulseTransition = rememberInfiniteTransition(label = "statusPulse")
    val pulseRadiusScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 2.1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseScale"
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseAlpha"
    )

    val statsBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.62f)
    val statsBorder = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.85f)

    LiquidGlassCard(
        cornerRadius = 20.dp,
        isHero = true,
        isRunning = isMonitoring,
        contentPadding = 12.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.size(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isMonitoring) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = badgeColor.copy(alpha = pulseAlpha),
                                radius = (size.minDimension / 4f) * pulseRadiusScale
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(badgeColor)
                    )
                }
                Text(
                    text = statusTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(statsBg)
                    .border(0.8.dp, statsBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "已跳过",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$swipeCount 次",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = lastHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }

            val violetBlueBrush = Brush.linearGradient(
                listOf(Color(0xFF7C3AED), Color(0xFF3B82F6))
            )
            val crimsonRedBrush = Brush.linearGradient(
                listOf(Color(0xFFF43F5E), Color(0xFFDC2626))
            )

            when {
                !isConnected -> {
                    GlassGradientButton(
                        text = "前往开启无障碍权限",
                        brush = violetBlueBrush,
                        onClick = onOpenAccessibilitySettings
                    )
                }
                !isMonitoring -> {
                    GlassGradientButton(
                        text = "开始看剧（开启自动翻页）",
                        brush = violetBlueBrush,
                        onClick = onStartWatching
                    )
                }
                else -> {
                    GlassGradientButton(
                        text = "关闭自动翻页",
                        brush = crimsonRedBrush,
                        onClick = onStopWatching
                    )
                }
            }
        }
    }
}

@Composable
private fun HumanSwipePreviewCard(
    speedProfile: SpeedProfile,
    swipeDistance: SwipeDistance
) {
    var previewLandscape by remember { mutableStateOf(false) }
    var currentPlan by remember { mutableStateOf<HumanSwipePlan?>(null) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val isDark = LocalIsDarkTheme.current

    val simW = if (previewLandscape) 2400 else 1080
    val simH = if (previewLandscape) 1080 else 2400

    val segTrackBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFF94A3B8).copy(alpha = 0.16f)
    val pillBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.80f)
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.96f)

    LiquidGlassCard(
        cornerRadius = 20.dp,
        contentPadding = 12.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "滑动轨迹预览",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                currentPlan?.let { plan ->
                    Text(
                        text = "${plan.totalDurationMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(segTrackBg)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(false to "竖屏", true to "横屏").forEach { (land, label) ->
                        val active = previewLandscape == land
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    when {
                                        active && isDark -> Color(0xFF6D28D9)
                                        active -> Color.White.copy(alpha = 0.95f)
                                        else -> Color.Transparent
                                    }
                                )
                                .clickable {
                                    previewLandscape = land
                                    currentPlan = null
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    active && isDark -> Color.White
                                    active -> Color(0xFF4F46E5)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(pillBg)
                        .border(1.dp, pillBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            val plan = HumanSwipeGenerator.generatePlan(simW, simH, speedProfile, swipeDistance)
                            currentPlan = plan
                            scope.launch {
                                progress.snapTo(0f)
                                progress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = plan.totalDurationMs.toInt().coerceIn(60, 700),
                                        easing = LinearEasing
                                    )
                                )
                            }
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "演示一次",
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val boxModifier = if (previewLandscape) {
                    Modifier.width(196.dp).height(90.dp)
                } else {
                    Modifier.width(84.dp).height(168.dp)
                }

                Box(
                    modifier = boxModifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF131722))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height

                        drawRoundRect(
                            color = Color(0xFFFF8844).copy(alpha = 0.55f),
                            topLeft = Offset(w * 0.08f, h * 0.83f),
                            size = Size(w * 0.84f, h * 0.09f),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                        if (previewLandscape) {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.25f),
                                topLeft = Offset(w * 0.38f, h * 0.40f),
                                size = Size(w * 0.24f, h * 0.14f),
                                cornerRadius = CornerRadius(10f, 10f)
                            )
                        }

                        val plan = currentPlan
                        if (plan != null && plan.points.size >= 2) {
                            val pts = plan.points.map {
                                Offset(it.x / simW * w, it.y / simH * h)
                            }
                            val path = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                for (i in 1 until pts.size) {
                                    lineTo(pts[i].x, pts[i].y)
                                }
                            }
                            drawPath(
                                path = path,
                                color = Color(0xFF34D399).copy(alpha = 0.85f),
                                style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                            )

                            val idxFloat = progress.value * (pts.size - 1)
                            val idx0 = idxFloat.toInt().coerceIn(0, pts.size - 2)
                            val frac = idxFloat - idx0
                            val curX = pts[idx0].x + (pts[idx0 + 1].x - pts[idx0].x) * frac
                            val curY = pts[idx0].y + (pts[idx0 + 1].y - pts[idx0].y) * frac

                            drawCircle(
                                color = Color(0xFF34D399),
                                radius = 7.5f,
                                center = Offset(curX, curY)
                            )
                        }
                    }
                }
            }
        }
    }
}
