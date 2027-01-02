package com.bailan.islandright.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings
import com.bailan.islandright.data.SettingsRepository
import com.bailan.islandright.util.RootActions
import com.bailan.islandright.util.SmsTestNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun IslandRightScreen() {
    val context = LocalContext.current
    val repository = remember { SettingsRepository(context) }
    val settings = repository.settings
    val scope = rememberCoroutineScope()
    val exportMime = "application/json"
    val exportName = "灵动岛左置-参数.json"

    var page by rememberSaveable { mutableIntStateOf(0) }
    var selectedState by rememberSaveable {
        mutableIntStateOf(IslandRightContract.EDITABLE_STATE_INDICES.first())
    }
    var restarting by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = menuOpen || page != 0) {
        if (menuOpen) menuOpen = false else page = 0
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    fun restartSystemUi() {
        if (restarting) return
        restarting = true
        Toast.makeText(
            context,
            "正在请求 root 并重启系统界面…",
            Toast.LENGTH_SHORT,
        ).show()
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                RootActions.restartSystemUi()
            }
            restarting = false
            Toast.makeText(
                context,
                if (success) {
                    "已请求重启系统界面，请稍候"
                } else {
                    "未获取到 root，请手动重启系统界面"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(exportMime),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { stream ->
                            stream.write(repository.exportJson().toByteArray(Charsets.UTF_8))
                            stream.flush()
                            true
                        } ?: false
                    } catch (_: Throwable) {
                        false
                    }
                }
                toast(if (success) "参数已导出" else "导出失败：无法写入文件")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val text = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)
                            ?.use { it.readText() }
                    } catch (_: Throwable) {
                        null
                    }
                }
                if (text != null && repository.importJson(text)) {
                    toast("导入成功，参数已生效")
                } else {
                    toast("导入失败：不是有效的参数文件")
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold { innerPadding ->
            AnimatedContent(
                targetState = page,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                transitionSpec = {
                    if (targetState > initialState) {
                        (slideInHorizontally(
                            animationSpec = tween(320, easing = FastOutSlowInEasing),
                        ) { it } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(320, easing = FastOutSlowInEasing),
                            ) { -it / 4 } + fadeOut(tween(220)))
                    } else {
                        (slideInHorizontally(
                            animationSpec = tween(320, easing = FastOutSlowInEasing),
                        ) { -it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = tween(320, easing = FastOutSlowInEasing),
                            ) { it } + fadeOut(tween(220)))
                    }
                },
                label = "pageTransition",
            ) { targetPage ->
                if (targetPage == 0) {
                    BasicTab(
                        modifier = Modifier.fillMaxSize(),
                        settings = settings,
                        repository = repository,
                        onOpenCustom = { page = 1 },
                        onMenu = { menuOpen = true },
                        onBack = { (context as? Activity)?.finish() },
                    )
                } else {
                    CustomTab(
                        modifier = Modifier.fillMaxSize(),
                        settings = settings,
                        repository = repository,
                        selectedState = selectedState,
                        onSelectState = { selectedState = it },
                        onMenu = { menuOpen = true },
                        onBack = { page = 0 },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = menuOpen,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(120)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { menuOpen = false },
            )
        }

        AnimatedVisibility(
            visible = menuOpen,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 44.dp, end = 16.dp),
            enter = fadeIn(tween(160)) + scaleIn(
                animationSpec = tween(180),
                initialScale = 0.92f,
                transformOrigin = TransformOrigin(1f, 0f),
            ),
            exit = fadeOut(tween(120)) + scaleOut(
                animationSpec = tween(120),
                targetScale = 0.92f,
                transformOrigin = TransformOrigin(1f, 0f),
            ),
        ) {
            SettingsActionMenu(
                restarting = restarting,
                onReset = {
                    menuOpen = false
                    repository.reset()
                    toast("已恢复默认参数")
                },
                onRestart = {
                    menuOpen = false
                    restartSystemUi()
                },
                onImport = {
                    menuOpen = false
                    importLauncher.launch(arrayOf("*/*"))
                },
                onExport = {
                    menuOpen = false
                    exportLauncher.launch(exportName)
                },
            )
        }
    }
}

