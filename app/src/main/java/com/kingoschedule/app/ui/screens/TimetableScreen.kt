package com.kingoschedule.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.ui.AppUiState
import com.kingoschedule.app.ui.components.ColorOsFlatCard
import com.kingoschedule.app.ui.components.LightFieldCircleButton
import com.kingoschedule.app.ui.components.LightFieldFilterPill
import com.kingoschedule.app.ui.components.SoftActionPill
import com.kingoschedule.app.ui.theme.LocalColorOsTokens
import com.kingoschedule.app.ui.theme.coursePalette
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    uiState: AppUiState,
    onSelectWeek: (Int) -> Unit,
    onSelectDay: (Int) -> Unit,
    onSetWeekView: (Boolean) -> Unit,
    onToggleShowNonCurrentWeek: () -> Unit,
    onSync: () -> Unit,
    onExportIcs: () -> Unit,
    onAddCourse: (String, String, String, Int, Int, Int, Int, Int) -> Unit,
    onDeleteCourse: (String) -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val currentWeek = remember(uiState.semester) { uiState.semester.computeCurrentWeek() }
    var menuExpanded by remember { mutableStateOf(false) }
    var selectedCourse by remember { mutableStateOf<CourseItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }

    val weekDays = listOf("一", "二", "三", "四", "五", "六", "日")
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

        // 顶部右侧白色光场圆形按钮（同步 + 悬浮菜单 ⋮）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LightFieldCircleButton(
                icon = Icons.Outlined.Refresh,
                contentDescription = "同步课表",
                onClick = onSync
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box {
                LightFieldCircleButton(
                    icon = Icons.Outlined.MoreVert,
                    contentDescription = "更多选项",
                    onClick = { menuExpanded = true }
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = tokens.glassBg,
                    shape = RoundedCornerShape(22.dp)
                ) {
                    DropdownMenuItem(
                        text = { Text(if (uiState.isWeekView) "切换日视图" else "切换周视图", color = tokens.textPrimary) },
                        onClick = {
                            onSetWeekView(!uiState.isWeekView)
                            menuExpanded = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("手动添加课程", color = tokens.textPrimary) },
                        onClick = {
                            showAddDialog = true
                            menuExpanded = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("导出 .ics 日历文件", color = tokens.textPrimary) },
                        onClick = {
                            onExportIcs()
                            menuExpanded = false
                        }
                    )
                    HorizontalDivider(color = tokens.divider)
                    DropdownMenuItem(
                        text = { Text("显示非本周课程", color = tokens.textPrimary) },
                        trailingIcon = {
                            if (uiState.showNonCurrentWeekCourses) {
                                Icon(Icons.Outlined.Check, contentDescription = null, tint = tokens.accentBlue)
                            }
                        },
                        onClick = {
                            onToggleShowNonCurrentWeek()
                            menuExpanded = false
                        }
                    )
                }
            }
        }

        // 左对齐大号标题（对标 ColorOS 17 便签）
        val titleText = if (uiState.isWeekView) "第 ${uiState.selectedWeek} 周" else "今日课表"
        val subText = buildString {
            append(if (uiState.selectedWeek == currentWeek) "本周 · " else "非本周 · ")
            append(uiState.session?.xxmc ?: "未登录")
            append(" · 学期 ${uiState.semester.termCode}")
        }
        Text(
            text = titleText,
            color = tokens.textPrimary,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subText,
            color = tokens.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 筛选胶囊行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LightFieldFilterPill(
                label = "周视图",
                selected = uiState.isWeekView,
                onClick = { onSetWeekView(true) }
            )
            LightFieldFilterPill(
                label = "日视图",
                selected = !uiState.isWeekView,
                onClick = { onSetWeekView(false) }
            )
            LightFieldFilterPill(
                label = "切换周次（第${uiState.selectedWeek}周）",
                selected = false,
                onClick = { showWeekPicker = true }
            )
            if (uiState.selectedWeek != currentWeek) {
                LightFieldFilterPill(
                    label = "回到本周",
                    selected = false,
                    onClick = { onSelectWeek(currentWeek) }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (uiState.isWeekView) {
            WeekGridCard(
                uiState = uiState,
                today = today,
                weekDays = weekDays,
                onCourseClick = { selectedCourse = it }
            )
        } else {
            DayTimelineContent(
                uiState = uiState,
                weekDays = weekDays,
                onSelectDay = onSelectDay,
                onCourseClick = { selectedCourse = it }
            )
        }
    }

    // 课程详情底部弹窗
    selectedCourse?.let { course ->
        ModalBottomSheet(
            onDismissRequest = { selectedCourse = null },
            containerColor = tokens.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(course.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
                Spacer(modifier = Modifier.height(12.dp))
                DetailRow("上课时间", "周${weekDays[(course.dayOfWeek - 1).coerceIn(0, 6)]} 第 ${course.startSection}-${course.endSection} 节")
                DetailRow("上课周次", course.formattedWeekRange())
                DetailRow("上课地点", course.location.ifBlank { "未填写" })
                DetailRow("任课教师", course.teacher.ifBlank { "未填写" })
                if (course.note.isNotBlank()) DetailRow("备注", course.note)
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = {
                        onDeleteCourse(course.id)
                        selectedCourse = null
                    }) {
                        Text("删除课程", color = tokens.dangerRed)
                    }
                    TextButton(onClick = { selectedCourse = null }) {
                        Text("关闭", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 周次选择弹窗
    if (showWeekPicker) {
        ModalBottomSheet(
            onDismissRequest = { showWeekPicker = false },
            containerColor = tokens.canvas
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text("选择周次", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
                Spacer(modifier = Modifier.height(14.dp))
                val rows = (1..uiState.semester.totalWeeks).chunked(5)
                rows.forEach { rowWeeks ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowWeeks.forEach { wk ->
                            val isSel = wk == uiState.selectedWeek
                            val isCur = wk == currentWeek
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            isSel -> tokens.accentBlue
                                            isCur -> tokens.accentBlueSoftBg
                                            else -> tokens.card
                                        }
                                    )
                                    .clickable {
                                        onSelectWeek(wk)
                                        showWeekPicker = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "第${wk}周",
                                    fontSize = 13.sp,
                                    fontWeight = if (isSel || isCur) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        isSel -> androidx.compose.ui.graphics.Color.White
                                        isCur -> tokens.accentBlueSoftText
                                        else -> tokens.textPrimary
                                    }
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    // 手动添加课程弹窗
    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var teacher by remember { mutableStateOf("") }
        var location by remember { mutableStateOf("") }
        var dayStr by remember { mutableStateOf(uiState.selectedDayOfWeek.toString()) }
        var startSec by remember { mutableStateOf("1") }
        var endSec by remember { mutableStateOf("2") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = tokens.card,
            title = { Text("添加课程", color = tokens.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("课程名称") }, singleLine = true)
                    OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("上课教室") }, singleLine = true)
                    OutlinedTextField(value = teacher, onValueChange = { teacher = it }, label = { Text("任课教师") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dayStr, onValueChange = { dayStr = it },
                            label = { Text("星期(1-7)") }, singleLine = true, modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = startSec, onValueChange = { startSec = it },
                            label = { Text("起始节") }, singleLine = true, modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endSec, onValueChange = { endSec = it },
                            label = { Text("结束节") }, singleLine = true, modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onAddCourse(
                        name, teacher, location,
                        dayStr.toIntOrNull() ?: 1,
                        startSec.toIntOrNull() ?: 1,
                        endSec.toIntOrNull() ?: 2,
                        1, 16
                    )
                    showAddDialog = false
                }) {
                    Text("添加", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("取消", color = tokens.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun WeekGridCard(
    uiState: AppUiState,
    today: LocalDate,
    weekDays: List<String>,
    onCourseClick: (CourseItem) -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val palette = remember(tokens.isDark) { coursePalette(tokens.isDark) }
    val slotHeight = 56.dp
    val maxPeriods = 10
    val visibleCourses = remember(uiState.courses, uiState.selectedWeek, uiState.showNonCurrentWeekCourses) {
        if (uiState.showNonCurrentWeekCourses) uiState.courses
        else uiState.courses.filter { it.isScheduledInWeek(uiState.selectedWeek) }
    }

    ColorOsFlatCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 14.dp)
    ) {
        // 星期与日期表头
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val monday = uiState.semester.dateFor(uiState.selectedWeek, 1)
            Text(
                text = "${monday.monthValue}月",
                color = tokens.textSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(34.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            for (day in 1..7) {
                val date = uiState.semester.dateFor(uiState.selectedWeek, day)
                val isToday = date == today
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isToday) tokens.accentBlueSoftBg else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = weekDays[day - 1],
                        color = if (isToday) tokens.accentBlue else tokens.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = date.format(DateTimeFormatter.ofPattern("dd")),
                        color = if (isToday) tokens.accentBlue else tokens.textSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 节次 + 7列网格主体
        Row(modifier = Modifier.fillMaxWidth()) {
            // 左侧节次时间轴
            Column(modifier = Modifier.width(34.dp)) {
                val times = uiState.semester.sectionTimes
                for (p in 1..maxPeriods) {
                    val t = times.getOrNull(p - 1)?.startTime.orEmpty()
                    Column(
                        modifier = Modifier
                            .height(slotHeight)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("$p", color = tokens.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(t, color = tokens.textSecondary, fontSize = 9.sp)
                    }
                }
            }

            // 7 天课程列
            for (day in 1..7) {
                val dayCourses = visibleCourses.filter { it.dayOfWeek == day }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(slotHeight * maxPeriods)
                ) {
                    // 极细横向分割线
                    for (p in 0 until maxPeriods) {
                        HorizontalDivider(
                            color = tokens.divider.copy(alpha = 0.7f),
                            thickness = 0.6.dp,
                            modifier = Modifier.offset(y = slotHeight * p)
                        )
                    }
                    dayCourses.forEach { course ->
                        val startIdx = (course.startSection - 1).coerceIn(0, maxPeriods - 1)
                        val span = (course.endSection - course.startSection + 1).coerceAtLeast(1)
                        val inWeek = course.isScheduledInWeek(uiState.selectedWeek)
                        val blockColors = palette[course.colorIndex % palette.size]
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = slotHeight * startIdx)
                                .height(slotHeight * span)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (inWeek) blockColors.container else tokens.pillInactiveBg.copy(alpha = 0.6f)
                                )
                                .clickable { onCourseClick(course) }
                                .padding(horizontal = 4.dp, vertical = 5.dp)
                        ) {
                            Column {
                                Text(
                                    text = course.name,
                                    color = if (inWeek) blockColors.content else tokens.textSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (course.location.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "@${course.location}",
                                        color = (if (inWeek) blockColors.content else tokens.textSecondary).copy(alpha = 0.85f),
                                        fontSize = 9.sp,
                                        lineHeight = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayTimelineContent(
    uiState: AppUiState,
    weekDays: List<String>,
    onSelectDay: (Int) -> Unit,
    onCourseClick: (CourseItem) -> Unit
) {
    val tokens = LocalColorOsTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (d in 1..7) {
            LightFieldFilterPill(
                label = "周${weekDays[d - 1]}",
                selected = uiState.selectedDayOfWeek == d,
                onClick = { onSelectDay(d) }
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    val dayCourses = remember(uiState.courses, uiState.selectedWeek, uiState.selectedDayOfWeek) {
        uiState.courses
            .filter { it.dayOfWeek == uiState.selectedDayOfWeek && it.isScheduledInWeek(uiState.selectedWeek) }
            .sortedBy { it.startSection }
    }

    if (dayCourses.isEmpty()) {
        ColorOsFlatCard(modifier = Modifier.fillMaxWidth()) {
            Text("当天无排课", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = tokens.textPrimary)
            Spacer(modifier = Modifier.height(4.dp))
            Text("好好休息，或点击右上角 ⋮ 手动添加日程。", fontSize = 13.sp, color = tokens.textSecondary)
        }
        return
    }

    val groups = listOf(
        "上午" to dayCourses.filter { it.startSection <= 4 },
        "下午" to dayCourses.filter { it.startSection in 5..8 },
        "晚上" to dayCourses.filter { it.startSection >= 9 }
    ).filter { it.second.isNotEmpty() }

    groups.forEach { (periodLabel, items) ->
        Text(
            text = periodLabel,
            color = tokens.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
        ) {
            items.forEachIndexed { idx, course ->
                val startClock = uiState.semester.sectionTimes.getOrNull(course.startSection - 1)?.startTime ?: ""
                val endClock = uiState.semester.sectionTimes.getOrNull(course.endSection - 1)?.endTime ?: ""
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCourseClick(course) }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(course.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "$startClock-$endClock (第${course.startSection}-${course.endSection}节) · ${course.location} · ${course.teacher}",
                            fontSize = 13.sp,
                            color = tokens.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    SoftActionPill(
                        text = "第${course.startSection}-${course.endSection}节",
                        onClick = { onCourseClick(course) }
                    )
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val tokens = LocalColorOsTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = tokens.textSecondary, fontSize = 14.sp)
        Text(value, color = tokens.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}
