package com.kingoschedule.app.ui.screens

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.Grade
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.kingoschedule.app.protocol.WebPortalParser
import com.kingoschedule.app.ui.components.LightFieldSurface
import com.kingoschedule.app.ui.components.couiSpringClickable
import com.kingoschedule.app.ui.theme.LocalColorOsTokens

/**
 * 河南林业职业学院 / 青果教务内置网页导入器：
 * 用户在真实 WebView 中登录教务系统并打开「课表 / 成绩 / 考试」页面后，
 * 点击底部 ColorOS 17 白色光场浮条上的「提取课表 / 提取成绩 / 提取考试」，即可自动解析导入。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPortalImportScreen(
    initialUrl: String,
    schoolName: String,
    onClose: () -> Unit,
    onSavePortalUrl: (String) -> Unit,
    onExtractCoursesJson: (String) -> Unit,
    onExtractGradesJson: (String) -> Unit,
    onExtractExamsJson: (String) -> Unit
) {
    val tokens = LocalColorOsTokens.current
    var urlInput by remember(initialUrl) { mutableStateOf(initialUrl.ifBlank { "https://www.hnfvc.edu.cn" }) }
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        urlInput = normalized
        onSavePortalUrl(normalized)
        webViewRef?.loadUrl(normalized)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.canvas)
            .statusBarsPadding()
    ) {
        // 顶部地址栏与导航控制
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tokens.card)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Close, contentDescription = "关闭", tint = tokens.textPrimary, modifier = Modifier.size(20.dp))
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tokens.card)
                    .clickable { webViewRef?.takeIf { it.canGoBack() }?.goBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "后退", tint = tokens.textPrimary, modifier = Modifier.size(20.dp))
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(tokens.card)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                BasicTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    singleLine = true,
                    textStyle = TextStyle(color = tokens.textPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(tokens.accentBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navigateTo(urlInput) }),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(tokens.card)
                    .clickable { webViewRef?.reload() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新", tint = tokens.accentBlue, modifier = Modifier.size(20.dp))
            }
        }

        // 操作指引条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "在下方登录「$schoolName」教务并打开对应页面后点击提取",
                fontSize = 12.sp,
                color = tokens.textSecondary
            )
            Text(
                text = "前往",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.accentBlue,
                modifier = Modifier.clickable { navigateTo(urlInput) }
            )
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = tokens.accentBlue,
                trackColor = tokens.divider
            )
        }

        // 主 WebView + 底部白色光场悬浮提取条
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!url.isNullOrBlank()) {
                                    urlInput = url
                                }
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        loadUrl(urlInput)
                        webViewRef = this
                    }
                }
            )

            // 底部 ColorOS 17 白色光场悬浮提取操作栏
            LightFieldSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                cornerRadius = 28.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PortalExtractButton(
                        icon = Icons.Filled.CalendarMonth,
                        label = "提取课表",
                        primary = true,
                        onClick = {
                            webViewRef?.evaluateJavascript(WebPortalParser.EXTRACT_TABLES_JS) { raw ->
                                onExtractCoursesJson(raw.orEmpty())
                            }
                        }
                    )
                    PortalExtractButton(
                        icon = Icons.Filled.Grade,
                        label = "提取成绩",
                        primary = false,
                        onClick = {
                            webViewRef?.evaluateJavascript(WebPortalParser.EXTRACT_TABLES_JS) { raw ->
                                onExtractGradesJson(raw.orEmpty())
                            }
                        }
                    )
                    PortalExtractButton(
                        icon = Icons.Filled.EventNote,
                        label = "提取考试",
                        primary = false,
                        onClick = {
                            webViewRef?.evaluateJavascript(WebPortalParser.EXTRACT_TABLES_JS) { raw ->
                                onExtractExamsJson(raw.orEmpty())
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PortalExtractButton(
    icon: ImageVector,
    label: String,
    primary: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalColorOsTokens.current
    val bg = if (primary) tokens.accentBlue else tokens.accentBlueSoftBg
    val fg = if (primary) androidx.compose.ui.graphics.Color.White else tokens.accentBlue
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .couiSpringClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}
