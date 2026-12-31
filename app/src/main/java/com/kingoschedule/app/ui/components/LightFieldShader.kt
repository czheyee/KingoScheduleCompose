package com.kingoschedule.app.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 复刻自 ColorOS 17「小布记忆」COUI 白色光场 AGSL 着色器原理：
 * 使用圆角矩形有向距离场（RBox SDF）在左上（Near）与右下（Far）生成向内柔光渗透的双端纯白光场折射边，
 * 在 Android 13+（API 33+）上由 GPU RuntimeShader 实时渲染，低版本自动降级为双层对角渐变描边。
 */
private const val COLOROS17_WHITE_LIGHTFIELD_AGSL = """
uniform float2 u_size;
uniform float u_corner;
uniform float u_nearWidth;
uniform float u_farWidth;
uniform float u_nearAlpha;
uniform float u_farAlpha;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    float2 halfSize = u_size * 0.5;
    float2 p = fragCoord - halfSize;
    float r = min(u_corner, min(halfSize.x, halfSize.y));
    float sdf = sdRoundBox(p, halfSize, r);

    // 仅在图形内部靠近边缘区域绘制向内渗透的光场（sdf <= 0）
    if (sdf > 0.0) return half4(0.0);

    float2 n = normalize(p + float2(0.0001, 0.0001));
    // 左上角方向 (-0.707, -0.707) 为 Near 光源，右下角 (0.707, 0.707) 为 Far 反射光
    float diag = dot(n, normalize(float2(-1.0, -1.0)));
    float nearSide = smoothstep(-0.25, 0.85, diag);
    float farSide  = smoothstep(-0.25, 0.85, -diag);

    // 向中心衰减（模拟 ColorOS 17 nearLineFadeTowardsCenter）
    float nearBand = (1.0 - smoothstep(0.0, u_nearWidth, -sdf)) * u_nearAlpha * nearSide;
    float farBand  = (1.0 - smoothstep(0.0, u_farWidth, -sdf))  * u_farAlpha  * farSide;

    // 极细 1.5px 全周物理玻璃高光底边
    float baseRim = (1.0 - smoothstep(0.0, 2.2, -sdf)) * (u_farAlpha * 0.42);

    float a = clamp(nearBand + farBand + baseRim, 0.0, 1.0);
    return half4(a, a, a, a);
}
"""

/**
 * 为任意悬浮胶囊/圆形按钮/菜单叠加 ColorOS 17 白色光场 AGSL 折射高光边。
 */
fun Modifier.colorOsWhiteLightFieldRim(
    cornerRadius: Dp,
    isDark: Boolean
): Modifier = composed {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(COLOROS17_WHITE_LIGHTFIELD_AGSL) }
        drawWithCache {
            val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
            shader.setFloatUniform("u_size", size.width, size.height)
            shader.setFloatUniform("u_corner", radiusPx)
            shader.setFloatUniform("u_nearWidth", if (isDark) 5.5f else 6.5f)
            shader.setFloatUniform("u_farWidth", if (isDark) 4.2f else 5.0f)
            shader.setFloatUniform("u_nearAlpha", if (isDark) 0.46f else 0.96f)
            shader.setFloatUniform("u_farAlpha", if (isDark) 0.30f else 0.82f)
            val brush = ShaderBrush(shader)
            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    brush = brush,
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        }
    } else {
        drawWithCache {
            val radiusPx = cornerRadius.toPx().coerceAtMost(minOf(size.width, size.height) / 2f)
            val rimBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = if (isDark) 0.44f else 0.96f),
                    0.5f to Color.White.copy(alpha = if (isDark) 0.08f else 0.35f),
                    1.0f to Color.White.copy(alpha = if (isDark) 0.30f else 0.84f)
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            )
            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
        }
    }
}
