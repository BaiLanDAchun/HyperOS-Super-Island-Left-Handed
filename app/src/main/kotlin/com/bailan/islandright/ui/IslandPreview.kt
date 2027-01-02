package com.bailan.islandright.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val PreviewIslandColor = Color.Black
private val PreviewIslandContent = Color.White

internal enum class PreviewScene {
    MEDIA,
    OVERVIEW,
    SMALL,
    EXPANDED,
    ART,
    WAVE,
    DUAL,
    DIGIT_ICON,
    APP_ICON,
    CHARGE,
}

@Composable
internal fun IslandHeroCard(
    settings: IslandRightSettings,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        IslandPreviewCanvas(
            settings = settings,
            scene = PreviewScene.OVERVIEW,
            modifier = Modifier
                .padding(10.dp)
                .fillMaxWidth()
                .height(130.dp),
        )
    }
}

@Composable
internal fun IslandCustomPreviewCard(
    settings: IslandRightSettings,
    selectedIndex: Int,
) {
    val scene = previewSceneFor(selectedIndex)
    Card(modifier = Modifier.fillMaxWidth()) {
        IslandPreviewCanvas(
            settings = settings,
            scene = scene,
            highlightIndex = selectedIndex,
            modifier = Modifier
                .padding(10.dp)
                .fillMaxWidth()
                .height(130.dp),
        )
    }
}

