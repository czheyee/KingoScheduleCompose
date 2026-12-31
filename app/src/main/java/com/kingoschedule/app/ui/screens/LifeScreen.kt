package com.kingoschedule.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.model.WaterMode
import com.kingoschedule.app.ui.AppUiState
import com.kingoschedule.app.ui.components.ColorOsFlatCard
import com.kingoschedule.app.ui.components.DebugLogDialog
import com.kingoschedule.app.ui.components.LightFieldCircleButton
import com.kingoschedule.app.ui.components.LightFieldFilterPill
import com.kingoschedule.app.ui.components.LightFieldSurface
import com.kingoschedule.app.ui.components.SoftActionPill
import com.kingoschedule.app.ui.components.couiSpringClickable
import com.kingoschedule.app.ui.theme.LocalColorOsTokens

/**
 * 「生活」页（真实慧生活 798 校园直饮水客户端：短信/密码登录、真实余额与账单、CameraX 扫码、蓝牙扫描与远程启停）。
 */
@Composable
fun LifeScreen(
    uiState: AppUiState,
    onRefreshCaptcha: () -> Unit,
    onSendSmsCode: (phone: String, captcha: String) -> Unit,
    onLoginWithSms: (phone: String, smsCode: String) -> Unit,
    onLoginWithPassword: (phone: String, password: String) -> Unit,
    onRefreshIlife: () -> Unit,
    onLogoutIlife: () -> Unit,
    onLaunchQrScan: () -> Unit,
    onToggleBleScan: () -> Unit,
    onSelectWaterMode: (WaterMode) -> Unit,
    onSelectDefaultDevice: (String) -> Unit,
    onBindDevice: (name: String, code: String) -> Unit,
    onStartDispensing: () -> Unit,
    onStopDispensing: () -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val ilife = uiState.ilife
    val dispensing = uiState.dispensing
    val defaultDevice = ilife.devices.firstOrNull { it.isDefault } ?: ilife.devices.firstOrNull()
    var showBindDialog by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }

    // 未登录真实 798 且非演示数据时，自动拉取一次图形验证码
    LaunchedEffect(ilife.isLoggedIn) {
        if (!ilife.isLoggedIn && uiState.ilifeCaptchaBytes == null) {
            onRefreshCaptcha()
        }
    }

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
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
        ) {
            LightFieldCircleButton(
                icon = Icons.Outlined.BugReport,
                contentDescription = "查看调试日志",
                onClick = { showLogDialog = true }
            )
            LightFieldCircleButton(
                icon = Icons.Outlined.BluetoothSearching,
                contentDescription = "扫描附近蓝牙饮水机",
                onClick = onToggleBleScan
            )
            if (ilife.isLoggedIn) {
                LightFieldCircleButton(
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "刷新 798 数据",
                    onClick = onRefreshIlife
                )
            }
            LightFieldCircleButton(
                icon = Icons.Outlined.QrCodeScanner,
                contentDescription = "扫码绑定饮水机",
                onClick = onLaunchQrScan
            )
        }

        Text(
            text = "生活",
            color = tokens.textPrimary,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = when {
                ilife.isLoggedIn -> "✓ 慧生活 798 已直连 · ${ilife.userName.ifBlank { ilife.accountPhone }}" +
                    if (ilife.lastSyncTime.isNotBlank()) " · 同步于 ${ilife.lastSyncTime}" else ""
                ilife.accountPhone.isNotBlank() -> "演示数据 · 可在下方登录真实慧生活 798 账号"
                else -> "慧生活 798（i.ilife798.com）校园直饮水直连客户端"
            },
            color = tokens.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 未登录真实 798 时展示真实账号登录卡（支持短信验证码 + 图形验证码 / 密码双模式）
        if (!ilife.isLoggedIn) {
            Ilife798LoginCard(
                captchaBytes = uiState.ilifeCaptchaBytes,
                isLoading = uiState.ilifeLoading,
                onRefreshCaptcha = onRefreshCaptcha,
                onSendSmsCode = onSendSmsCode,
                onLoginWithSms = onLoginWithSms,
                onLoginWithPassword = onLoginWithPassword
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // 双列 Bento 卡：798 钱包余额 + 蓝牙扫描状态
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
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "¥ ${"%.2f".format(ilife.balanceYuan)}",
                            color = tokens.textPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("798 钱包余额", color = tokens.textSecondary, fontSize = 12.sp)
                    }
                    if (ilife.isLoggedIn) {
                        SoftActionPill(text = "刷新", onClick = onRefreshIlife)
                    }
                }
            }

            ColorOsFlatCard(
                modifier = Modifier.weight(1f),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(16.dp),
                onClick = onToggleBleScan
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = when {
                                uiState.bleScanning -> "扫描中…"
                                ilife.bluetoothReady -> "蓝牙就绪"
                                else -> "蓝牙未开"
                            },
                            color = tokens.textPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (uiState.nearbyBleDevices.isNotEmpty()) "发现 ${uiState.nearbyBleDevices.size} 台设备" else "点此扫描附近",
                            color = tokens.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(tokens.accentBlueSoftBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(tokens.accentBlue)
                        )
                    }
                }
            }
        }

        // 附近蓝牙设备列表（扫描到时显示）
        if (uiState.bleScanning || uiState.nearbyBleDevices.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            ColorOsFlatCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (uiState.bleScanning) "正在扫描附近蓝牙饮水机…" else "附近发现的蓝牙设备",
                        color = tokens.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (uiState.bleScanning) "停止" else "重新扫描",
                        color = tokens.accentBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(onClick = onToggleBleScan)
                    )
                }
                if (uiState.nearbyBleDevices.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    uiState.nearbyBleDevices.take(5).forEachIndexed { idx, ble ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ble.name, color = tokens.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("${ble.address} · 信号 ${ble.rssi} dBm", color = tokens.textSecondary, fontSize = 11.sp)
                            }
                            SoftActionPill(
                                text = "绑定",
                                onClick = { onBindDevice(ble.name, ble.address.replace(":", "")) }
                            )
                        }
                        if (idx < minOf(4, uiState.nearbyBleDevices.lastIndex)) {
                            HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        if (dispensing.active) {
            // 正在出水实时计费卡片
            ColorOsFlatCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(22.dp)
            ) {
                Text(dispensing.deviceName, color = tokens.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (dispensing.isLiveRemote) "真实云端出水 · 实时同步中" else "演示出水 · ${dispensing.mode.label}",
                    color = tokens.textSecondary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(22.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val sweep = ((dispensing.elapsedSeconds % 60) / 60f) * 360f
                    Canvas(modifier = Modifier.size(164.dp)) {
                        drawCircle(
                            color = tokens.accentBlueSoftBg,
                            style = Stroke(width = 12.dp.toPx())
                        )
                        drawArc(
                            color = tokens.accentBlue,
                            startAngle = -90f,
                            sweepAngle = maxOf(24f, sweep),
                            useCenter = false,
                            style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "¥ ${"%.2f".format(dispensing.estimatedCostYuan)}",
                            color = tokens.textPrimary,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "已出水 ${dispensing.elapsedSeconds} 秒",
                            color = tokens.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onStopDispensing,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.dangerRed, contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Text("立即结束出水并结算", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            // 当前常用饮水机主操作卡
            Text(
                text = "当前常用饮水机",
                color = tokens.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )

            ColorOsFlatCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = defaultDevice?.name ?: "尚未绑定饮水机",
                            color = tokens.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (defaultDevice != null) "编号 ${defaultDevice.deviceCode} · 状态${defaultDevice.statusText}"
                            else "点击右上角扫码按钮扫描机身二维码绑定",
                            color = tokens.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    if (defaultDevice != null) {
                        SoftActionPill(text = "默认设备", onClick = {})
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 内嵌白色光场胶囊水温切换条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(tokens.canvas)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    WaterMode.entries.forEach { mode ->
                        val isSel = mode == ilife.selectedMode
                        if (isSel) {
                            LightFieldSurface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .couiSpringClickable(onClick = { onSelectWaterMode(mode) }),
                                cornerRadius = 19.dp,
                                elevation = 4.dp,
                                useBackdropBlur = false
                            ) {
                                Text(
                                    text = mode.label,
                                    color = tokens.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(CircleShape)
                                    .clickable { onSelectWaterMode(mode) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    color = tokens.textSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onStartDispensing,
                        enabled = !uiState.ilifeLoading,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentBlue, contentColor = Color.White),
                        modifier = Modifier
                            .weight(1.6f)
                            .height(50.dp)
                    ) {
                        if (uiState.ilifeLoading) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Text("一键开启出水", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(CircleShape)
                            .background(tokens.pillInactiveBg)
                            .couiSpringClickable(onClick = onLaunchQrScan),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("扫码换机", color = tokens.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 已绑定设备与最近用水订单
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("常用设备与最近订单", color = tokens.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "手动绑定",
                    color = tokens.accentBlue,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { showBindDialog = true }
                )
                if (ilife.isLoggedIn) {
                    Text(
                        text = "退出 798",
                        color = tokens.dangerRed,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable(onClick = onLogoutIlife)
                    )
                }
            }
        }

        ColorOsFlatCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp)
        ) {
            if (ilife.devices.isEmpty() && ilife.recentOrders.isEmpty()) {
                Text(
                    text = "登录后将自动同步您的 798 常用饮水机与消费账单",
                    color = tokens.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            }
            ilife.devices.forEachIndexed { idx, dev ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dev.name, color = tokens.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text("设备号 ${dev.deviceCode} · ${dev.statusText}", color = tokens.textSecondary, fontSize = 12.sp)
                    }
                    SoftActionPill(
                        text = if (dev.isDefault) "使用中" else "切换",
                        onClick = { onSelectDefaultDevice(dev.id) },
                        containerColor = if (dev.isDefault) tokens.accentBlueSoftBg else tokens.pillInactiveBg,
                        contentColor = if (dev.isDefault) tokens.accentBlueSoftText else tokens.pillInactiveText
                    )
                }
                if (idx < ilife.devices.lastIndex || ilife.recentOrders.isNotEmpty()) {
                    HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
                }
            }

            ilife.recentOrders.forEachIndexed { idx, order ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${order.timeLabel} · ${order.deviceName}", color = tokens.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(order.detail, color = tokens.textSecondary, fontSize = 12.sp)
                    }
                    SoftActionPill(
                        text = "-¥${"%.2f".format(order.amountYuan)}",
                        onClick = {}
                    )
                }
                if (idx < ilife.recentOrders.lastIndex) {
                    HorizontalDivider(color = tokens.divider, thickness = 0.8.dp)
                }
            }
        }
    }

    if (showLogDialog) {
        DebugLogDialog(onDismiss = { showLogDialog = false })
    }

    if (showBindDialog) {
        var devName by remember { mutableStateOf("") }
        var devCode by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBindDialog = false },
            containerColor = tokens.card,
            title = { Text("手动绑定慧生活 798 饮水机", color = tokens.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("输入机身设备编号（did），或直接点击右上角相机扫码自动识别。", color = tokens.textSecondary, fontSize = 12.sp)
                    OutlinedTextField(value = devName, onValueChange = { devName = it }, label = { Text("位置备注（可选）") }, singleLine = true)
                    OutlinedTextField(value = devCode, onValueChange = { devCode = it }, label = { Text("机身编号 / did") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onBindDevice(devName, devCode)
                    showBindDialog = false
                }) {
                    Text("绑定", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBindDialog = false }) {
                    Text("取消", color = tokens.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun Ilife798LoginCard(
    captchaBytes: ByteArray?,
    isLoading: Boolean,
    onRefreshCaptcha: () -> Unit,
    onSendSmsCode: (phone: String, captcha: String) -> Unit,
    onLoginWithSms: (phone: String, smsCode: String) -> Unit,
    onLoginWithPassword: (phone: String, password: String) -> Unit
) {
    val tokens = LocalColorOsTokens.current
    var useSmsMode by remember { mutableStateOf(true) }
    var phone by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf("") }
    var smsCode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val captchaBitmap = remember(captchaBytes) {
        captchaBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }

    ColorOsFlatCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("登录慧生活 798", color = tokens.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LightFieldFilterPill(label = "短信登录", selected = useSmsMode, onClick = { useSmsMode = true })
                LightFieldFilterPill(label = "密码登录", selected = !useSmsMode, onClick = { useSmsMode = false })
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("慧生活 798 手机号") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (useSmsMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = captcha,
                    onValueChange = { captcha = it },
                    label = { Text("图形验证码") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .width(106.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(tokens.canvas)
                        .clickable(onClick = onRefreshCaptcha),
                    contentAlignment = Alignment.Center
                ) {
                    if (captchaBitmap != null) {
                        Image(
                            bitmap = captchaBitmap,
                            contentDescription = "点击刷新验证码",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("点击获取", color = tokens.accentBlue, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = smsCode,
                    onValueChange = { smsCode = it },
                    label = { Text("短信验证码") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                )
                SoftActionPill(
                    text = "获取短信",
                    onClick = { onSendSmsCode(phone, captcha) }
                )
            }
        } else {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("798 账号密码") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                if (useSmsMode) onLoginWithSms(phone, smsCode)
                else onLoginWithPassword(phone, password)
            },
            enabled = !isLoading,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = tokens.accentBlue, contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text("登录并同步我的饮水机", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
