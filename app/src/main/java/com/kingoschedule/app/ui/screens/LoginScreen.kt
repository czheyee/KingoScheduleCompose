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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.model.ApiEndpointConfig
import com.kingoschedule.app.model.SchoolItem
import com.kingoschedule.app.ui.AppUiState
import com.kingoschedule.app.ui.components.ColorOsFlatCard
import com.kingoschedule.app.ui.components.DebugLogDialog
import com.kingoschedule.app.ui.components.LightFieldSurface
import com.kingoschedule.app.ui.components.couiSpringClickable
import com.kingoschedule.app.ui.theme.LocalColorOsTokens

/**
 * 1:1 还原定稿登录页（approved_login_screen.png），采用 ColorOS 系统蓝（#2D7EFC）：
 * 默认预置「河南林业职业学院」，支持内置真实教务网页登录导入（绕过旧喜鹊接口限制）与直接进入工作台。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    uiState: AppUiState,
    onFetchSchools: () -> Unit,
    onOpenWebPortal: () -> Unit,
    onEnterDirectLocal: () -> Unit,
    onLogin: (xxdm: String, schoolName: String, studentId: String, password: String) -> Unit,
    onUpdateEndpointConfig: (ApiEndpointConfig) -> Unit,
    onActivateDemo: () -> Unit
) {
    val tokens = LocalColorOsTokens.current
    var searchKeyword by remember { mutableStateOf("") }
    var selectedSchool by remember { mutableStateOf(uiState.schools.firstOrNull()) }
    var manualSchoolCode by remember { mutableStateOf(selectedSchool?.xxdm ?: "14481") }
    var studentId by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showSchoolSheet by remember { mutableStateOf(false) }
    var showProtocolDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.canvas)
            .statusBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // 顶部白色光场学校搜索胶囊
        LightFieldSurface(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .couiSpringClickable(onClick = { showSchoolSheet = true }, pressedScale = 0.98f),
            cornerRadius = 25.dp,
            elevation = 8.dp,
            useBackdropBlur = false
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "搜索学校",
                    tint = tokens.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = selectedSchool?.xxmc ?: "河南林业职业学院",
                    color = tokens.textPrimary,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(16.dp)
                        .background(tokens.divider)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Text(
                    text = "选择",
                    color = tokens.accentBlue,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(36.dp))

        Text(
            text = "登录教务系统",
            color = tokens.textPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "当前院校：${selectedSchool?.xxmc ?: "河南林业职业学院"} (${selectedSchool?.xxdm ?: manualSchoolCode})",
            color = tokens.textSecondary,
            fontSize = 14.sp
        )

        Spacer(modifier = Modifier.height(22.dp))

        // 主推真实方案：内置网页登录河南林业职业学院教务并自动解析导入课表/成绩/考试
        Button(
            onClick = onOpenWebPortal,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accentBlue,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "网页登录教务并导入课表",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // 纯白双行右对齐表单卡片（可选旧版青果直连）
        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "学号 / 账号",
                    color = tokens.textSecondary,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(12.dp))
                BasicTextField(
                    value = studentId,
                    onValueChange = { studentId = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = tokens.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.End
                    ),
                    cursorBrush = SolidColor(tokens.accentBlue),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterEnd) {
                            if (studentId.isEmpty()) {
                                Text("青果直连学号（可选）", color = tokens.textSecondary.copy(alpha = 0.6f), fontSize = 14.sp)
                            }
                            inner()
                        }
                    }
                )
            }
            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "教务密码",
                    color = tokens.textSecondary,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.width(12.dp))
                BasicTextField(
                    value = password,
                    onValueChange = { password = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = TextStyle(
                        color = tokens.textPrimary,
                        fontSize = 16.sp,
                        textAlign = TextAlign.End
                    ),
                    cursorBrush = SolidColor(tokens.accentBlue),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterEnd) {
                            if (password.isEmpty()) {
                                Text("请输入教务密码", color = tokens.textSecondary.copy(alpha = 0.6f), fontSize = 14.sp)
                            }
                            inner()
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 次级操作按钮：直连登录 / 直接进入使用慧生活 798
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(tokens.accentBlueSoftBg)
                    .couiSpringClickable(onClick = onEnterDirectLocal),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "先进入（用 798/手录）",
                    color = tokens.accentBlueSoftText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(tokens.card)
                    .couiSpringClickable(
                        onClick = {
                            if (!uiState.isLoading) {
                                val code = selectedSchool?.xxdm ?: manualSchoolCode
                                val name = selectedSchool?.xxmc ?: "河南林业职业学院"
                                onLogin(code, name, studentId, password)
                            }
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(
                        color = tokens.accentBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = "青果接口直连",
                        color = tokens.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 双浅灰辅助胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(tokens.pillInactiveBg)
                    .clickable { showProtocolDialog = true }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("教务网址配置", color = tokens.pillInactiveText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(tokens.pillInactiveBg)
                    .clickable(onClick = onActivateDemo)
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text("离线演示模式", color = tokens.pillInactiveText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(tokens.pillInactiveBg)
                    .clickable { showLogDialog = true }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text("日志", color = tokens.pillInactiveText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        uiState.errorMessage?.let { err ->
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = err,
                color = tokens.dangerRed,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }

    if (showLogDialog) {
        DebugLogDialog(onDismiss = { showLogDialog = false })
    }

    if (showSchoolSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSchoolSheet = false },
            containerColor = tokens.canvas
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("选择院校", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = tokens.textPrimary)
                    TextButton(onClick = onFetchSchools) {
                        Text("拉取青果列表", color = tokens.accentBlue)
                    }
                }
                OutlinedTextField(
                    value = searchKeyword,
                    onValueChange = { searchKeyword = it },
                    placeholder = { Text("输入学校名称、拼音或 5 位学校代码") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(12.dp))
                val filtered = remember(uiState.schools, searchKeyword) {
                    val q = searchKeyword.trim().lowercase()
                    if (q.isEmpty()) uiState.schools
                    else uiState.schools.filter {
                        it.xxmc.lowercase().contains(q) || it.xxdm.contains(q) || it.pinyin.lowercase().contains(q)
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (searchKeyword.trim().matches(Regex("^\\d{4,6}$"))) {
                        item {
                            ColorOsFlatCard(
                                modifier = Modifier.fillMaxWidth(),
                                cornerRadius = 18.dp,
                                contentPadding = PaddingValues(14.dp),
                                onClick = {
                                    manualSchoolCode = searchKeyword.trim()
                                    selectedSchool = SchoolItem(manualSchoolCode, "自定义学校 ($manualSchoolCode)")
                                    showSchoolSheet = false
                                }
                            ) {
                                Text("直接使用学校代码：${searchKeyword.trim()}", color = tokens.accentBlue, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    items(filtered, key = { it.xxdm }) { school ->
                        ColorOsFlatCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            contentPadding = PaddingValues(14.dp),
                            onClick = {
                                selectedSchool = school
                                manualSchoolCode = school.xxdm
                                if (school.serviceUrl.isNotBlank()) {
                                    onUpdateEndpointConfig(uiState.endpointConfig.copy(portalUrl = school.serviceUrl))
                                }
                                showSchoolSheet = false
                            }
                        ) {
                            Text(school.xxmc, color = tokens.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("代码 ${school.xxdm}", color = tokens.textSecondary, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showProtocolDialog) {
        var portalUrl by remember { mutableStateOf(uiState.endpointConfig.portalUrl) }
        var baseUrl by remember { mutableStateOf(uiState.endpointConfig.baseUrl) }
        var appVer by remember { mutableStateOf(uiState.endpointConfig.appVer) }
        var encodeKey by remember { mutableStateOf(uiState.endpointConfig.encodeKey) }
        AlertDialog(
            onDismissRequest = { showProtocolDialog = false },
            containerColor = tokens.card,
            title = { Text("教务入口与接口配置", color = tokens.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "可直接填写河南林业职业学院教务系统直达网址，点击「网页登录教务并导入」即可打开。",
                        color = tokens.textSecondary,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(value = portalUrl, onValueChange = { portalUrl = it }, label = { Text("教务网页地址") }, singleLine = true)
                    OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("青果接口基址") }, singleLine = true)
                    OutlinedTextField(value = appVer, onValueChange = { appVer = it }, label = { Text("appver") }, singleLine = true)
                    OutlinedTextField(value = encodeKey, onValueChange = { encodeKey = it }, label = { Text("encodeKey") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateEndpointConfig(
                        ApiEndpointConfig(
                            baseUrl = baseUrl.trim(),
                            appVer = appVer.trim(),
                            encodeKey = encodeKey.trim(),
                            portalUrl = portalUrl.trim().ifBlank { "https://www.hnfvc.edu.cn" }
                        )
                    )
                    showProtocolDialog = false
                }) {
                    Text("保存", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showProtocolDialog = false }) {
                    Text("取消", color = tokens.textSecondary)
                }
            }
        )
    }
}
