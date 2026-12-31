package com.kingoschedule.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.ui.theme.LocalColorOsTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** 全局 HazeState，供悬浮底栏与悬浮按钮穿透模糊下层实时滚动内容。 */
val LocalHazeState = compositionLocalOf<HazeState?> { null }

enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TIMETABLE("课表", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    GRADES("成绩", Icons.Filled.School, Icons.Outlined.School),
    LIFE("生活", Icons.Filled.WaterDrop, Icons.Outlined.WaterDrop),
    PROFILE("我的", Icons.Filled.Person, Icons.Outlined.Person)
}

/**
 * COUI 17 物理弹簧按压动效修饰符（对应 COUIPopupTouchMotionAnimator / SpringProgressUnit）。
 */
@Composable
fun Modifier.couiSpringClickable(
    onClick: () -> Unit,
    pressedScale: Float = 0.95f
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 460f),
        label = "coui_spring_scale"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * ColorOS 17 纯平内容卡片（#FFFFFF / #19191B，连续曲率 24.dp 圆角，无边框无阴影）。
 */
@Composable
fun ColorOsFlatCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val shape = RoundedCornerShape(cornerRadius)
    val clickMod = if (onClick != null) {
        Modifier.couiSpringClickable(onClick = onClick, pressedScale = 0.98f)
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .then(clickMod)
            .clip(shape)
            .background(tokens.card)
            .padding(contentPadding),
        content = content
    )
}

/**
 * ColorOS 17 真正「白色光场」悬浮毛玻璃容器：
 * 1. Haze RenderEffect 实时穿透背景高斯模糊（24.dp）
 * 2. 乳白/烟熏半透明叠色
 * 3. Android 13+ AGSL RuntimeShader SDF 双端对角纯白光场折射描边
 * 4. 柔和中性灰弥散阴影
 */
@Composable
fun LightFieldSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    elevation: Dp = 10.dp,
    useBackdropBlur: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val hazeState = LocalHazeState.current
    val shape = RoundedCornerShape(cornerRadius)

    val blurMod = if (useBackdropBlur && hazeState != null) {
        val hazeStyle = HazeStyle(
            backgroundColor = tokens.canvas,
            tint = HazeTint(
                if (tokens.isDark) Color(0xBD1E1E22) else Color(0xCCFFFFFF)
            ),
            blurRadius = 24.dp,
            noiseFactor = 0.02f
        )
        Modifier.hazeEffect(state = hazeState, style = hazeStyle)
    } else {
        Modifier.background(tokens.glassBg)
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (tokens.isDark) 0.48f else 0.09f),
                spotColor = Color.Black.copy(alpha = if (tokens.isDark) 0.52f else 0.11f)
            )
            .clip(shape)
            .then(blurMod)
            .colorOsWhiteLightFieldRim(cornerRadius = cornerRadius, isDark = tokens.isDark),
        content = content
    )
}

/**
 * 右上角白色光场圆形功能按钮（对标真机 🔍 / ↻ / ⋮，带弹簧按压缩放与 AGSL 光场边）。
 */
@Composable
fun LightFieldCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalColorOsTokens.current
    LightFieldSurface(
        modifier = modifier
            .couiSpringClickable(onClick = onClick, pressedScale = 0.90f)
            .size(42.dp),
        cornerRadius = 21.dp,
        elevation = 8.dp
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tokens.textPrimary,
            modifier = Modifier
                .size(20.dp)
                .align(Alignment.Center)
        )
    }
}

/**
 * 筛选胶囊（选中态使用白色光场悬浮胶囊 + AGSL 折射边，未选中态使用平铺浅灰胶囊）。
 */
@Composable
fun LightFieldFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalColorOsTokens.current
    if (selected) {
        LightFieldSurface(
            modifier = modifier
                .couiSpringClickable(onClick = onClick, pressedScale = 0.94f)
                .height(36.dp),
            cornerRadius = 18.dp,
            elevation = 6.dp,
            useBackdropBlur = false
        ) {
            Text(
                text = label,
                color = tokens.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp)
            )
        }
    } else {
        Box(
            modifier = modifier
                .couiSpringClickable(onClick = onClick, pressedScale = 0.95f)
                .height(36.dp)
                .clip(CircleShape)
                .background(tokens.pillInactiveBg)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = tokens.pillInactiveText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * ColorOS 17 扁平浅色语义胶囊按钮（ColorOS 浅冰蓝 / 浅暖橙 / 浅灰）。
 */
@Composable
fun SoftActionPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = LocalColorOsTokens.current.accentBlueSoftBg,
    contentColor: Color = LocalColorOsTokens.current.accentBlueSoftText
) {
    Box(
        modifier = modifier
            .couiSpringClickable(onClick = onClick, pressedScale = 0.93f)
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/**
 * 4 栏白色光场实时毛玻璃底部悬浮胶囊导航栏（课表 | 成绩 | 生活 | 我的）：
 * 穿透模糊下方滚动内容 + AGSL SDF 白色光场折射描边 + 弹簧图标切换缩放。
 */
@Composable
fun ColorOsFloatingDock(
    selectedTab: AppTab,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalColorOsTokens.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        LightFieldSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            cornerRadius = 32.dp,
            elevation = 14.dp,
            useBackdropBlur = true
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    val iconScale by animateFloatAsState(
                        targetValue = if (isSelected) 1.08f else 0.96f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 480f),
                        label = "dock_tab_scale"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .couiSpringClickable(onClick = { onSelectTab(tab) }, pressedScale = 0.90f)
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = if (isSelected) tokens.dockActiveIcon else tokens.dockInactiveIcon,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) tokens.dockActiveIcon else tokens.dockInactiveIcon
                        )
                    }
                }
            }
        }
    }
}

/**
 * 顶部 ColorOS 17 流体云实时状态胶囊（深黑渐透毛玻璃 + AGSL 纯白对角光场边）。
 */
@Composable
fun FluidCloudLiveBanner(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    actionColor: Color,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(30.dp)
    val bgBrush = remember {
        Brush.verticalGradient(
            colors = listOf(Color(0xF60B0C0E), Color(0xDF222428))
        )
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f))
            .clip(shape)
            .background(bgBrush)
            .colorOsWhiteLightFieldRim(cornerRadius = 30.dp, isDark = true),
        color = Color.Transparent,
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    color = Color(0xFFB4B6BC),
                    fontSize = 12.sp
                )
            }
            Box(
                modifier = Modifier
                    .couiSpringClickable(onClick = onActionClick, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .background(actionColor)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
