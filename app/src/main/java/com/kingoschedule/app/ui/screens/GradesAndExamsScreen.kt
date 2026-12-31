package com.kingoschedule.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.ui.AppUiState
import com.kingoschedule.app.ui.components.ColorOsFlatCard
import com.kingoschedule.app.ui.components.LightFieldCircleButton
import com.kingoschedule.app.ui.components.LightFieldFilterPill
import com.kingoschedule.app.ui.components.SoftActionPill
import com.kingoschedule.app.ui.theme.LocalColorOsTokens
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 合并「考试安排」与「学业成绩」于同一页（对标 ColorOS 17「小布记忆」合集 Bento 卡片 + ColorOS 系统蓝）。
 */
@Composable
fun GradesAndExamsScreen(
    uiState: AppUiState,
    onToggleEffective: (Boolean) -> Unit,
    onRefresh: () -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val totalCredits = remember(uiState.grades) { uiState.grades.sumOf { it.credit } }
    val avgGpa = remember(uiState.grades) {
        if (totalCredits > 0.0) uiState.grades.sumOf { it.gpa * it.credit } / totalCredits
        else uiState.grades.map { it.gpa }.average().takeIf { !it.isNaN() } ?: 0.0
    }
    val avgScore = remember(uiState.grades) {
        val scored = uiState.grades.mapNotNull { g -> g.numericScore?.let { it to maxOf(g.credit, 1.0) } }
        val wSum = scored.sumOf { it.second }
        if (wSum > 0.0) scored.sumOf { it.first * it.second } / wSum else 0.0
    }
    val today = remember { LocalDate.now() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.canvas)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 112.dp)
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            LightFieldCircleButton(
                icon = Icons.Outlined.Refresh,
                contentDescription = "刷新成绩与考试",
                onClick = onRefresh
            )
        }

        Text(
            text = "学业与考试",
            color = tokens.textPrimary,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "学期 ${uiState.semester.termCode} · ${if (uiState.effectiveGradesOnly) "有效成绩" else "原始成绩"}",
            color = tokens.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LightFieldFilterPill(
                label = "有效成绩",
                selected = uiState.effectiveGradesOnly,
                onClick = { onToggleEffective(true) }
            )
            LightFieldFilterPill(
                label = "原始成绩",
                selected = !uiState.effectiveGradesOnly,
                onClick = { onToggleEffective(false) }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 双列 Bento 概览卡（对标小布记忆合集卡）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ColorOsFlatCard(
                modifier = Modifier.weight(1f),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "%.2f".format(avgGpa),
                            color = tokens.textPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("平均学分绩点", color = tokens.textSecondary, fontSize = 12.sp)
                    }
                    // ColorOS 蓝色迷你柱状图
                    Canvas(modifier = Modifier.size(width = 42.dp, height = 34.dp)) {
                        val bars = listOf(0.45f, 0.72f, 0.96f, 0.62f, 0.84f)
                        val bw = size.width / (bars.size * 1.7f)
                        val gap = bw * 0.7f
                        bars.forEachIndexed { idx, frac ->
                            val bh = size.height * frac
                            drawRoundRect(
                                color = if (idx == 2) tokens.accentBlue else tokens.accentBlueSoftBg,
                                topLeft = Offset(idx * (bw + gap), size.height - bh),
                                size = Size(bw, bh),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }
                }
            }

            ColorOsFlatCard(
                modifier = Modifier.weight(1f),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "%.1f".format(avgScore),
                            color = tokens.textPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "加权均分 · ${"%.1f".format(totalCredits)}学分",
                            color = tokens.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.TrendingUp,
                        contentDescription = null,
                        tint = tokens.accentBlue,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 近期考试板块
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("近期考试", color = tokens.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("共 ${uiState.exams.size} 场", color = tokens.textSecondary, fontSize = 13.sp)
        }

        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
        ) {
            if (uiState.exams.isEmpty()) {
                Text(
                    "暂无已公布的考试安排",
                    color = tokens.textSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                uiState.exams.forEachIndexed { idx, exam ->
                    val daysLeft = runCatching {
                        ChronoUnit.DAYS.between(today, LocalDate.parse(exam.date)).toInt()
                    }.getOrNull()
                    val badgeText = when {
                        daysLeft == null -> exam.examType
                        daysLeft > 0 -> "${daysLeft}天后"
                        daysLeft == 0 -> "今天考试"
                        else -> "已结束"
                    }
                    val badgeBg = if (daysLeft != null && daysLeft >= 0) tokens.accentWarmBg else tokens.pillInactiveBg
                    val badgeFg = if (daysLeft != null && daysLeft >= 0) tokens.accentWarmText else tokens.pillInactiveText

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(exam.courseName, color = tokens.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${exam.date} ${exam.timeRange} · ${exam.location}" +
                                    if (exam.seatNumber.isNotBlank()) " · 座位 ${exam.seatNumber}" else "",
                                color = tokens.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        SoftActionPill(
                            text = badgeText,
                            onClick = {},
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    if (idx < uiState.exams.lastIndex) {
                        HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 本学期成绩板块
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("本学期成绩", color = tokens.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("共 ${uiState.grades.size} 门", color = tokens.textSecondary, fontSize = 13.sp)
        }

        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
        ) {
            if (uiState.grades.isEmpty()) {
                Text(
                    "暂无成绩记录，请点击右上角同步按钮刷新",
                    color = tokens.textSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                uiState.grades.forEachIndexed { idx, grade ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(grade.courseName, color = tokens.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${grade.category.ifBlank { "课程" }} · ${grade.credit} 学分 · 绩点 ${"%.1f".format(grade.gpa)}",
                                color = tokens.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        SoftActionPill(
                            text = "${grade.score} 分",
                            onClick = {},
                            containerColor = tokens.accentBlueSoftBg,
                            contentColor = tokens.accentBlueSoftText
                        )
                    }
                    if (idx < uiState.grades.lastIndex) {
                        HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
                    }
                }
            }
        }
    }
}
