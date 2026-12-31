package com.kingoschedule.app.protocol

import com.kingoschedule.app.model.AcademicSemester
import com.kingoschedule.app.model.CourseItem
import com.kingoschedule.app.model.ExamItem
import com.kingoschedule.app.model.GradeItem
import com.kingoschedule.app.model.SchoolItem
import com.kingoschedule.app.model.TimetableFetchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import kotlin.math.abs

/**
 * 青果教务（喜鹊儿 2.6.455）响应解析器。
 * 使用 kotlinx.serialization 解析 JSON，保证可在 JVM 单元测试中直接运行。
 */
object KingoAcademicParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }
    private val bracketTag = Regex("\\[[^\\]]*\\]")
    private val digitsRegex = Regex("\\d+")
    private val scoreKeys = listOf("qmcj", "qzcj", "zpcj", "cj", "kscj")
    private val gpaKeys = listOf("f18837jd", "jd", "xfj", "jdd")

    // ---- 学校 ----

    fun parseSchools(raw: String): List<SchoolItem> {
        val trimmed = raw.trim()
        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrElse {
            throw KingoApiException("学校列表格式异常", raw, it)
        }
        if (element is JsonObject) checkEnvelope(element, raw)
        val array: JsonArray = when (element) {
            is JsonArray -> element
            is JsonObject -> findSchoolArray(element)
                ?: throw KingoApiException(element.str("msg").ifBlank { "学校列表为空" }, raw)
            else -> throw KingoApiException("学校列表格式异常", raw)
        }

        val out = array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val name = obj.str("xxmc", "name")
            if (name.isBlank()) return@mapNotNull null
            SchoolItem(
                xxdm = obj.str("xxdm", "code", "id"),
                xxmc = name,
                pinyin = obj.str("pinyin", "py"),
                serviceUrl = obj.str("serviceUrl", "serviceurl", "url")
            )
        }
        if (out.isEmpty()) throw KingoApiException("学校列表为空", raw)
        return out
    }

    private fun findSchoolArray(root: JsonObject): JsonArray? {
        val keys = listOf("resultSet", "data", "list", "schools")
        fun search(obj: JsonObject, depth: Int): JsonArray? {
            for (key in keys) {
                val value = obj[key]
                if (value is JsonArray) return value
            }
            if (depth <= 0) return null
            for (key in keys) {
                val value = obj[key]
                if (value is JsonObject) search(value, depth - 1)?.let { return it }
            }
            return null
        }
        return search(root, 2)
    }

    // ---- 学期 ----

    fun parseSemesters(raw: String): List<AcademicSemester> {
        val root = parseEnvelope(raw)
        val array = findSemesterArray(root) ?: throw KingoApiException("未找到学期列表", raw)
        return array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val code = obj.str("dm").trim().takeUnless { it.isBlank() || it == "null" }
                ?: return@mapNotNull null
            val name = obj.str("mc").ifBlank { code }
            AcademicSemester(code = code, name = name, current = obj.str("dqxq") == "1")
        }.distinctBy { it.code }
    }

    private fun findSemesterArray(root: JsonObject): JsonArray? {
        fun search(obj: JsonObject, depth: Int): JsonArray? {
            (obj["xnxq"] as? JsonArray)?.let { return it }
            (obj["resultSet"] as? JsonArray)?.let { return it }
            if (depth <= 0) return null
            for (key in listOf("data", "result", "resultSet", "xnxq")) {
                when (val value = obj[key]) {
                    is JsonObject -> search(value, depth - 1)?.let { return it }
                    is JsonArray -> {
                        val first = value.firstOrNull() as? JsonObject ?: continue
                        search(first, depth - 1)?.let { return it }
                    }
                    else -> Unit
                }
            }
            return null
        }
        return search(root, 2)
    }

    // ---- 课表 ----

    fun parseTimetable(
        raw: String,
        semesterCode: String,
        requestedWeek: Int? = null
    ): TimetableFetchResult {
        val parsed = parseTimetableData(raw, requestedWeek = requestedWeek, defaultWeek = requestedWeek)
        return TimetableFetchResult(
            courses = parsed.courses,
            semesterCode = semesterCode,
            currentWeek = parsed.currentWeek,
            totalWeeks = parsed.totalWeeks,
            firstWeek = parsed.firstWeek,
            startDateIso = parsed.startDateIso
        )
    }

    fun parseCourses(raw: String, defaultWeek: Int? = null): List<CourseItem> =
        parseTimetableData(raw, requestedWeek = defaultWeek, defaultWeek = defaultWeek).courses

    private data class TimetableData(
        val courses: List<CourseItem>,
        val currentWeek: Int?,
        val totalWeeks: Int?,
        val firstWeek: Int,
        val startDateIso: String?
    )

    private fun parseTimetableData(raw: String, requestedWeek: Int?, defaultWeek: Int?): TimetableData {
        val trimmed = raw.trim()
        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrElse {
            throw KingoApiException("响应不是合法 JSON", raw, it)
        }
        if (element is JsonArray) {
            val flat = parseFlatCourseList(element.mapNotNull { it as? JsonObject }, defaultWeek)
            return TimetableData(
                courses = flat,
                currentWeek = null,
                totalWeeks = null,
                firstWeek = 1,
                startDateIso = null
            )
        }
        val root = element as? JsonObject ?: throw KingoApiException("响应不是合法 JSON", raw)
        checkEnvelope(root, raw)

        val table = findTimetableObject(root)
        fun number(key: String): Int? = root.positiveInt(key) ?: table?.positiveInt(key)
        val returnedWeek = number("zc")
        val fallbackWeek = defaultWeek ?: returnedWeek ?: requestedWeek
        val weekTable = table
        val hasWeekArrays = weekTable != null && (1..7).any { weekTable["week$it"] is JsonArray }
        val courses = when {
            weekTable != null && hasWeekArrays -> parseWeekCourses(weekTable, fallbackWeek)
            else -> {
                val flat = parseFlatCourses(root, fallbackWeek)
                if (flat.isNotEmpty() || weekTable != null) flat
                else throw KingoApiException("未找到课表数据", raw)
            }
        }
        return TimetableData(
            courses = courses,
            currentWeek = returnedWeek.takeIf { requestedWeek == null },
            totalWeeks = number("maxzc"),
            firstWeek = number("minzc") ?: 1,
            startDateIso = parseStartDateIso(root.str("qssj"))
                ?: weekTable?.let { parseStartDateIso(it.str("qssj")) }
        )
    }

    private fun findTimetableObject(root: JsonObject): JsonObject? {
        if ((1..7).any { root["week$it"] is JsonArray }) return root
        for (key in listOf("result", "data", "kb", "kbxx", "resultSet")) {
            when (val value = root[key]) {
                is JsonObject -> findTimetableObject(value)?.let { return it }
                is JsonArray -> {
                    val first = value.firstOrNull() as? JsonObject ?: continue
                    findTimetableObject(first)?.let { return it }
                }
                else -> Unit
            }
        }
        return root.takeIf { it.containsKey("zc") }
    }

    private fun parseWeekCourses(table: JsonObject, fallbackWeek: Int?): List<CourseItem> {
        val out = mutableListOf<CourseItem>()
        for (day in 1..7) {
            val array = table["week$day"] as? JsonArray ?: continue
            for (index in array.indices) {
                val obj = array[index] as? JsonObject ?: continue
                val name = obj.str("kcmc")
                if (name.isBlank()) continue
                val (start, end) = periodRange(obj)
                val rawWeeks = obj.str("skzs")
                val weeks = parseWeekExpression(rawWeeks).ifEmpty { listOfNotNull(fallbackWeek) }
                val note = listOf(
                    obj.str("dsz"),
                    if (obj.str("sftk") == "1") "停课" else ""
                ).filter { it.isNotBlank() }.joinToString(" · ")
                out += CourseItem(
                    id = "week${day}_${index}_${name}_${start}_${end}",
                    name = name,
                    teacher = obj.str("rkjs"),
                    location = cleanClassroom(obj.str("skdd")),
                    dayOfWeek = day,
                    startSection = start,
                    endSection = end,
                    weeks = weeks,
                    weekSummary = rawWeeks,
                    colorIndex = abs(name.hashCode()) % 8,
                    note = note
                )
            }
        }
        return out
    }

    private fun parseFlatCourses(root: JsonObject, fallbackWeek: Int?): List<CourseItem> =
        parseFlatCourseList(findFlatRows(root), fallbackWeek)

    private fun findFlatRows(root: JsonObject): List<JsonObject> {
        val candidateKeys = listOf("kb", "kbList", "list", "data", "courses", "resultSet", "result")
        fun search(obj: JsonObject): List<JsonObject>? {
            for (key in candidateKeys) {
                when (val value = obj[key]) {
                    is JsonArray -> {
                        val objects = value.mapNotNull { it as? JsonObject }
                        if (objects.any { it.containsKey("kcmc") }) return objects
                    }
                    is JsonObject -> search(value)?.let { return it }
                    else -> Unit
                }
            }
            for (value in obj.values) {
                when (value) {
                    is JsonArray -> {
                        val objects = value.mapNotNull { it as? JsonObject }
                        if (objects.any { it.containsKey("kcmc") }) return objects
                    }
                    is JsonObject -> search(value)?.let { return it }
                    else -> Unit
                }
            }
            return null
        }
        return search(root).orEmpty()
    }

    private fun parseFlatCourseList(rows: List<JsonObject>, fallbackWeek: Int?): List<CourseItem> =
        rows.mapIndexedNotNull { index, obj ->
            val name = obj.str("kcmc", "kc", "courseName", "mc")
            if (name.isBlank()) return@mapIndexedNotNull null
            val day = parseDayOfWeek(obj.str("xq", "kcxq", "weekday", "day", "xqj"))
                ?: return@mapIndexedNotNull null
            val (start, end) = parseFlatSectionRange(obj)
            val weekText = obj.str("zc", "zcdm", "zs", "weeks", "skzc")
            val weeks = parseWeekExpression(weekText).ifEmpty { listOfNotNull(fallbackWeek) }
            val rawPlace = obj.str("skdd", "jsmc", "classroom", "dd", "room")
            val note = listOf(
                obj.str("bz", "remark", "note"),
                obj.str("dsz"),
                if (obj.str("sftk") == "1") "停课" else ""
            ).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            CourseItem(
                id = "${name}_${day}_${start}_${end}_${rawPlace}_$index",
                name = name,
                teacher = obj.str("rkjs", "jsxm", "teacher", "xm"),
                location = cleanClassroom(rawPlace),
                dayOfWeek = day,
                startSection = start,
                endSection = end,
                weeks = weeks,
                weekSummary = weekText,
                colorIndex = abs(name.hashCode()) % 8,
                note = note
            )
        }

    /** 从 jcdm（"03,04,05" / "0304"）或 jcxx（"3-5"）解析节次范围，限制在 1..12 */
    private fun periodRange(obj: JsonObject): Pair<Int, Int> {
        val raw = obj.str("jcdm").ifBlank { obj.str("jcxx") }
        if (raw.matches(Regex("^\\d{4,8}$")) && raw.length % 2 == 0) {
            val chunks = raw.chunked(2).mapNotNull { it.toIntOrNull() }
            if (chunks.isNotEmpty()) {
                val start = chunks.first().coerceIn(1, 12)
                val end = chunks.last().coerceIn(1, 12)
                return minOf(start, end) to maxOf(start, end)
            }
        }
        val nums = digitsRegex.findAll(raw).mapNotNull { it.value.toIntOrNull() }.toList()
        if (nums.isEmpty()) return 1 to 1
        val start = (nums.minOrNull() ?: 1).coerceIn(1, 12)
        val end = (nums.maxOrNull() ?: 1).coerceIn(1, 12)
        return minOf(start, end) to maxOf(start, end)
    }

    private fun parseFlatSectionRange(obj: JsonObject): Pair<Int, Int> {
        val startHint = obj.str("ksjc", "startSection").toIntOrNull()
        val endHint = obj.str("jsjc", "endSection").toIntOrNull()
        if (startHint != null && endHint != null) {
            val start = startHint.coerceIn(1, 12)
            val end = maxOf(start, endHint).coerceIn(1, 12)
            return start to end
        }
        val clean = obj.str("jcdm", "jc", "jcor", "section", "skjc", "jcxx")
        if (clean.matches(Regex("^\\d{4,8}$")) && clean.length % 2 == 0) {
            val chunks = clean.chunked(2).mapNotNull { it.toIntOrNull() }
            if (chunks.isNotEmpty()) {
                val start = chunks.first().coerceIn(1, 12)
                val end = chunks.last().coerceIn(1, 12)
                return minOf(start, end) to maxOf(start, end)
            }
        }
        val nums = digitsRegex.findAll(clean).mapNotNull { it.value.toIntOrNull() }.toList()
        if (nums.isEmpty()) return 1 to 2
        val start = nums.first().coerceIn(1, 12)
        val end = maxOf(start, nums.last()).coerceIn(1, 12)
        return start to end
    }

    private fun parseDayOfWeek(raw: String): Int? {
        val clean = raw.trim()
        clean.toIntOrNull()?.let { value ->
            return when (value) {
                in 1..7 -> value
                0 -> 7
                else -> null
            }
        }
        return when {
            "一" in clean -> 1
            "二" in clean -> 2
            "三" in clean -> 3
            "四" in clean -> 4
            "五" in clean -> 5
            "六" in clean -> 6
            "日" in clean || "天" in clean -> 7
            else -> null
        }
    }

    fun parseWeekExpression(expr: String): List<Int> {
        if (expr.isBlank()) return emptyList()
        val result = sortedSetOf<Int>()
        val parts = expr.split(',', '，', ';', '；', ' ')
        for (part in parts) {
            if (part.isBlank()) continue
            val oddOnly = "单" in part
            val evenOnly = "双" in part
            val rangeMatch = Regex("(\\d+)\\s*[-~至]\\s*(\\d+)").find(part)
            if (rangeMatch != null) {
                val a = rangeMatch.groupValues[1].toIntOrNull() ?: continue
                val b = rangeMatch.groupValues[2].toIntOrNull() ?: continue
                for (week in minOf(a, b)..maxOf(a, b)) {
                    if (oddOnly && week % 2 == 0) continue
                    if (evenOnly && week % 2 != 0) continue
                    result.add(week)
                }
            } else {
                Regex("\\d+").findAll(part).forEach { match ->
                    match.value.toIntOrNull()?.let { week ->
                        if (!(oddOnly && week % 2 == 0) && !(evenOnly && week % 2 != 0)) {
                            result.add(week)
                        }
                    }
                }
            }
        }
        return result.toList()
    }

    /** 课表按 name/teacher/location/day/start/end 合并多周结果并取 weeks 并集、排序 */
    fun mergeCourses(courses: List<CourseItem>): List<CourseItem> {
        val grouped = courses.groupBy {
            listOf(
                it.name.trim(),
                it.teacher.trim(),
                it.location.trim(),
                it.dayOfWeek,
                it.startSection,
                it.endSection
            )
        }
        return grouped.values.mapIndexed { index, sameCourses ->
            val base = sameCourses.first()
            val mergedWeeks = sameCourses.flatMap { it.weeks }.distinct().sorted()
            base.copy(
                id = "course_${index}_${abs(base.name.hashCode())}",
                weeks = mergedWeeks,
                weekSummary = if (sameCourses.size == 1) base.weekSummary else ""
            )
        }.sortedWith(compareBy({ it.dayOfWeek }, { it.startSection }))
    }

    /** 教室原值形如 "五号楼[[龙]五号楼5102]"、"实验楼S3[[龙]2号机房S3-F101]"，清理成可读文本 */
    fun cleanClassroom(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return ""
        val idx = s.indexOf("[[")
        if (idx > 0) {
            val building = s.substring(0, idx).trim()
            var loc = s.substring(idx + 2)
            loc = loc.substringAfter(']', loc).removeSuffix("]").trim()
            if (loc.startsWith(building)) loc = loc.removePrefix(building).trim()
            return listOf(building, loc).filter { it.isNotEmpty() }.joinToString(" ")
        }
        return s.replace(bracketTag, "").replace("[[", "").replace("]]", "").trim()
    }

    fun parseStartDateIso(raw: String): String? {
        val text = raw.trim().replace('/', '-')
        if (text.isEmpty() || text == "null") return null
        val pattern = DateTimeFormatter.ofPattern("uuuu-M-d").withResolverStyle(ResolverStyle.STRICT)
        return runCatching { LocalDate.parse(text.take(10), pattern) }.getOrNull()?.toString()
            ?: runCatching { LocalDate.parse(text, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()?.toString()
    }

    // ---- 成绩 ----

    fun parseGrades(raw: String, fallbackTerm: String, isEffective: Boolean = true): List<GradeItem> {
        val trimmed = raw.trim()
        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (element == null) {
            if (trimmed.contains("<tr", ignoreCase = true)) {
                return parseGradesHtml(trimmed, fallbackTerm, isEffective)
            }
            throw KingoApiException("响应不是合法 JSON", raw)
        }
        val root = element as? JsonObject ?: throw KingoApiException("响应不是合法 JSON", raw)
        checkEnvelope(root, raw)

        val notice = root.str("tsxx")
        if (notice.isNotBlank()) throw KingoApiException(notice, raw)

        val objects = collectObjects(element) { obj ->
            obj.containsKey("kcmc") && scoreKeys.any { obj.containsKey(it) }
        }
        val items = objects.mapIndexedNotNull { index, obj ->
            val courseName = obj.str("kcmc")
            val score = scoreKeys.map { obj.str(it) }.firstOrNull { it.isNotBlank() }.orEmpty()
            if (courseName.isBlank() && score.isBlank()) return@mapIndexedNotNull null
            val credit = obj.str("xf", "credit").toDoubleOrNull() ?: 0.0
            val gpaText = gpaKeys.map { obj.str(it) }.firstOrNull { it.isNotBlank() }
            val gpa = gpaText?.toDoubleOrNull() ?: inferGpaFromScore(score)
            val term = obj.str("xnxq").ifBlank { fallbackTerm }
            val category = obj.str("kclb").ifBlank { obj.str("kcsx") }
            val name = courseName.ifBlank { "未命名课程" }
            GradeItem(
                id = "${term}_${name}_$index",
                term = term,
                courseName = name,
                score = score.ifBlank { "--" },
                credit = credit,
                gpa = gpa,
                category = category,
                isEffective = isEffective
            )
        }
        if (items.isEmpty()) {
            val hasArray = containsArray(root, "xscj") || containsArray(root, "resultSet")
            if (!hasArray) throw KingoApiException("未找到成绩数据", raw)
        }
        return items
    }

    private fun parseGradesHtml(html: String, fallbackTerm: String, isEffective: Boolean): List<GradeItem> =
        parseHtmlTableRows(html).mapIndexedNotNull { index, cols ->
            if (cols.size < 2) return@mapIndexedNotNull null
            val name = cols.getOrNull(0).orEmpty()
            if (name.isBlank() || name.contains("课程名称") || name.contains("序号")) {
                return@mapIndexedNotNull null
            }
            val score = cols.getOrNull(1).orEmpty()
            GradeItem(
                id = "${fallbackTerm}_${name}_$index",
                term = fallbackTerm,
                courseName = name,
                score = score.ifBlank { "--" },
                credit = cols.getOrNull(2)?.toDoubleOrNull() ?: 0.0,
                gpa = inferGpaFromScore(score),
                category = cols.getOrNull(3).orEmpty(),
                isEffective = isEffective
            )
        }

    // ---- 考试 ----

    fun parseExams(raw: String, fallbackTerm: String): List<ExamItem> {
        val trimmed = raw.trim()
        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrNull()
        if (element == null) {
            if (trimmed.contains("<tr", ignoreCase = true)) {
                return parseExamsHtml(trimmed, fallbackTerm)
            }
            throw KingoApiException("响应不是合法 JSON", raw)
        }
        if (element is JsonObject) checkEnvelope(element, raw)

        val objects = collectObjects(element) { obj ->
            obj.containsKey("kcmc") && (
                obj.containsKey("kssj") ||
                    obj.containsKey("kssjqs") ||
                    obj.containsKey("Starttime")
                )
        }
        return objects.mapIndexedNotNull { index, obj ->
            val courseName = obj.str("kcmc")
            if (courseName.isBlank()) return@mapIndexedNotNull null
            val rawTime = obj.str("kssj").ifBlank {
                listOf(obj.str("kssjqs"), obj.str("kssjjs"))
                    .filter { it.isNotBlank() }
                    .joinToString(" ~ ")
            }
            val (datePart, timePart) = splitExamDateTime(obj.str("ksrq", "date"), rawTime)
            val term = obj.str("xnxq", "term").ifBlank { fallbackTerm }
            ExamItem(
                id = "${term}_${courseName}_$index",
                term = term,
                courseName = courseName,
                date = datePart,
                timeRange = timePart,
                location = obj.str("ksdd", "jsmc"),
                seatNumber = obj.str("zwh", "seat"),
                examType = obj.str("khfs", "ksfs", "kslb").ifBlank { "期末考试" }
            )
        }
    }

    private fun parseExamsHtml(html: String, fallbackTerm: String): List<ExamItem> =
        parseHtmlTableRows(html).mapIndexedNotNull { index, cols ->
            if (cols.size < 3) return@mapIndexedNotNull null
            val name = cols[0]
            if (name.isBlank() || name.contains("课程") || name.contains("序号")) {
                return@mapIndexedNotNull null
            }
            val (datePart, timePart) = splitExamDateTime("", cols.getOrNull(1).orEmpty())
            ExamItem(
                id = "${fallbackTerm}_${name}_$index",
                term = fallbackTerm,
                courseName = name,
                date = datePart,
                timeRange = timePart,
                location = cols.getOrNull(2).orEmpty(),
                seatNumber = cols.getOrNull(3).orEmpty()
            )
        }

    // ---- 通用辅助 ----

    private fun parseEnvelope(raw: String): JsonObject {
        val trimmed = raw.trim()
        val element = runCatching { json.parseToJsonElement(trimmed) }.getOrElse {
            throw KingoApiException("响应不是合法 JSON", raw, it)
        }
        val root = element as? JsonObject ?: throw KingoApiException("响应不是合法 JSON", raw)
        checkEnvelope(root, raw)
        return root
    }

    private fun checkEnvelope(root: JsonObject, raw: String) {
        val flag = root.str("flag")
        if (flag.isNotBlank() && flag != "0") {
            throw KingoApiException(root.str("msg").ifBlank { "查询失败，请稍后重试" }, raw)
        }
    }

    private fun containsArray(element: JsonElement, key: String): Boolean = when (element) {
        is JsonObject -> element[key] is JsonArray || element.values.any { containsArray(it, key) }
        is JsonArray -> element.any { containsArray(it, key) }
        else -> false
    }

    private fun collectObjects(
        element: JsonElement,
        predicate: (JsonObject) -> Boolean
    ): List<JsonObject> {
        val out = mutableListOf<JsonObject>()
        fun walk(node: JsonElement?) {
            when (node) {
                is JsonObject -> {
                    if (predicate(node)) out += node
                    node.values.forEach { walk(it) }
                }
                is JsonArray -> node.forEach { walk(it) }
                else -> Unit
            }
        }
        walk(element)
        return out.distinctBy { it.toString() }
    }

    private fun JsonObject.str(vararg keys: String): String {
        for (key in keys) {
            val value = this[key]
            if (value is JsonPrimitive) {
                val content = value.contentOrNull?.trim().orEmpty()
                if (content.isNotEmpty() && content != "null") return content
            }
        }
        return ""
    }

    private fun JsonObject.positiveInt(key: String): Int? =
        str(key).toIntOrNull()?.takeIf { it > 0 }

    private fun splitExamDateTime(dateHint: String, combined: String): Pair<String, String> {
        val dateRegex = Regex("\\d{4}[-/.年]\\d{1,2}[-/.月]\\d{1,2}日?")
        val foundDate = dateHint.ifBlank { dateRegex.find(combined)?.value.orEmpty() }
            .replace("年", "-").replace("月", "-").replace("日", "").replace('/', '-').replace('.', '-')
        val normalizedDate = normalizeIsoDate(foundDate)
        val times = Regex("\\d{1,2}:\\d{2}").findAll(combined).map { it.value }.toList()
        val foundTime = when {
            times.size >= 2 && times.first() != times.last() -> "${times.first()}-${times.last()}"
            times.isNotEmpty() -> times.first()
            else -> ""
        }
        return (normalizedDate.ifBlank { combined.ifBlank { "待定" } }) to (foundTime.ifBlank { "待定" })
    }

    private fun normalizeIsoDate(input: String): String {
        val match = Regex("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").find(input.trim()) ?: return input.trim()
        val year = match.groupValues[1]
        val month = match.groupValues[2].padStart(2, '0')
        val day = match.groupValues[3].padStart(2, '0')
        return "$year-$month-$day"
    }

    private fun inferGpaFromScore(score: String): Double {
        val numeric = score.trim().toDoubleOrNull() ?: when (score.trim()) {
            "优秀", "优" -> 95.0
            "良好", "良" -> 85.0
            "中等", "中" -> 75.0
            "及格", "合格", "通过" -> 65.0
            else -> return 0.0
        }
        return if (numeric < 60.0) 0.0 else (((numeric - 50.0) / 10.0) * 10.0).toInt() / 10.0
    }

    private fun parseHtmlTableRows(html: String): List<List<String>> {
        if (!html.contains("<tr", ignoreCase = true)) return emptyList()
        val trRegex = Regex("<tr[^>]*>(.*?)</tr>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val tdRegex = Regex("<t[dh][^>]*>(.*?)</t[dh]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val tagStrip = Regex("<[^>]+>")
        return trRegex.findAll(html).map { tr ->
            tdRegex.findAll(tr.groupValues[1]).map { td ->
                td.groupValues[1]
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace(tagStrip, " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            }.toList()
        }.filter { it.isNotEmpty() }.toList()
    }
}