@Composable
private fun BasicTab(
    modifier: Modifier,
    settings: IslandRightSettings,
    repository: SettingsRepository,
    onOpenCustom: () -> Unit,
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var anchorXDraft by remember(repository.revision) {
        mutableFloatStateOf(settings.anchorX.toFloat())
    }
    var anchorYDraft by remember(repository.revision) {
        mutableFloatStateOf(settings.anchorY.toFloat())
    }
    Column(
        modifier = modifier
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp),
    ) {
        SettingsHeader(
            title = "灵动岛左置",
            onMenu = onMenu,
            onBack = onBack,
        )
        Spacer(Modifier.height(4.dp))
        SectionTitle("预览")
        IslandHeroCard(settings = settings)

        SectionTitle("左置设置")
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                checked = settings.enabled,
                onCheckedChange = { repository.setEnabled(it) },
                title = "启用左置",
            )
            PreciseSliderPreference(
                value = anchorXDraft,
                onValueChange = { value ->
                    anchorXDraft = value
                    val rounded = value.roundToInt()
                    if (rounded != repository.settings.anchorX) {
                        repository.setAnchorX(rounded)
                    }
                },
                title = "基准 X（岛屿左边）",
                valueText = "${anchorXDraft.roundToInt()} px",
                valueRange = IslandRightContract.MIN_ANCHOR_X.toFloat()..
                    IslandRightContract.MAX_ANCHOR_X.toFloat(),
                unit = "px",
                enabled = settings.enabled,
            )
            PreciseSliderPreference(
                value = anchorYDraft,
                onValueChange = { value ->
                    anchorYDraft = value
                    val rounded = value.roundToInt()
                    if (rounded != repository.settings.anchorY) {
                        repository.setAnchorY(rounded)
                    }
                },
                title = "基准 Y（岛屿中心）",
                valueText = "${anchorYDraft.roundToInt()} px",
                valueRange = IslandRightContract.MIN_ANCHOR_Y.toFloat()..
                    IslandRightContract.MAX_ANCHOR_Y.toFloat(),
                unit = "px",
                enabled = settings.enabled,
            )
            SwitchPreference(
                checked = settings.bigWidth > 0,
                onCheckedChange = { enabled ->
                    repository.setBigWidth(
                        if (enabled) {
                            IslandRightContract.DEFAULT_CUSTOM_BIG_WIDTH
                        } else {
                            IslandRightContract.DEFAULT_BIG_WIDTH
                        },
                    )
                },
                title = "自定义大岛长度",
                enabled = settings.enabled,
            )
            PreciseSliderPreference(
                value = if (settings.bigWidth > 0) {
                    settings.bigWidth.toFloat()
                } else {
                    IslandRightContract.DEFAULT_CUSTOM_BIG_WIDTH.toFloat()
                },
                onValueChange = { value ->
                    val rounded = value.roundToInt().coerceIn(
                        IslandRightContract.MIN_BIG_WIDTH,
                        IslandRightContract.MAX_BIG_WIDTH,
                    )
                    if (rounded != repository.settings.bigWidth) {
                        repository.setBigWidth(rounded)
                    }
                },
                title = "大岛长度",
                valueText = if (settings.bigWidth > 0) {
                    "${settings.bigWidth} dp"
                } else {
                    "自动"
                },
                valueRange = IslandRightContract.MIN_BIG_WIDTH.toFloat()..
                    IslandRightContract.MAX_BIG_WIDTH.toFloat(),
                unit = "dp",
                enabled = settings.enabled && settings.bigWidth > 0,
            )
        }

        Spacer(Modifier.height(6.dp))
        SectionTitle("桌面")
        Card(modifier = Modifier.fillMaxWidth()) {
            SwitchPreference(
                checked = repository.hideLauncher,
                onCheckedChange = { hidden ->
                    if (!repository.setHideLauncher(hidden)) {
                        Toast.makeText(context, "无法修改桌面图标", Toast.LENGTH_SHORT).show()
                    }
                },
                title = "隐藏桌面图标",
                summary = "快捷方式已经并入通知与状态栏设置内",
            )
        }

        Spacer(Modifier.height(6.dp))
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenCustom),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "自定义调整参数",
                        color = scheme.onSurface,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "›",
                    color = scheme.onSurfaceVariantSummary,
                    fontSize = 22.sp,
                )
            }
        }

    }
}

