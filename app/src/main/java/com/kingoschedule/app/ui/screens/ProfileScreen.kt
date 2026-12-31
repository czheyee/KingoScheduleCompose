package com.kingoschedule.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.SectionTime
import com.kingoschedule.app.ui.AppUiState
import com.kingoschedule.app.ui.components.ColorOsFlatCard
import com.kingoschedule.app.ui.components.DebugLogDialog
import com.kingoschedule.app.ui.components.LightFieldCircleButton
import com.kingoschedule.app.ui.components.LightFieldFilterPill
import com.kingoschedule.app.ui.components.SoftActionPill
import com.kingoschedule.app.ui.theme.LocalColorOsTokens

/**
 * 「我的」工具中心：支持网页教务重新导入、自定义作息时间表编辑器、系统日历导出、桌面小组件与 Android 16 流体云测试。
 */
@Composable
fun ProfileScreen(
    uiState: AppUiState,
    onOpenWebPortal: () -> Unit,
    onExportIcsShare: () -> Unit,
    onExportIcsSave: () -> Unit,
    onRefreshWidget: () -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onSendTestNotification: () -> Unit,
    onUpdateSemester: (termCode: String, startDateIso: String) -> Unit,
    onUpdateSectionTimes: (List<SectionTime>) -> Unit,
    onUpdateEndpoint: (ApiEndpointConfig) -> Unit,
    onSync: () -> Unit,
    onLogout: () -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val session = uiState.session
    var showSemesterDialog by remember { mutableStateOf(false) }
    var showSectionTimesDialog by remember { mutableStateOf(false) }
    var showEndpointDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }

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
                icon = Icons.Outlined.Language,
                contentDescription = "网页教务导入",
                onClick = onOpenWebPortal
            )
            Spacer(modifier = Modifier.width(10.dp))
            LightFieldCircleButton(
                icon = Icons.Outlined.Refresh,
                contentDescription = "刷新同步",
                onClick = onSync
            )
            Spacer(modifier = Modifier.width(10.dp))
            LightFieldCircleButton(
                icon = Icons.Outlined.Settings,
                contentDescription = "教务设置",
                onClick = { showEndpointDialog = true }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 顶部头像与学号信息行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(tokens.accentBlueSoftBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = session?.xm?.take(1) ?: "林",
                    color = tokens.accentBlue,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column {
                Text(
                    text = session?.xm ?: "林职同学",
                    color = tokens.textPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${session?.xxmc ?: "河南林业职业学院"} · ${session?.studentId.orEmpty()}",
                    color = tokens.textSecondary,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 3 列快捷功能卡片
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(vertical = 18.dp, horizontal = 10.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                ProfileQuickColumn(
                    title = "导出日历",
                    subtitle = "保存 .ics",
                    icon = Icons.Outlined.CalendarMonth,
                    iconBg = tokens.accentBlue,
                    onClick = onExportIcsSave,
                    modifier = Modifier.weight(1f)
                )
                ProfileQuickColumn(
                    title = "桌面小组件",
                    subtitle = "立即刷新",
                    icon = Icons.Outlined.Widgets,
                    iconBg = Color(0xFF5B6AF0),
                    onClick = onRefreshWidget,
                    modifier = Modifier.weight(1f)
                )
                ProfileQuickColumn(
                    title = "流体云测试",
                    subtitle = "实况胶囊",
                    icon = Icons.Outlined.NotificationsActive,
                    iconBg = Color(0xFFE67A2E),
                    onClick = onSendTestNotification,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 网页教务重新导入横幅卡
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("河南林业职业学院 · 教务网页导入", color = tokens.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("随时打开教务系统网页一键提取最新课表、成绩与考试安排", color = tokens.textSecondary, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.width(12.dp))
                SoftActionPill(text = "去导入", onClick = onOpenWebPortal)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 一键导入 OPPO 系统日历横幅卡
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("导入 OPPO 系统日历", color = tokens.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("按您的自定义作息时间生成标准 .ics 日历文件", color = tokens.textSecondary, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.width(12.dp))
                SoftActionPill(text = "立即导出", onClick = onExportIcsShare)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 提醒、自定义作息时间与学期配置分组卡
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("课前流体云实时提醒", color = tokens.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("提前 ${uiState.reminder.leadMinutes} 分钟在系统状态栏流体云推送教室", color = tokens.textSecondary, fontSize = 12.sp)
                }
                Switch(
                    checked = uiState.reminder.enabled,
                    onCheckedChange = onToggleReminder,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = tokens.accentBlue
                    )
                )
            }
            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
            SettingValueRow(
                label = "自定义作息时间表",
                value = "共 ${uiState.semester.sectionTimes.size} 节 (${uiState.semester.sectionTimes.firstOrNull()?.startTime ?: "08:00"} 起) >",
                onClick = { showSectionTimesDialog = true }
            )
            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
            SettingValueRow(
                label = "第一周起始日期",
                value = "${uiState.semester.termStartDateIso} (第${uiState.semester.computeCurrentWeek()}周) >",
                onClick = { showSemesterDialog = true }
            )
            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
            SettingValueRow(
                label = "当前学年学期编码",
                value = "${uiState.semester.termCode} >",
                onClick = { showSemesterDialog = true }
            )
            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
            SettingValueRow(
                label = "教务入口与接口参数",
                value = "配置 >",
                onClick = { showEndpointDialog = true }
            )
            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
            SettingValueRow(
                label = "实时调试日志 (Log)",
                value = "查看 / 复制 >",
                onClick = { showLogDialog = true }
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 退出登录卡片
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 22.dp,
            contentPadding = PaddingValues(vertical = 16.dp),
            onClick = onLogout
        ) {
            Text(
                text = "退出当前账号",
                color = tokens.dangerRed,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }

    if (showLogDialog) {
        DebugLogDialog(onDismiss = { showLogDialog = false })
    }

    if (showSectionTimesDialog) {
        SectionTimesEditorDialog(
            initialTimes = uiState.semester.sectionTimes,
            onDismiss = { showSectionTimesDialog = false },
            onSave = { updated ->
                onUpdateSectionTimes(updated)
                showSectionTimesDialog = false
            }
        )
    }

    if (showSemesterDialog) {
        var termCode by remember { mutableStateOf(uiState.semester.termCode) }
        var startDate by remember { mutableStateOf(uiState.semester.termStartDateIso) }
        AlertDialog(
            onDismissRequest = { showSemesterDialog = false },
            containerColor = tokens.card,
            title = { Text("学期与当前周次设置", color = tokens.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = termCode, onValueChange = { termCode = it }, label = { Text("学年学期编码 (如 2025-2026-1)") }, singleLine = true)
                    OutlinedTextField(value = startDate, onValueChange = { startDate = it }, label = { Text("第一周周一日期 (YYYY-MM-DD)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateSemester(termCode, startDate)
                    showSemesterDialog = false
                }) {
                    Text("保存", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSemesterDialog = false }) {
                    Text("取消", color = tokens.textSecondary)
                }
            }
        )
    }

    if (showEndpointDialog) {
        var portalUrl by remember { mutableStateOf(uiState.endpointConfig.portalUrl) }
        var baseUrl by remember { mutableStateOf(uiState.endpointConfig.baseUrl) }
        var appVer by remember { mutableStateOf(uiState.endpointConfig.appVer) }
        var encodeKey by remember { mutableStateOf(uiState.endpointConfig.encodeKey) }
        AlertDialog(
            onDismissRequest = { showEndpointDialog = false },
            containerColor = tokens.card,
            title = { Text("教务入口与接口参数", color = tokens.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = portalUrl, onValueChange = { portalUrl = it }, label = { Text("教务网页地址") }, singleLine = true)
                    OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("青果接口基址") }, singleLine = true)
                    OutlinedTextField(value = appVer, onValueChange = { appVer = it }, label = { Text("appver") }, singleLine = true)
                    OutlinedTextField(value = encodeKey, onValueChange = { encodeKey = it }, label = { Text("encodeKey") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateEndpoint(
                        ApiEndpointConfig(
                            baseUrl = baseUrl.trim(),
                            appVer = appVer.trim(),
                            encodeKey = encodeKey.trim(),
                            portalUrl = portalUrl.trim().ifBlank { "https://www.hnfvc.edu.cn" }
                        )
                    )
                    showEndpointDialog = false
                }) {
                    Text("保存", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndpointDialog = false }) {
                    Text("取消", color = tokens.textSecondary)
                }
            }
        )
    }
}

/**
 * 自定义作息时间表编辑器：支持切换每日总节次（8 / 10 / 12 节），并逐节修改上课与下课时间（HH:mm）。
 */
@Composable
private fun SectionTimesEditorDialog(
    initialTimes: List<SectionTime>,
    onDismiss: () -> Unit,
    onSave: (List<SectionTime>) -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val editable = remember { mutableStateListOf<SectionTime>().apply { addAll(initialTimes) } }

    fun resizeTo(targetCount: Int) {
        while (editable.size > targetCount) {
            editable.removeAt(editable.lastIndex)
        }
        while (editable.size < targetCount) {
            val idx = editable.size + 1
            editable.add(SectionTime(idx, "19:00", "19:45"))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        title = { Text("自定义作息时间表", color = tokens.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(8, 10, 12).forEach { count ->
                        LightFieldFilterPill(
                            label = "${count}节",
                            selected = editable.size == count,
                            onClick = { resizeTo(count) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(editable) { index, st ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "第${index + 1}节",
                                color = tokens.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.width(44.dp)
                            )
                            OutlinedTextField(
                                value = st.startTime,
                                onValueChange = { v -> editable[index] = st.copy(startTime = v) },
                                label = { Text("开始", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = st.endTime,
                                onValueChange = { v -> editable[index] = st.copy(endTime = v) },
                                label = { Text("结束", fontSize = 11.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(editable.toList()) }) {
                Text("保存作息", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = tokens.textSecondary)
            }
        }
    )
}

@Composable
private fun ProfileQuickColumn(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalColorOsTokens.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = tokens.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(2.dp))
        Text(subtitle, color = tokens.textSecondary, fontSize = 11.sp)
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SettingValueRow(label: String, value: String, onClick: () -> Unit) {
    val tokens = LocalColorOsTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = tokens.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(value, color = tokens.textSecondary, fontSize = 13.sp)
    }
}