@Composable
private fun IslandPreviewCanvas(
    settings: IslandRightSettings,
    scene: PreviewScene,
    modifier: Modifier,
    highlightIndex: Int? = null,
) {
    val context = LocalContext.current
    val screenWidthPx = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
    val density = context.resources.displayMetrics.density

    val scheme = MiuixTheme.colorScheme
    val previewContent = scheme.onSurface

    BoxWithConstraints(
        modifier = modifier.clip(RoundedCornerShape(22.dp)),
    ) {
        val scale = maxWidth.value / screenWidthPx
        val previewHeight = maxHeight
        val enabled = settings.enabled

        val systemBig = 150.dp
        val defaultBig = if (settings.enabled && settings.bigWidth > 0) {
            settings.bigWidth.dp.coerceAtMost(maxWidth)
        } else {
            systemBig
        }
        fun styleWidth(index: Int, fallback: Dp): Dp {
            val width = settings.state(index).width
            return if (width > 0) width.dp.coerceAtMost(maxWidth) else fallback
        }
        val bigWidth = when (scene) {
            PreviewScene.ART -> styleWidth(4, systemBig)
            PreviewScene.WAVE -> styleWidth(5, systemBig)
            PreviewScene.DIGIT_ICON -> styleWidth(7, systemBig)
            PreviewScene.APP_ICON -> styleWidth(8, systemBig)
            PreviewScene.CHARGE -> styleWidth(9, systemBig)
            else -> defaultBig
        }
        val smallWidth = styleWidth(1, 96.dp)
        val subWidth = styleWidth(
            if (scene == PreviewScene.DUAL && highlightIndex == 6) 6 else 2,
            72.dp,
        )
        val gap = 8.dp
        val previewWidth = maxWidth
        val expandedWidth = styleWidth(
            3,
            (maxWidth - 28.dp).coerceAtMost(360.dp),
        )

        val sceneWidth = when (scene) {
            PreviewScene.SMALL -> smallWidth
            PreviewScene.EXPANDED -> expandedWidth
            PreviewScene.DUAL -> bigWidth + gap + subWidth
            else -> bigWidth
        }

        val smallState = settings.state(IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_SMALL))
        // Big-island position is driven exclusively by the main page's anchor.
        val horizontalState = if (scene == PreviewScene.SMALL) smallState else null

        val rawLeftPx = settings.anchorX + (horizontalState?.dx ?: 0)
        val leftDpTarget = if (enabled) {
            (rawLeftPx * scale).dp
        } else {
            (maxWidth - sceneWidth) / 2
        }
        val maxLeft = (maxWidth - sceneWidth).coerceAtLeast(0.dp)
        val leftDp by animateDpAsState(
            targetValue = leftDpTarget.coerceIn(0.dp, maxLeft),
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
            label = "islandPreviewX",
        )

        val verticalPx = settings.anchorY - IslandRightContract.DEFAULT_ANCHOR_Y +
            (if (scene == PreviewScene.SMALL) smallState.dy else 0)
        val topTarget = (9 + verticalPx * scale).dp
        val capsuleHeight = 34.dp
        val topDp by animateDpAsState(
            targetValue = topTarget.coerceIn(0.dp, (previewHeight - capsuleHeight).coerceAtLeast(0.dp)),
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
            label = "islandPreviewY",
        )

        val artIndex = IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_ART)
        val artShift = if (settings.effectiveEnabled(artIndex)) {
            ((settings.state(artIndex).dx - IslandRightContract.defaultDx(artIndex)) * scale)
                .dp
                .coerceAtMost(0.dp)
        } else {
            0.dp
        }
        val waveIndex = IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_WAVE)
        val waveShift = if (settings.effectiveEnabled(waveIndex)) {
            ((settings.state(waveIndex).dx - IslandRightContract.defaultDx(waveIndex)) * scale).dp
        } else {
            0.dp
        }
        val subIconShift = elementShift(settings, IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_SUB_ICON), scale)
        val digitShift = elementShift(settings, IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_DIGIT_ICON), scale)
        val digitEnabled = settings.effectiveEnabled(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_DIGIT_ICON),
        )
        val digitTimeShiftX = if (digitEnabled) (settings.digitTimeDx * scale).dp else 0.dp
        val digitTimeShiftY = if (digitEnabled) (settings.digitTimeDy * scale).dp else 0.dp
        val appIconShift = elementShift(settings, IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_APP_ICON), scale)
        val appEnabled = settings.effectiveEnabled(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_APP_ICON),
        )
        val appContentShiftX = if (appEnabled) (settings.appContentDx * scale).dp else 0.dp
        val appContentShiftY = if (appEnabled) (settings.appContentDy * scale).dp else 0.dp
        val expShiftX = elementShift(settings, IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_EXPANDED), scale)
        val expShiftY = elementShiftY(settings, IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_EXPANDED), scale)

        val clockTarget = when {
            !enabled || scene == PreviewScene.EXPANDED -> 14.dp
            else -> (leftDp + sceneWidth + 6.dp).coerceAtMost(maxWidth - 42.dp)
        }
        val clockStart by animateDpAsState(
            targetValue = clockTarget,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
            label = "previewClock",
        )
        Text(
            text = "09:41",
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = clockStart, y = 11.dp),
            color = previewContent.copy(alpha = 0.92f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        StatusIcons(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 14.dp, top = 11.dp),
            color = previewContent,
        )

        AnimatedContent(
            targetState = scene,
            modifier = Modifier.matchParentSize(),
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                if (forward) {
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
            label = "previewScene",
        ) { targetScene ->
            Box(modifier = Modifier.fillMaxSize()) {
                when (targetScene) {
            PreviewScene.OVERVIEW -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.MEDIA,
                    artShift = artShift,
                    waveShift = waveShift,
                    digitShift = 0.dp,
                    appShift = 0.dp,
                )
                val expandedLeft = (((previewWidth - expandedWidth) / 2) + expShiftX)
                    .coerceIn(0.dp, (previewWidth - expandedWidth).coerceAtLeast(0.dp))
                val expandedMaxTop = (previewHeight - 68.dp).coerceAtLeast(34.dp)
                val expandedTop = (topDp + capsuleHeight + 6.dp + expShiftY)
                    .coerceIn(34.dp, expandedMaxTop)
                ExpandedCardPreview(
                    modifier = Modifier
                        .offset(x = expandedLeft, y = expandedTop)
                        .width(expandedWidth)
                        .height(68.dp),
                )
            }

            PreviewScene.EXPANDED -> {
                val expandedLeft = (((previewWidth - expandedWidth) / 2) + expShiftX)
                    .coerceIn(0.dp, (previewWidth - expandedWidth).coerceAtLeast(0.dp))
                val expandedTop = (40.dp + expShiftY + ((settings.anchorY - IslandRightContract.DEFAULT_ANCHOR_Y) * scale).dp)
                    .coerceIn(34.dp, (previewHeight - 68.dp).coerceAtLeast(34.dp))
                ExpandedCardPreview(
                    modifier = Modifier
                        .offset(x = expandedLeft, y = expandedTop)
                        .width(expandedWidth)
                        .height(68.dp),
                    highlight = highlightIndex == 3,
                )
            }

            PreviewScene.SMALL -> {
                SmallCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(smallWidth)
                        .height(capsuleHeight),
                    iconShift = 0.dp,
                    highlightCapsule = highlightIndex == 1,
                )
            }

            PreviewScene.DUAL -> {
                DualCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(sceneWidth)
                        .height(capsuleHeight),
                    bigWidth = bigWidth,
                    subWidth = subWidth,
                    gap = gap,
                    iconShift = subIconShift,
                    artShift = artShift,
                    waveShift = waveShift,
                    highlightSubCapsule = highlightIndex == 2,
                    highlightSubIcon = highlightIndex == 6,
                )
            }

            PreviewScene.DIGIT_ICON -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.DIGIT,
                    artShift = 0.dp,
                    waveShift = 0.dp,
                    digitShift = digitShift,
                    appShift = 0.dp,
                    highlightDigit = highlightIndex == 7,
                    timeShiftX = digitTimeShiftX,
                    timeShiftY = digitTimeShiftY,
                )
            }

            PreviewScene.APP_ICON -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.APP,
                    artShift = 0.dp,
                    waveShift = 0.dp,
                    digitShift = 0.dp,
                    appShift = appIconShift,
                    appContentShiftX = appContentShiftX,
                    appContentShiftY = appContentShiftY,
                    highlightApp = highlightIndex == 8,
                )
            }

            PreviewScene.ART -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.MEDIA,
                    artShift = artShift,
                    waveShift = waveShift,
                    digitShift = 0.dp,
                    appShift = 0.dp,
                    highlightArt = highlightIndex == 4,
                )
            }

            PreviewScene.WAVE -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.MEDIA,
                    artShift = artShift,
                    waveShift = waveShift,
                    digitShift = 0.dp,
                    appShift = 0.dp,
                    highlightWave = highlightIndex == 5,
                )
            }

            PreviewScene.CHARGE -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.DIGIT,
                    artShift = 0.dp,
                    waveShift = 0.dp,
                    digitShift = 0.dp,
                    appShift = 0.dp,
                    alignIconRight = false,
                    highlightCapsule = highlightIndex == 9,
                )
            }

            PreviewScene.MEDIA -> {
                BigCapsule(
                    modifier = Modifier
                        .offset(x = leftDp, y = topDp)
                        .width(bigWidth)
                        .height(capsuleHeight),
                    content = CapsuleContent.MEDIA,
                    artShift = artShift,
                    waveShift = waveShift,
                    digitShift = 0.dp,
                    appShift = 0.dp,
                    highlightCapsule = highlightIndex == 0,
                )
            }
            }
        }
        }
    }
}

