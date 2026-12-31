package com.kingoschedule.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kingoschedule.app.device.QrScanActivity
import com.kingoschedule.app.export.IcsExporter
import com.kingoschedule.app.ui.MainViewModel
import com.kingoschedule.app.ui.components.AppTab
import com.kingoschedule.app.ui.components.ColorOsFloatingDock
import com.kingoschedule.app.ui.components.FluidCloudLiveBanner
import com.kingoschedule.app.ui.components.LocalHazeState
import com.kingoschedule.app.ui.screens.GradesAndExamsScreen
import com.kingoschedule.app.ui.screens.LifeScreen
import com.kingoschedule.app.ui.screens.LoginScreen
import com.kingoschedule.app.ui.screens.ProfileScreen
import com.kingoschedule.app.ui.screens.TimetableScreen
import com.kingoschedule.app.ui.screens.WebPortalImportScreen
import com.kingoschedule.app.ui.theme.KingoColorOsTheme
import com.kingoschedule.app.ui.theme.LocalColorOsTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KingoColorOsTheme {
                KingoScheduleRoot()
            }
        }
    }
}

@Composable
private fun KingoScheduleRoot(vm: MainViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsState()
    val context = LocalContext.current
    val tokens = LocalColorOsTokens.current
    val snackbarHostState = remember { SnackbarHostState() }
    val hazeState = remember { HazeState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.toggleReminder(true)
        else Toast.makeText(context, "需要通知权限才能在状态栏流体云推送上课提醒", Toast.LENGTH_SHORT).show()
    }

    val qrScanLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val qrText = result.data?.getStringExtra(QrScanActivity.EXTRA_QR_RESULT).orEmpty()
            if (qrText.isNotBlank()) {
                vm.bindDeviceFromQr(qrText)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            qrScanLauncher.launch(Intent(context, QrScanActivity::class.java))
        } else {
            Toast.makeText(context, "需要相机权限才能扫描饮水机二维码", Toast.LENGTH_SHORT).show()
        }
    }

    val blePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.all { it }) {
            vm.startBleScan()
        } else {
            Toast.makeText(context, "需要附近设备蓝牙权限才能扫描饮水机", Toast.LENGTH_SHORT).show()
        }
    }

    val saveIcsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val icsContent = IcsExporter.generateIcs(
                    courses = uiState.courses,
                    semester = uiState.semester,
                    leadMinutes = uiState.reminder.leadMinutes
                )
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(icsContent.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                Toast.makeText(context, "已导出 .ics 日历文件", Toast.LENGTH_SHORT).show()
            }.onFailure { e ->
                Toast.makeText(context, "导出失败：${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(uiState.statusMessage, uiState.errorMessage) {
        val msg = uiState.errorMessage ?: uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearMessages()
    }

    val exportAndShareIcs: () -> Unit = {
        runCatching {
            val ics = IcsExporter.generateIcs(
                courses = uiState.courses,
                semester = uiState.semester,
                leadMinutes = uiState.reminder.leadMinutes
            )
            IcsExporter.shareIcsFile(context, ics, "kingo_schedule_${uiState.semester.termCode}.ics")
        }.onFailure { e ->
            Toast.makeText(context, "分享日历失败：${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val launchQrScanWithPermission: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            qrScanLauncher.launch(Intent(context, QrScanActivity::class.java))
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val toggleBleScanWithPermission: () -> Unit = {
        if (uiState.bleScanning) {
            vm.stopBleScan()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val scanOk = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
            val connOk = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            if (scanOk && connOk) {
                vm.startBleScan()
            } else {
                blePermissionLauncher.launch(
                    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                )
            }
        } else {
            vm.startBleScan()
        }
    }

    // 网页教务登录与智能导入全屏覆盖层（河南林业职业学院）
    if (uiState.showWebPortal) {
        WebPortalImportScreen(
            initialUrl = uiState.endpointConfig.portalUrl,
            schoolName = uiState.session?.xxmc ?: "河南林业职业学院",
            onClose = vm::closeWebPortal,
            onSavePortalUrl = vm::savePortalUrl,
            onExtractCoursesJson = vm::importCoursesFromWebJson,
            onExtractGradesJson = vm::importGradesFromWebJson,
            onExtractExamsJson = vm::importExamsFromWebJson
        )
        return
    }

    if (uiState.session == null) {
        LoginScreen(
            uiState = uiState,
            onFetchSchools = vm::fetchSchoolsFromServer,
            onOpenWebPortal = vm::openWebPortal,
            onEnterDirectLocal = vm::enterDirectLocalMode,
            onLogin = vm::login,
            onUpdateEndpointConfig = vm::updateEndpointConfig,
            onActivateDemo = vm::activateDemoMode
        )
        return
    }

    CompositionLocalProvider(LocalHazeState provides hazeState) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 绑定 Haze 背景采样源，使底部白色光场胶囊导航栏实时高斯模糊下层滚动内容
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState)
            ) {
                when (uiState.selectedTab) {
                    AppTab.TIMETABLE -> TimetableScreen(
                        uiState = uiState,
                        onSelectWeek = vm::selectWeek,
                        onSelectDay = vm::selectDay,
                        onSetWeekView = vm::setWeekView,
                        onToggleShowNonCurrentWeek = vm::toggleShowNonCurrentWeek,
                        onSync = vm::syncAcademicData,
                        onExportIcs = exportAndShareIcs,
                        onAddCourse = vm::addManualCourse,
                        onDeleteCourse = vm::deleteCourse
                    )
                    AppTab.GRADES -> GradesAndExamsScreen(
                        uiState = uiState,
                        onToggleEffective = vm::toggleEffectiveGrades,
                        onRefresh = vm::syncAcademicData
                    )
                    AppTab.LIFE -> LifeScreen(
                        uiState = uiState,
                        onRefreshCaptcha = vm::refreshIlifeCaptcha,
                        onSendSmsCode = vm::sendIlifeSmsCode,
                        onLoginWithSms = vm::loginIlifeWithSms,
                        onLoginWithPassword = vm::loginIlifeWithPassword,
                        onRefreshIlife = { vm.refreshIlifeData(silent = false) },
                        onLogoutIlife = { vm.logoutIlife() },
                        onLaunchQrScan = launchQrScanWithPermission,
                        onToggleBleScan = toggleBleScanWithPermission,
                        onSelectWaterMode = vm::selectWaterMode,
                        onSelectDefaultDevice = vm::selectDefaultDevice,
                        onBindDevice = vm::bindNewWaterDevice,
                        onStartDispensing = vm::startDispensing,
                        onStopDispensing = vm::stopDispensing
                    )
                    AppTab.PROFILE -> ProfileScreen(
                        uiState = uiState,
                        onOpenWebPortal = vm::openWebPortal,
                        onExportIcsShare = exportAndShareIcs,
                        onExportIcsSave = { saveIcsLauncher.launch("kingo_schedule_${uiState.semester.termCode}.ics") },
                        onRefreshWidget = {
                            vm.refreshHomeWidget()
                            Toast.makeText(context, "已刷新桌面小组件", Toast.LENGTH_SHORT).show()
                        },
                        onToggleReminder = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.toggleReminder(enabled)
                            }
                        },
                        onSendTestNotification = vm::sendTestClassNotification,
                        onUpdateSemester = vm::updateSemesterConfig,
                        onUpdateSectionTimes = vm::updateSectionTimes,
                        onUpdateEndpoint = vm::updateEndpointConfig,
                        onSync = vm::syncAcademicData,
                        onLogout = vm::logout
                    )
                }
            }

            // 正在出水时，在全局顶部展示 ColorOS 17 流体云实时关水胶囊
            if (uiState.dispensing.active) {
                val d = uiState.dispensing
                val mm = "%02d".format(d.elapsedSeconds / 60)
                val ss = "%02d".format(d.elapsedSeconds % 60)
                FluidCloudLiveBanner(
                    icon = Icons.Filled.WaterDrop,
                    iconTint = tokens.accentBlue,
                    title = "正在出水 · $mm:$ss",
                    subtitle = "已消费 ¥${"%.2f".format(d.estimatedCostYuan)} · ${d.deviceName}",
                    actionLabel = "关水",
                    actionColor = tokens.dangerRed,
                    onActionClick = vm::stopDispensing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            // 底部 4 栏白色光场实时毛玻璃悬浮胶囊导航栏（课表 | 成绩 | 生活 | 我的）
            ColorOsFloatingDock(
                selectedTab = uiState.selectedTab,
                onSelectTab = vm::selectTab,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 94.dp)
            )
        }
    }
}
