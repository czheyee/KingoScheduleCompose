package com.kingoschedule.app.protocol

import com.kingoschedule.app.debug.AppLogger
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.ExamItem
import com.kingoschedule.app.model.GradeItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

/**
 * 教务网页（青果 Kingosoft / 通用高校教务）DOM 智能解析器：
 * 递归穿透所有同源 iframe/frame，提取所有 <table> 的行列数据（保留 rowspan/colspan 与 <br> 换行），
 * 在 Kotlin 侧精准识别 7 列课表网格、成绩表与考试安排表。
 */
object WebPortalParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * 注入 WebView 的通用表格提取脚本：
     * 自动遍历主页面与全部同源 iframe，输出 JSON 数组（每个元素是一张表的 rows）。
     */
    val EXTRACT_TABLES_JS: String = """
        (function() {
          function collectDocs(win, out) {
            try {
              if (win && win.document) out.push(win.document);
            } catch (e) {}
            try {
              var frames = win.frames || [];
              for (var i = 0; i < frames.length; i++) {
                collectDocs(frames[i], out);
              }
            } catch (e) {}
          }
          function cellText(el) {
            var clone = el.cloneNode(true);
            var brs = clone.querySelectorAll('br');
            for (var i = 0; i < brs.length; i++) {
              brs[i].replaceWith('\n');
            }
            var divs = clone.querySelectorAll('div, p, li');
            for (var j = 0; j < divs.length; j++) {
              divs[j].appendChild(document.createTextNode('\n'));
            }
            return (clone.innerText || clone.textContent || '').replace(/\r/g, '').trim();
          }
          var docs = [];
          collectDocs(window, docs);
          var tablesOut = [];
          for (var d = 0; d < docs.length; d++) {
            var tables = docs[d].querySelectorAll('table');
            for (var t = 0; t < tables.length; t++) {
              var trs = tables[t].querySelectorAll('tr');
              if (trs.length < 2) continue;
              var rows = [];
              for (var r = 0; r < trs.length; r++) {
                var cells = trs[r].querySelectorAll('th, td');
                if (cells.length === 0) continue;
                var row = [];
                for (var c = 0; c < cells.length; c++) {
                  row.push({
                    text: cellText(cells[c]),
                    rowSpan: cells[c].rowSpan || 1,
                    colSpan: cells[c].colSpan || 1
                  });
                }
                rows.push(row);
              }
              if (rows.length >= 2) {
                tablesOut.push({ rows: rows });
              }
            }
          }
          return JSON.stringify(tablesOut);
        })();
    """.trimIndent()

    private data class RawCell(val text: String, val rowSpan: Int, val colSpan: Int)

    private fun decodeWebViewReturn(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return "[]"
        return if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            runCatching { json.decodeFromString<String>(trimmed) }.getOrDefault(trimmed)
        } else {
            trimmed
        }
    }

    private fun parseTables(rawJson: String): List<List<List<RawCell>>> {
        val decoded = decodeWebViewReturn(rawJson)
        val root = runCatching { json.parseToJsonElement(decoded).jsonArray }.getOrNull() ?: return emptyList()
        return root.mapNotNull { tblEl ->
            val rowsArr = tblEl.jsonObject["rows"]?.jsonArray ?: return@mapNotNull null
            rowsArr.mapNotNull { rowEl ->
                val cells = rowEl.jsonArray.mapNotNull { cellEl ->
                    val obj = cellEl.jsonObject
                    RawCell(
                        text = obj["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        rowSpan = (obj["rowSpan"]?.jsonPrimitive?.intOrNull ?: 1).coerceAtLeast(1),
                        colSpan = (obj["colSpan"]?.jsonPrimitive?.intOrNull ?: 1).coerceAtLeast(1)
                    )
                }
                cells.takeIf { it.isNotEmpty() }
            }.takeIf { it.size >= 2 }
        }
    }

    /**
     * 解析青果/通用高校教务网页中的课表（支持 7 列星期网格课表与列表式课表）。
     */
    fun parseCoursesFromWebJson(rawJson: String): List<CourseItem> {
        val tables = parseTables(rawJson)
        AppLogger.i("WEB", "parseCourses: rawLen=${rawJson.length}, tables=${tables.size}")
        val result = mutableListOf<CourseItem>()
        val dedup = mutableSetOf<String>()

        for (rows in tables) {
            // 寻找包含“星期一/周一”的表头行
            val headerIdx = rows.indexOfFirst { row ->
                val joined = row.joinToString(" ") { it.text }
                (joined.contains("星期一") || joined.contains("周一")) &&
                    (joined.contains("星期三") || joined.contains("周三"))
            }
            if (headerIdx >= 0) {
                val dayColMap = mutableMapOf<Int, Int>() // visualCol -> dayOfWeek (1..7)
                var colCursor = 0
                for (cell in rows[headerIdx]) {
                    val dow = detectDayOfWeek(cell.text)
                    if (dow != null) {
                        dayColMap[colCursor] = dow
                    }
                    colCursor += cell.colSpan
                }
                if (dayColMap.size >= 5) {
                    // 构建带 rowspan 占位的网格展开
                    val occupied = mutableMapOf<Pair<Int, Int>, Boolean>()
                    var sectionCursor = 1
                    for (rIdx in (headerIdx + 1) until rows.size) {
                        val row = rows[rIdx]
                        var cIdx = 0
                        var rowDetectedStart: Int? = null
                        var rowDetectedEnd: Int? = null

                        for (cell in row) {
                            while (occupied[rIdx to cIdx] == true) {
                                cIdx += 1
                            }
                            for (dr in 0 until cell.rowSpan) {
                                for (dc in 0 until cell.colSpan) {
                                    occupied[(rIdx + dr) to (cIdx + dc)] = true
                                }
                            }
                            val dow = dayColMap[cIdx]
                            if (dow == null) {
                                // 左侧节次列（如 "一\n1-2节" 或 "第1节" 或 "1"）
                                val secRange = extractSectionRange(cell.text)
                                if (secRange != null) {
                                    rowDetectedStart = secRange.first
                                    rowDetectedEnd = secRange.second
                                    sectionCursor = secRange.first
                                }
                            } else if (cell.text.isNotBlank()) {
                                val startSec = rowDetectedStart ?: sectionCursor
                                val endSec = rowDetectedEnd ?: (startSec + cell.rowSpan - 1).coerceAtLeast(startSec)
                                val parsed = parseCourseCellBlocks(
                                    cellText = cell.text,
                                    dayOfWeek = dow,
                                    fallbackStart = startSec.coerceIn(1, 12),
                                    fallbackEnd = endSec.coerceIn(1, 12)
                                )
                                for (item in parsed) {
                                    val key = "${item.name}|${item.dayOfWeek}|${item.startSection}|${item.endSection}|${item.weeks}"
                                    if (dedup.add(key)) result.add(item)
                                }
                            }
                            cIdx += cell.colSpan
                        }
                        sectionCursor = ((rowDetectedEnd ?: sectionCursor) + 1).coerceAtMost(12)
                    }
                }
            }
        }
        AppLogger.i("WEB", "parseCourses result: ${result.size} courses")
        return result.sortedWith(compareBy({ it.dayOfWeek }, { it.startSection }))
    }

    /**
     * 解析成绩表（自动定位 课程、成绩、学分、绩点、类别 列）。
     */
    fun parseGradesFromWebJson(rawJson: String, termCode: String): List<GradeItem> {
        val tables = parseTables(rawJson)
        AppLogger.i("WEB", "parseGrades: rawLen=${rawJson.length}, tables=${tables.size}")
        val result = mutableListOf<GradeItem>()
        val dedup = mutableSetOf<String>()

        for (rows in tables) {
            val headerIdx = rows.indexOfFirst { row ->
                val headers = row.map { it.text.replace(Regex("\\s+"), "") }
                headers.any { it.contains("课程") } && headers.any { it.contains("成绩") || it.contains("总评") }
            }
            if (headerIdx < 0) continue

            val headers = rows[headerIdx].map { it.text.replace(Regex("\\s+"), "") }
            val nameIdx = headers.indexOfFirst { it.contains("课程名") || it == "课程" || it.contains("课程名称") }
                .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("课程") }
            val scoreIdx = headers.indexOfFirst { it.contains("总评") || it == "成绩" || it.contains("有效成绩") || it.contains("原始成绩") }
                .takeIf { it >= 0 } ?: headers.indexOfFirst { it.contains("成绩") }
            val creditIdx = headers.indexOfFirst { it.contains("学分") }
            val gpaIdx = headers.indexOfFirst { it.contains("绩点") || it.equals("GPA", ignoreCase = true) }
            val catIdx = headers.indexOfFirst { it.contains("性质") || it.contains("类别") || it.contains("属性") }
            val termIdx = headers.indexOfFirst { it.contains("学期") || it.contains("学年") }

            if (nameIdx < 0 || scoreIdx < 0) continue

            for (rIdx in (headerIdx + 1) until rows.size) {
                val cells = rows[rIdx]
                val name = cells.getOrNull(nameIdx)?.text?.trim().orEmpty()
                val score = cells.getOrNull(scoreIdx)?.text?.trim().orEmpty()
                if (name.isBlank() || score.isBlank() || name.contains("平均") || name.contains("合计")) continue
                val credit = cells.getOrNull(creditIdx)?.text?.trim()?.toDoubleOrNull() ?: 0.0
                val gpa = cells.getOrNull(gpaIdx)?.text?.trim()?.toDoubleOrNull()
                    ?: estimateGpaFromScore(score)
                val cat = cells.getOrNull(catIdx)?.text?.trim().orEmpty()
                val term = cells.getOrNull(termIdx)?.text?.trim().orEmpty().ifBlank { termCode }
                val key = "$term|$name|$score"
                if (dedup.add(key)) {
                    result.add(
                        GradeItem(
                            id = "web_g_${result.size}_${abs(key.hashCode())}",
                            term = term,
                            courseName = name.removePrefix("[").substringAfter("]", name).trim().ifBlank { name },
                            score = score,
                            credit = credit,
                            gpa = gpa,
                            category = cat.ifBlank { "必修" },
                            isEffective = true
                        )
                    )
                }
            }
        }
        return result
    }

    /**
     * 解析考试安排表（自动定位 课程、考试时间/日期、考场/地点、座位号 列）。
     */
    fun parseExamsFromWebJson(rawJson: String, termCode: String): List<ExamItem> {
        val tables = parseTables(rawJson)
        AppLogger.i("WEB", "parseExams: rawLen=${rawJson.length}, tables=${tables.size}")
        val result = mutableListOf<ExamItem>()
        val dedup = mutableSetOf<String>()

        for (rows in tables) {
            val headerIdx = rows.indexOfFirst { row ->
                val headers = row.map { it.text.replace(Regex("\\s+"), "") }
                headers.any { it.contains("课程") } &&
                    headers.any { it.contains("考试时间") || it.contains("考场") || it.contains("考试地点") || it.contains("座位") }
            }
            if (headerIdx < 0) continue

            val headers = rows[headerIdx].map { it.text.replace(Regex("\\s+"), "") }
            val nameIdx = headers.indexOfFirst { it.contains("课程") }
            val timeIdx = headers.indexOfFirst { it.contains("时间") || it.contains("日期") }
            val locIdx = headers.indexOfFirst { it.contains("地点") || it.contains("考场") || it.contains("教室") }
            val seatIdx = headers.indexOfFirst { it.contains("座位") }
            val typeIdx = headers.indexOfFirst { it.contains("方式") || it.contains("类型") || it.contains("轮次") }

            if (nameIdx < 0) continue

            for (rIdx in (headerIdx + 1) until rows.size) {
                val cells = rows[rIdx]
                val name = cells.getOrNull(nameIdx)?.text?.trim().orEmpty()
                if (name.isBlank() || name.contains("合计")) continue
                val rawTime = cells.getOrNull(timeIdx)?.text?.trim().orEmpty()
                val dateMatch = Regex("(\\d{4}[-/.]\\d{1,2}[-/.]\\d{1,2})").find(rawTime)
                val dateStr = dateMatch?.groupValues?.get(1)?.replace('/', '-')?.replace('.', '-')
                    ?: rawTime.substringBefore(" ").ifBlank { "待公布" }
                val rangeMatch = Regex("(\\d{1,2}:\\d{2}\\s*[-~至]\\s*\\d{1,2}:\\d{2})").find(rawTime)
                val timeRange = rangeMatch?.groupValues?.get(1)?.replace(" ", "") ?: rawTime.substringAfter(" ", "")
                val loc = cells.getOrNull(locIdx)?.text?.trim().orEmpty().ifBlank { "待公布" }
                val seat = cells.getOrNull(seatIdx)?.text?.trim().orEmpty()
                val type = cells.getOrNull(typeIdx)?.text?.trim().orEmpty().ifBlank { "期末考试" }

                val key = "$name|$dateStr|$timeRange"
                if (dedup.add(key)) {
                    result.add(
                        ExamItem(
                            id = "web_e_${result.size}_${abs(key.hashCode())}",
                            term = termCode,
                            courseName = name.substringAfter("]", name).trim().ifBlank { name },
                            date = dateStr,
                            timeRange = timeRange,
                            location = loc,
                            seatNumber = seat,
                            examType = type
                        )
                    )
                }
            }
        }
        return result
    }

    private fun detectDayOfWeek(text: String): Int? {
        val clean = text.replace(Regex("\\s+"), "")
        return when {
            clean.contains("星期一") || clean.contains("周一") || clean.equals("Mon", true) -> 1
            clean.contains("星期二") || clean.contains("周二") || clean.equals("Tue", true) -> 2
            clean.contains("星期三") || clean.contains("周三") || clean.equals("Wed", true) -> 3
            clean.contains("星期四") || clean.contains("周四") || clean.equals("Thu", true) -> 4
            clean.contains("星期五") || clean.contains("周五") || clean.equals("Fri", true) -> 5
            clean.contains("星期六") || clean.contains("周六") || clean.equals("Sat", true) -> 6
            clean.contains("星期日") || clean.contains("星期天") || clean.contains("周日") || clean.equals("Sun", true) -> 7
            else -> null
        }
    }

    private fun extractSectionRange(text: String): Pair<Int, Int>? {
        val rangeMatch = Regex("(\\d{1,2})\\s*[-~至,]\\s*(\\d{1,2})").find(text)
        if (rangeMatch != null) {
            val s = rangeMatch.groupValues[1].toIntOrNull()
            val e = rangeMatch.groupValues[2].toIntOrNull()
            if (s != null && e != null && s in 1..12 && e in 1..12) {
                return minOf(s, e) to maxOf(s, e)
            }
        }
        val singleMatch = Regex("第?(\\d{1,2})节?").find(text)
        val single = singleMatch?.groupValues?.get(1)?.toIntOrNull()
        if (single != null && single in 1..12) {
            return single to single
        }
        return when {
            text.contains("一二") || text.contains("第一大节") -> 1 to 2
            text.contains("三四") || text.contains("第二大节") -> 3 to 4
            text.contains("五六") || text.contains("第三大节") -> 5 to 6
            text.contains("七八") || text.contains("第四大节") -> 7 to 8
            text.contains("九十") || text.contains("第五大节") -> 9 to 10
            else -> null
        }
    }

    private fun parseCourseCellBlocks(
        cellText: String,
        dayOfWeek: Int,
        fallbackStart: Int,
        fallbackEnd: Int
    ): List<CourseItem> {
        val blocks = cellText.split(Regex("\\n\\s*\\n+|---+|===+"))
            .map { it.trim() }
            .filter { it.length >= 2 }
        val items = mutableListOf<CourseItem>()

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val name = lines.first().removePrefix("[").substringAfter("]", lines.first()).trim()
            if (name.isBlank() || name == "午休" || name == "晚自习") continue

            val joined = lines.joinToString(" ")
            val weeks = parseWeeksExpression(joined)
            val secOverride = Regex("\\[?(\\d{1,2})[-~](\\d{1,2})节\\]?").find(joined)?.let {
                val a = it.groupValues[1].toIntOrNull() ?: fallbackStart
                val b = it.groupValues[2].toIntOrNull() ?: fallbackEnd
                a.coerceIn(1, 12) to b.coerceIn(1, 12)
            }
            val startSec = secOverride?.first ?: fallbackStart
            val endSec = secOverride?.second ?: fallbackEnd

            val otherLines = lines.drop(1)
            val location = otherLines.firstOrNull { line ->
                line.contains("楼") || line.contains("教") || line.contains("室") ||
                    line.contains("场") || line.contains("馆") || Regex("[A-Za-z]?\\d{3,4}").containsMatchIn(line)
            }.orEmpty()

            val teacher = otherLines.firstOrNull { line ->
                line != location && !line.contains("周") && !line.contains("节") && line.length in 2..12
            }.orEmpty()

            items.add(
                CourseItem(
                    id = "web_c_${dayOfWeek}_${startSec}_${abs((name + location + weeks).hashCode())}",
                    name = name,
                    teacher = teacher,
                    location = location,
                    dayOfWeek = dayOfWeek,
                    startSection = startSec,
                    endSection = endSec,
                    weeks = weeks.ifEmpty { (1..16).toList() },
                    colorIndex = abs(name.hashCode()) % 8
                )
            )
        }
        return items
    }

    internal fun parseWeeksExpression(text: String): List<Int> {
        val weeks = mutableSetOf<Int>()
        val isOdd = text.contains("单周") || text.contains("(单)") || text.contains("（单）")
        val isEven = text.contains("双周") || text.contains("(双)") || text.contains("（双）")

        val rangeMatches = Regex("(\\d{1,2})\\s*[-~至]\\s*(\\d{1,2})\\s*周?").findAll(text)
        for (m in rangeMatches) {
            val s = m.groupValues[1].toIntOrNull() ?: continue
            val e = m.groupValues[2].toIntOrNull() ?: continue
            if (s in 1..25 && e in 1..25 && s <= e) {
                for (w in s..e) {
                    if (isOdd && w % 2 == 0) continue
                    if (isEven && w % 2 != 0) continue
                    weeks.add(w)
                }
            }
        }
        if (weeks.isEmpty()) {
            val singleMatches = Regex("第?(\\d{1,2})周").findAll(text)
            for (m in singleMatches) {
                m.groupValues[1].toIntOrNull()?.takeIf { it in 1..25 }?.let { weeks.add(it) }
            }
        }
        return weeks.sorted()
    }

    private fun estimateGpaFromScore(score: String): Double {
        val num = score.toDoubleOrNull() ?: when (score.trim()) {
            "优秀", "优" -> 95.0
            "良好", "良" -> 85.0
            "中等", "中" -> 75.0
            "及格", "合格", "通过" -> 65.0
            else -> 0.0
        }
        return if (num < 60.0) 0.0 else ((num - 50.0) / 10.0).coerceIn(1.0, 5.0)
    }
}