private fun previewSceneFor(index: Int): PreviewScene = when (index) {
    0 -> PreviewScene.MEDIA
    1 -> PreviewScene.SMALL
    2 -> PreviewScene.DUAL
    3 -> PreviewScene.EXPANDED
    4 -> PreviewScene.ART
    5 -> PreviewScene.WAVE
    6 -> PreviewScene.DUAL
    7 -> PreviewScene.DIGIT_ICON
    8 -> PreviewScene.APP_ICON
    9 -> PreviewScene.CHARGE
    else -> PreviewScene.MEDIA
}

private fun Modifier.targetRing(active: Boolean, shape: Shape): Modifier =
    if (active) border(2.5.dp, Color.White, shape) else this

private fun relativeDx(settings: IslandRightSettings, index: Int): Int =
    settings.state(index).dx - IslandRightContract.defaultDx(index)

private fun relativeDy(settings: IslandRightSettings, index: Int): Int =
    settings.state(index).dy - IslandRightContract.defaultDy(index)

private fun elementShift(settings: IslandRightSettings, index: Int, scale: Float): Dp {
    val absolute = if (settings.effectiveEnabled(index)) settings.state(index).dx else 0
    return (absolute * scale).dp
}

private fun elementShiftY(settings: IslandRightSettings, index: Int, scale: Float): Dp {
    val absolute = if (settings.effectiveEnabled(index)) settings.state(index).dy else 0
    return (absolute * scale).dp
}

private enum class CapsuleContent { MEDIA, DIGIT, APP }

