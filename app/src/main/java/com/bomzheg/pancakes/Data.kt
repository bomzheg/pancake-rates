package com.bomzheg.pancakes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class Extra(val name: String, val value: String = "")

@Serializable
data class Batch(
    val id: Long,
    val date: String,
    val eggs: Int,
    val flour: Int, // total flour, grams; protein is part of it
    val protein: Int,
    val milk: Int,
    val water: Int,
    val extras: List<Extra> = emptyList(),
) {
    fun recipe() = buildString {
        append("$eggs яиц, мука ${flour - protein}г")
        if (protein > 0) append(" + протеин ${protein}г")
        append(", молоко ${milk}г, вода ${water}г")
    }
}

enum class Style(val label: String, val max: Int) {
    STARS("Звёзды 1–5", 5), DONENESS("Прожарка 1–10", 10), THICKNESS("Толщина 1–10", 10), SCALE("Шкала 1–10", 10)
}

@Serializable
data class Question(val id: Long, val text: String, val max: Int, val active: Boolean = true, val style: Style? = null) {
    /** Questions saved before [style] existed get it from their id/scale. */
    val kind get() = style ?: when {
        max <= 5 -> Style.STARS
        id == 2L -> Style.DONENESS
        id == 3L -> Style.THICKNESS
        else -> Style.SCALE
    }
}

@Serializable
data class Rating(val batchId: Long, val name: String, val answers: Map<Long, Int>)

@Serializable
data class Db(
    val batches: List<Batch> = emptyList(),
    val questions: List<Question> = listOf(
        Question(1, "Оцените общее качество блинчиков", 5, style = Style.STARS),
        Question(2, "Оцените прожарку, где 1 - сырые, 5 идеальные, 10 подгорелые", 10, style = Style.DONENESS),
        Question(3, "Оцените толщину, где 1 слишком тонкие, 5 идеальные, 10 слишком толстые", 10, style = Style.THICKNESS),
    ),
    val ratings: List<Rating> = emptyList(),
    val sheetUrl: String = "",
) {
    val activeQuestions get() = questions.filter { it.active }
    val names get() = (DEFAULT_NAMES + ratings.map { it.name }).distinct()
    val extraNames get() = batches.flatMap { b -> b.extras.map { it.name } }.distinct()

    /** Header + one row per rating; includes removed questions that still have answers. */
    fun table(): List<List<String>> {
        val qs = questions.filter { q -> q.active || ratings.any { q.id in it.answers } }
        val header = listOf("Дата", "Рецепт", "Детали", "Имя") + qs.map { it.text }
        val rows = ratings.mapNotNull { r ->
            val b = batches.find { it.id == r.batchId } ?: return@mapNotNull null
            listOf(b.date, b.recipe(), b.extras.joinToString("; ") { "${it.name} ${it.value}".trim() }, r.name) +
                qs.map { r.answers[it.id]?.toString() ?: "" }
        }
        return listOf(header) + rows.reversed()
    }

    companion object {
        val DEFAULT_NAMES = listOf("Анна", "Ника", "Алиса", "Агата", "Юрий")
    }
}

class Store(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    var db by mutableStateOf(
        runCatching { json.decodeFromString<Db>(file.readText()) }.getOrDefault(Db())
    )
        private set

    fun update(f: (Db) -> Db) {
        db = f(db)
        file.writeText(json.encodeToString(db))
    }
}