@Composable
private fun CustomTab(
    modifier: Modifier,
    settings: IslandRightSettings,
    repository: SettingsRepository,
    selectedState: Int,
    onSelectState: (Int) -> Unit,
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val activeState = if (selectedState in IslandRightContract.EDITABLE_STATE_INDICES) {
        selectedState
    } else {
        IslandRightContract.EDITABLE_STATE_INDICES.first()
    }
    val stateScroll = rememberScrollState()
    LaunchedEffect(activeState) {
        stateScroll.scrollTo(0)
    }

    Column(modifier = modifier) {
        // Title, preview and state selector stay fixed; only the selected
        // state's adjustment card is shown and scrolls below them.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            SettingsHeader(
                title = "自定义调整",
                onMenu = onMenu,
                onBack = onBack,
            )
            Spacer(Modifier.height(4.dp))
            SectionTitle("实时预览")
            IslandCustomPreviewCard(
                settings = settings,
                selectedIndex = activeState,
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IslandRightContract.EDITABLE_STATE_INDICES.forEach { index ->
                    StateChip(
                        label = IslandRightContract.STATE_NAMES[index],
                        selected = index == activeState,
                        onClick = { onSelectState(index) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(stateScroll)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            AnimatedContent(
                targetState = activeState,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = {
                    if (targetState > initialState) {
                        (fadeIn(tween(200)) + slideInHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                        ) { it }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(
                                animationSpec = tween(300, easing = FastOutSlowInEasing),
                            ) { -it / 2 })
                    } else {
                        (fadeIn(tween(200)) + slideInHorizontally(
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                        ) { -it }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(
                                animationSpec = tween(300, easing = FastOutSlowInEasing),
                            ) { it / 2 })
                    }
                },
                label = "stateCard",
            ) { index ->
                StateCard(
                    index = index,
                    settings = settings,
                    repository = repository,
                    onSelect = { onSelectState(index) },
                )
            }
        }
    }
}

@Composable
private fun StateChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) scheme.primary else scheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun StateCard(
    index: Int,
    settings: IslandRightSettings,
    repository: SettingsRepository,
    onSelect: () -> Unit,
) {
    val state = settings.state(index)
    val lengthOnly = index in IslandRightContract.LENGTH_ONLY_STATE_INDICES
    val testContext = LocalContext.current
    var autoSmsTest by remember {
        mutableStateOf(SmsTestNotifier.isAutoEnabled(testContext))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            SmsTestNotifier.triggerNow(testContext)
        } else {
            Toast.makeText(testContext, "需要通知权限才能显示测试短信岛", Toast.LENGTH_SHORT).show()
        }
    }
    val triggerSmsTest: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 &&
            testContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            SmsTestNotifier.triggerNow(testContext)
        }
    }
    val relativeX = state.dx - IslandRightContract.defaultDx(index)
    val relativeY = state.dy - IslandRightContract.defaultDy(index)
    val currentWidth = if (index == 0) settings.bigWidth else state.width
    var xDraft by remember(index, repository.revision) {
        mutableFloatStateOf(relativeX.toFloat())
    }
    var yDraft by remember(index, repository.revision) {
        mutableFloatStateOf(relativeY.toFloat())
    }
    var widthDraft by remember(index, repository.revision, currentWidth) {
        mutableFloatStateOf(currentWidth.toFloat())
    }
    val digitIconIndex = IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_DIGIT_ICON)
    val appIconIndex = IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_APP_ICON)
    val smsIndex = IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_SMS)
    var timeXDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.digitTimeDx.toFloat())
    }
    var timeYDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.digitTimeDy.toFloat())
    }
    var callTimeXDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.digitCallTimeDx.toFloat())
    }
    var callTimeYDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.digitCallTimeDy.toFloat())
    }
    var appContentXDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.appContentDx.toFloat())
    }
    var appContentYDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.appContentDy.toFloat())
    }
    var smsContentXDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.smsContentDx.toFloat())
    }
    var smsContentYDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.smsContentDy.toFloat())
    }
    var smsTextXDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.smsTextDx.toFloat())
    }
    var smsTextYDraft by remember(index, repository.revision) {
        mutableFloatStateOf(settings.smsTextDy.toFloat())
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        if (!lengthOnly) {
            SwitchPreference(
                checked = state.enabled,
                onCheckedChange = { enabled ->
                    repository.setStateEnabled(index, enabled)
                    if (enabled) onSelect()
                },
                title = IslandRightContract.STATE_NAMES[index],
                enabled = settings.enabled,
            )
            if (index != appIconIndex && index != digitIconIndex && index != smsIndex) {
                PreciseSliderPreference(
                    value = xDraft,
                    onValueChange = { value ->
                        xDraft = value
                    val rounded = value.roundToInt()
                    val absolute = (IslandRightContract.defaultDx(index) + rounded)
                        .coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                    if (absolute != repository.settings.state(index).dx) {
                        repository.setStateDx(index, absolute)
                    }
                },
                title = "X 偏移",
                valueText = "${signed(xDraft.roundToInt())} px",
                valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                    IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                unit = "px",
                enabled = settings.enabled && state.enabled,
                onClick = onSelect,
            )
            PreciseSliderPreference(
                value = yDraft,
                onValueChange = { value ->
                    yDraft = value
                    val rounded = value.roundToInt()
                    val absolute = (IslandRightContract.defaultDy(index) + rounded)
                        .coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                    if (absolute != repository.settings.state(index).dy) {
                        repository.setStateDy(index, absolute)
                    }
                },
                title = "Y 偏移",
                valueText = "${signed(yDraft.roundToInt())} px",
                valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                    IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                unit = "px",
                enabled = settings.enabled && state.enabled,
                onClick = onSelect,
            )
            }
            if (index == appIconIndex) {
                SmallTitle(
                    text = "内容显示",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                PreciseSliderPreference(
                    value = appContentXDraft,
                    onValueChange = { value ->
                        appContentXDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.appContentDx) {
                            repository.setAppContentPosition(
                                rounded,
                                repository.settings.appContentDy,
                            )
                        }
                    },
                    title = "内容 X 偏移",
                    valueText = "${signed(appContentXDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                PreciseSliderPreference(
                    value = appContentYDraft,
                    onValueChange = { value ->
                        appContentYDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.appContentDy) {
                            repository.setAppContentPosition(
                                repository.settings.appContentDx,
                                rounded,
                            )
                        }
                    },
                    title = "内容 Y 偏移",
                    valueText = "${signed(appContentYDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
            }
            if (index == digitIconIndex) {
                SmallTitle(
                    text = "时间数字显示",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                PreciseSliderPreference(
                    value = timeXDraft,
                    onValueChange = { value ->
                        timeXDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.digitTimeDx) {
                            repository.setDigitTimePosition(
                                rounded,
                                repository.settings.digitTimeDy,
                            )
                        }
                    },
                    title = "时间数字 X 偏移",
                    valueText = "${signed(timeXDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                PreciseSliderPreference(
                    value = timeYDraft,
                    onValueChange = { value ->
                        timeYDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.digitTimeDy) {
                            repository.setDigitTimePosition(
                                repository.settings.digitTimeDx,
                                rounded,
                            )
                        }
                    },
                    title = "时间数字 Y 偏移",
                    valueText = "${signed(timeYDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                SmallTitle(
                    text = "通话计时显示",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                PreciseSliderPreference(
                    value = callTimeXDraft,
                    onValueChange = { value ->
                        callTimeXDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.digitCallTimeDx) {
                            repository.setDigitCallTimePosition(
                                rounded,
                                repository.settings.digitCallTimeDy,
                            )
                        }
                    },
                    title = "通话计时 X 偏移",
                    valueText = "${signed(callTimeXDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                PreciseSliderPreference(
                    value = callTimeYDraft,
                    onValueChange = { value ->
                        callTimeYDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.digitCallTimeDy) {
                            repository.setDigitCallTimePosition(
                                repository.settings.digitCallTimeDx,
                                rounded,
                            )
                        }
                    },
                    title = "通话计时 Y 偏移",
                    valueText = "${signed(callTimeYDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )

            }
            if (index == smsIndex) {
                SmallTitle(
                    text = "短信数字 / 提示文字",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                PreciseSliderPreference(
                    value = smsContentXDraft,
                    onValueChange = { value ->
                        smsContentXDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.smsContentDx) {
                            repository.setSmsContentPosition(
                                rounded,
                                repository.settings.smsContentDy,
                            )
                            if (autoSmsTest) SmsTestNotifier.triggerDebounced(testContext)
                        }
                    },
                    title = "短信数字 X 偏移",
                    valueText = "${signed(smsContentXDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                PreciseSliderPreference(
                    value = smsContentYDraft,
                    onValueChange = { value ->
                        smsContentYDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.smsContentDy) {
                            repository.setSmsContentPosition(
                                repository.settings.smsContentDx,
                                rounded,
                            )
                            if (autoSmsTest) SmsTestNotifier.triggerDebounced(testContext)
                        }
                    },
                    title = "短信数字 Y 偏移",
                    valueText = "${signed(smsContentYDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                PreciseSliderPreference(
                    value = smsTextXDraft,
                    onValueChange = { value ->
                        smsTextXDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.smsTextDx) {
                            repository.setSmsTextPosition(
                                rounded,
                                repository.settings.smsTextDy,
                            )
                            if (autoSmsTest) SmsTestNotifier.triggerDebounced(testContext)
                        }
                    },
                    title = "短信文字 X 偏移",
                    valueText = "${signed(smsTextXDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                PreciseSliderPreference(
                    value = smsTextYDraft,
                    onValueChange = { value ->
                        smsTextYDraft = value
                        val rounded = value.roundToInt().coerceIn(
                            IslandRightContract.STATE_OFFSET_MIN,
                            IslandRightContract.STATE_OFFSET_MAX,
                        )
                        if (rounded != repository.settings.smsTextDy) {
                            repository.setSmsTextPosition(
                                repository.settings.smsTextDx,
                                rounded,
                            )
                            if (autoSmsTest) SmsTestNotifier.triggerDebounced(testContext)
                        }
                    },
                    title = "短信文字 Y 偏移",
                    valueText = "${signed(smsTextYDraft.roundToInt())} px",
                    valueRange = IslandRightContract.STATE_OFFSET_MIN.toFloat()..
                        IslandRightContract.STATE_OFFSET_MAX.toFloat(),
                    unit = "px",
                    enabled = settings.enabled && state.enabled,
                    onClick = onSelect,
                )
                SmallTitle(
                    text = "岛屿测试",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
                SwitchPreference(
                    checked = autoSmsTest,
                    onCheckedChange = { enabled ->
                        autoSmsTest = enabled
                        SmsTestNotifier.setAutoEnabled(testContext, enabled)
                        if (enabled) triggerSmsTest()
                    },
                    title = "修改短信参数时自动触发测试岛",
                    enabled = settings.enabled && state.enabled,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = settings.enabled && state.enabled) {
                            triggerSmsTest()
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "立即触发测试短信岛",
                        color = MiuixTheme.colorScheme.primary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else {
            SmallTitle(
                text = IslandRightContract.STATE_NAMES[index],
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        PreciseSliderPreference(
            value = widthDraft,
            onValueChange = { value ->
                widthDraft = value
                val rounded = value.roundToInt()
                val width = when {
                    rounded <= 0 -> 0
                    index == 0 -> rounded.coerceIn(
                        IslandRightContract.MIN_BIG_WIDTH,
                        IslandRightContract.MAX_BIG_WIDTH,
                    )
                    else -> rounded.coerceIn(
                        IslandRightContract.widthMin(index),
                        IslandRightContract.widthMax(index),
                    )
                }
                widthDraft = width.toFloat()
                if (index == 0) {
                    if (width != repository.settings.bigWidth) {
                        repository.setBigWidth(width)
                    }
                } else if (width != repository.settings.state(index).width) {
                    repository.setStateWidth(index, width)
                }
            },
            title = if (index == 0) "大岛长度" else "岛屿长度",
            valueText = if (widthDraft.roundToInt() > 0) {
                "${widthDraft.roundToInt()} dp"
            } else {
                "自动"
            },
            valueRange = 0f..(if (index == 0) {
                IslandRightContract.MAX_BIG_WIDTH.toFloat()
            } else {
                IslandRightContract.widthMax(index).toFloat()
            }),
            unit = "dp",
            enabled = settings.enabled && (lengthOnly || state.enabled),
            onClick = onSelect,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    SmallTitle(
        text = text,
        modifier = Modifier.padding(top = 8.dp),
        insideMargin = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsHeader(
    title: String,
    onMenu: () -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(40.dp)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.CenterStart,
            ) {
                Canvas(
                    modifier = Modifier
                        .width(24.dp)
                        .height(24.dp),
                ) {
                    val path = Path().apply {
                        moveTo(size.width * 0.62f, size.height * 0.17f)
                        lineTo(size.width * 0.37f, size.height * 0.5f)
                        lineTo(size.width * 0.62f, size.height * 0.83f)
                    }
                    drawPath(
                        path = path,
                        color = scheme.onSurface,
                        style = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(40.dp)
                    .clickable(onClick = onMenu),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "⋮",
                    color = scheme.onSurface,
                    fontSize = 24.sp,
                )
            }
        }
        Spacer(Modifier.height(22.dp))
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp),
            color = scheme.onSurface,
            fontSize = 32.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun SettingsActionMenu(
    restarting: Boolean,
    onReset: () -> Unit,
    onRestart: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .width(190.dp)
            .shadow(8.dp, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surface),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            SettingsMenuItem("恢复默认", onClick = onReset)
            SettingsMenuItem(
                text = if (restarting) "正在重启…" else "重启系统界面",
                enabled = !restarting,
                onClick = onRestart,
            )
            SettingsMenuItem("导入参数", onClick = onImport)
            SettingsMenuItem("导出参数", onClick = onExport)
        }
    }
}

@Composable
private fun SettingsMenuItem(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val scheme = MiuixTheme.colorScheme
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        color = if (enabled) scheme.onSurface else scheme.disabledOnSurface,
        fontSize = 16.sp,
    )
}