@Composable
private fun BigCapsule(
    modifier: Modifier,
    content: CapsuleContent,
    artShift: Dp,
    waveShift: Dp,
    digitShift: Dp,
    appShift: Dp,
    appContentShiftX: Dp = 0.dp,
    appContentShiftY: Dp = 0.dp,
    alignIconRight: Boolean = true,
    highlightCapsule: Boolean = false,
    highlightArt: Boolean = false,
    highlightWave: Boolean = false,
    highlightDigit: Boolean = false,
    highlightApp: Boolean = false,
    timeShiftX: Dp = 0.dp,
    timeShiftY: Dp = 0.dp,
) {
    val iconEndPadding = with(LocalDensity.current) {
        (8.dp.toPx() - 1f).toDp()
    }
    Box(
        modifier = modifier
            .shadow(elevation = 10.dp, shape = CircleShape, clip = false)
            .clip(CircleShape)
            .background(PreviewIslandColor)
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .targetRing(highlightCapsule, CircleShape),
    ) {
        when (content) {
            CapsuleContent.MEDIA -> {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EqualizerIcon(
                        modifier = Modifier
                            .offset(x = waveShift)
                            .width(24.dp)
                            .height(16.dp)
                            .targetRing(highlightWave, RoundedCornerShape(4.dp)),
                    )
                    Text(
                        text = "1:24",
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = iconEndPadding)
                        .offset(x = artShift)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    PreviewIslandContent.copy(alpha = 0.82f),
                                    PreviewIslandContent.copy(alpha = 0.32f),
                                ),
                            ),
                        )
                        .targetRing(highlightArt, CircleShape),
                )
            }

            CapsuleContent.DIGIT -> {
                Box(
                    modifier = Modifier
                        .align(if (alignIconRight) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(
                            end = if (alignIconRight) iconEndPadding else 0.dp,
                            start = if (alignIconRight) 0.dp else 12.dp,
                        )
                        .width(24.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(PreviewIslandContent.copy(alpha = 0.18f))
                        .targetRing(highlightDigit, RoundedCornerShape(6.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(10.dp)
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(PreviewIslandContent),
                    )
                }
                Text(
                    text = "00:12",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = timeShiftX, y = timeShiftY),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            CapsuleContent.APP -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = iconEndPadding)
                        .size(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    PreviewIslandContent.copy(alpha = 0.82f),
                                    PreviewIslandContent.copy(alpha = 0.35f),
                                ),
                            ),
                        )
                        .targetRing(highlightApp, RoundedCornerShape(6.dp)),
                )
                Text(
                    text = "导航中",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = appContentShiftX, y = appContentShiftY),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun SmallCapsule(
    modifier: Modifier,
    iconShift: Dp,
    highlightCapsule: Boolean = false,
    highlightIcon: Boolean = false,
) {
    Box(
        modifier = modifier
            .shadow(elevation = 8.dp, shape = CircleShape, clip = false)
            .clip(CircleShape)
            .background(PreviewIslandColor)
            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
            .targetRing(highlightCapsule, CircleShape),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp)
                .offset(x = iconShift)
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            PreviewIslandContent.copy(alpha = 0.85f),
                            PreviewIslandContent.copy(alpha = 0.38f),
                        ),
                    ),
                )
                .targetRing(highlightIcon, RoundedCornerShape(5.dp)),
        )
        Text(
            text = "小岛",
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 36.dp),
            color = Color.White.copy(alpha = 0.90f),
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun DualCapsule(
    modifier: Modifier,
    bigWidth: Dp,
    subWidth: Dp,
    gap: Dp,
    iconShift: Dp,
    artShift: Dp,
    waveShift: Dp,
    highlightSubCapsule: Boolean = false,
    highlightSubIcon: Boolean = false,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(bigWidth)
                .height(34.dp)
                .shadow(elevation = 10.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(PreviewIslandColor)
                .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 11.dp)
                    .offset(x = artShift)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                PreviewIslandContent.copy(alpha = 0.82f),
                                PreviewIslandContent.copy(alpha = 0.32f),
                            ),
                        ),
                    ),
            )
            EqualizerIcon(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 78.dp)
                    .offset(x = waveShift)
                    .width(24.dp)
                    .height(16.dp),
            )
            Text(
                text = "1:24",
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.width(gap))
        SmallCapsule(
            modifier = Modifier
                .width(subWidth)
                .height(34.dp),
            iconShift = iconShift,
            highlightCapsule = highlightSubCapsule,
            highlightIcon = highlightSubIcon,
        )
    }
}

