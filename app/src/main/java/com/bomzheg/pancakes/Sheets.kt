package com.bomzheg.pancakes

import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL

/**
 * Maps the app data to three sheets ("Партии", "Оценки", "Вопросы") and back.
 * The layout is analysis-friendly: one column per extra ingredient and per question.
 */
object Sheets {
    const val BATCHES = "Партии"
    const val RATINGS = "Оценки"
    const val QUESTIONS = "Вопросы"
    private val BATCH_COLS = listOf("ID", "Дата", "Яйца", "Мука всего", "Протеин", "Молоко", "Вода")
    private const val RATING_FIXED = 3 // ID партии, Дата, Имя
    private const val PRESENT = "+" // marks an extra with no amount

    fun toSheets(db: Db): Map<String, List<List<Any>>> {
        val extras = db.extraNames
        val batches = listOf(BATCH_COLS + extras) + db.batches.map { b ->
            listOf<Any>(b.id, b.date, b.eggs, b.flour, b.protein, b.milk, b.water) +
                extras.map { n -> b.extras.find { it.name == n }?.let { it.value.ifEmpty { PRESENT } } ?: "" }
        }
        val qs = db.questions.filter { q -> q.active || db.ratings.any { q.id in it.answers } }
        val ratings = listOf(listOf("ID партии", "Дата", "Имя") + qs.map { it.text }) + db.ratings.map { r ->
            listOf<Any>(r.batchId, db.batches.find { it.id == r.batchId }?.date ?: "", r.name) +
                qs.map { q -> r.answers[q.id] ?: "" }
        }
        val questions = listOf(listOf("ID", "Вопрос", "Макс", "Активен", "Стиль")) + db.questions.map {
            listOf<Any>(it.id, it.text, it.max, if (it.active) "да" else "нет", it.kind.name)
        }
        return mapOf(BATCHES to batches, RATINGS to ratings, QUESTIONS to questions)
    }

    fun fromSheets(sheets: Map<String, List<List<String>>>, current: Db): Db {
        fun rows(name: String) = sheets[name].orEmpty().filter { r -> r.any { it.isNotBlank() } }
        fun num(s: String?) = s?.trim()?.replace(',', '.')?.toDoubleOrNull()?.toLong()

        val qRows = rows(QUESTIONS).drop(1)
        val questions = if (qRows.isEmpty()) current.questions else qRows.mapNotNull { r ->
            val id = num(r.getOrNull(0)) ?: return@mapNotNull null
            Question(
                id, r.getOrElse(1) { "" }, num(r.getOrNull(2))?.toInt() ?: 10,
                active = r.getOrNull(3)?.trim() != "нет",
                style = Style.entries.find { it.name == r.getOrNull(4)?.trim() },
            )
        }

        val bRows = rows(BATCHES)
        val extraNames = bRows.firstOrNull().orEmpty().drop(BATCH_COLS.size)
        val batches = bRows.drop(1).mapNotNull { r ->
            fun int(i: Int) = num(r.getOrNull(i))?.toInt() ?: 0
            Batch(
                id = num(r.getOrNull(0)) ?: return@mapNotNull null,
                date = r.getOrElse(1) { "" }, eggs = int(2), flour = int(3), protein = int(4), milk = int(5), water = int(6),
                extras = extraNames.mapIndexedNotNull { i, n ->
                    val v = r.getOrNull(BATCH_COLS.size + i)?.trim().orEmpty()
                    if (v.isEmpty() || n.isBlank()) null else Extra(n, if (v == PRESENT) "" else v)
                },
            )
        }

        val rRows = rows(RATINGS)
        // Columns whose header doesn't match a question (e.g. added by hand) are ignored.
        val qByCol = rRows.firstOrNull().orEmpty().mapIndexedNotNull { i, h ->
            if (i < RATING_FIXED) null else questions.find { it.text == h }?.let { i to it.id }
        }
        val ratings = rRows.drop(1).mapNotNull { r ->
            Rating(
                batchId = num(r.getOrNull(0)) ?: return@mapNotNull null,
                name = r.getOrElse(2) { "" },
                answers = qByCol.mapNotNull { (i, id) -> num(r.getOrNull(i))?.let { id to it.toInt() } }.toMap(),
            )
        }
        return current.copy(batches = batches, ratings = ratings, questions = questions)
    }

    /** Blocking; call off the main thread. */
    fun export(url: String, db: Db) {
        val body = buildJsonObject {
            toSheets(db).forEach { (name, rows) ->
                put(name, JsonArray(rows.map { r -> JsonArray(r.map { if (it is Number) JsonPrimitive(it) else JsonPrimitive(it.toString()) }) }))
            }
        }.toString()
        val res = request(url, body)
        check(Json.parseToJsonElement(res).jsonObject["ok"]?.jsonPrimitive?.boolean == true) { res.take(300) }
    }

    /** Blocking; call off the main thread. */
    fun import(url: String, current: Db): Db {
        val obj = Json.parseToJsonElement(request(url, null)).jsonObject
        val sheets = obj.mapValues { (_, v) -> v.jsonArray.map { r -> r.jsonArray.map { it.jsonPrimitive.content } } }
        return fromSheets(sheets, current)
    }

    /** Apps Script answers POST with a redirect that must be fetched with GET. */
    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 90_000 // Apps Script can take a while on a cold start
    }

    private fun request(url: String, postBody: String?): String {
        var conn = open(url)
        if (postBody != null) {
            conn.instanceFollowRedirects = false
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(postBody.toByteArray()) }
            if (conn.responseCode in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                conn = open(location ?: error("redirect without Location"))
            }
        }
        try {
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            // A login or error page instead of JSON usually means the deployment isn't "Anyone" or the script failed.
            if (code !in 200..299 || !text.trimStart().startsWith("{")) {
                error("HTTP $code: " + text.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(300))
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}
