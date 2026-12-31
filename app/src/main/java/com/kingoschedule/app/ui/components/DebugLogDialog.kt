package com.kingoschedule.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kingoschedule.app.debug.AppLogger
import com.kingoschedule.app.ui.theme.LocalColorOsTokens

/**
 * ColorOS 17 实时调试日志面板：
 * 倒序展示最新日志（798 接口、教务网页提取、扫码、蓝牙、流体云），支持一键复制全部日志发给我排查。
 */
@Composable
fun DebugLogDialog(onDismiss: () -> Unit) {
    val tokens = LocalColorOsTokens.current
    val context = LocalContext.current
    val entries by AppLogger.logs.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("实时调试日志 (${entries.size})", color = tokens.textPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Logcat 过滤标签：KingoApp · 点击下方「复制日志」可直接粘贴发给我排查",
                    color = tokens.textSecondary,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tokens.canvas)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entries.isEmpty()) {
                        item {
                            Text(
                                text = "暂无日志记录，触发登录、798 刷新、网页提取或扫码后将实时显示在这里。",
                                color = tokens.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        items(entries.asReversed()) { entry ->
                            val color = when (entry.level) {
                                "E" -> tokens.dangerRed
                                "W" -> Color(0xFFD97706)
                                else -> tokens.textPrimary
                            }
                            Text(
                                text = entry.formatLine(),
                                color = color,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("KingoAppDebugLog", AppLogger.exportAsText()))
                    Toast.makeText(context, "已复制 ${entries.size} 条调试日志到剪贴板", Toast.LENGTH_SHORT).show()
                }
            ) {
                Text("复制日志", color = tokens.accentBlue, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { AppLogger.clear() }) {
                    Text("清空", color = tokens.dangerRed)
                }
                TextButton(onClick = onDismiss) {
                    Text("关闭", color = tokens.textSecondary)
                }
            }
        }
    )
}