@Composable
private fun ExpandedCardPreview(
    modifier: Modifier,
    highlight: Boolean = false,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(PreviewIslandColor)
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
            .targetRing(highlight, RoundedCornerShape(22.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                PreviewIslandContent.copy(alpha = 0.82f),
                                PreviewIslandContent.copy(alpha = 0.32f),
                            ),
                        ),
                    ),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "正在播放",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(PreviewIslandContent),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "展开卡",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun EqualizerIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val barWidth = 2.2.dp.toPx()
        val gap = 3.dp.toPx()
        val heights = listOf(0.38f, 0.82f, 0.58f, 1f)
        heights.forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction
            drawLine(
                color = PreviewIslandContent.copy(alpha = if (index == 1) 1f else 0.72f),
                start = Offset(barWidth / 2 + index * (barWidth + gap), size.height),
                end = Offset(barWidth / 2 + index * (barWidth + gap), size.height - barHeight),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun StatusIcons(modifier: Modifier = Modifier, color: Color) {
    Canvas(modifier = modifier.width(67.dp).height(14.dp)) {
        val white = color.copy(alpha = 0.86f)
        val barWidth = 2.2.dp.toPx()
        val barGap = 1.6.dp.toPx()
        val heights = listOf(0.35f, 0.55f, 0.75f, 1f)
        heights.forEachIndexed { index, fraction ->
            drawRoundRect(
                color = white,
                topLeft = Offset(index * (barWidth + barGap), size.height - size.height * fraction),
                size = Size(barWidth, size.height * fraction),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }

        val signalWidth = barWidth * heights.size + barGap * (heights.size - 1)
        val batteryWidth = 20.dp.toPx()
        val batteryHeight = 9.dp.toPx()
        val batteryX = size.width - batteryWidth
        val batteryY = (size.height - batteryHeight) / 2
        // Center the Wi-Fi icon in the free gap between signal bars and battery.
        val wifiX = (signalWidth + batteryX) / 2f
        // The arcs are centered on the dot, so the whole glyph is vertically
        // centered in the icon row.
        val wifiCenterY = size.height / 2f + 3.2.dp.toPx()
        drawCircle(
            color = white,
            radius = 1.2.dp.toPx(),
            center = Offset(wifiX, wifiCenterY),
        )
        listOf(4.5f, 7.5f).forEachIndexed { index, radius ->
            drawArc(
                color = white,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(
                    wifiX - radius.dp.toPx(),
                    wifiCenterY - radius.dp.toPx(),
                ),
                size = Size(radius.dp.toPx() * 2, radius.dp.toPx() * 2),
                style = Stroke(
                    width = 1.4.dp.toPx(),
                    cap = StrokeCap.Round,
                ),
                alpha = if (index == 0) 0.9f else 0.75f,
            )
        }

        drawRoundRect(
            color = white,
            topLeft = Offset(batteryX, batteryY),
            size = Size(batteryWidth, batteryHeight),
            cornerRadius = CornerRadius(2.5.dp.toPx()),
            style = Stroke(width = 1.2.dp.toPx()),
        )
        drawRoundRect(
            color = white,
            topLeft = Offset(batteryX + 2.dp.toPx(), batteryY + 2.dp.toPx()),
            size = Size(batteryWidth * 0.58f, batteryHeight - 4.dp.toPx()),
            cornerRadius = CornerRadius(1.2.dp.toPx()),
        )
        drawRoundRect(
            color = white.copy(alpha = 0.65f),
            topLeft = Offset(batteryX + batteryWidth + 0.8.dp.toPx(), batteryY + batteryHeight * 0.28f),
            size = Size(1.6.dp.toPx(), batteryHeight * 0.44f),
            cornerRadius = CornerRadius(0.8.dp.toPx()),
        )
    }
}

internal fun signed(value: Int): String = when {
    value > 0 -> "+$value"
    value < 0 -> value.toString()
    else -> "0"
}
