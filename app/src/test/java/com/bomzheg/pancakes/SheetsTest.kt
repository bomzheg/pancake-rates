package com.bomzheg.pancakes

import org.junit.Assert.assertEquals
import org.junit.Test

class SheetsTest {
    private val db = Db(
        batches = listOf(
            Batch(1734681600000, "2026-12-20", 4, 520, 100, 600, 600, listOf(Extra("счастье", "10"), Extra("корица"))),
            Batch(1734768000000, "2026-12-21", 3, 500, 0, 500, 600),
        ),
        ratings = listOf(
            Rating(1734681600000, "Ника", mapOf(1L to 4, 2L to 7, 3L to 4)),
            Rating(1734768000000, "Юрий", mapOf(1L to 5, 2L to 5, 3L to 6)),
        ),
    ).let { it.copy(questions = it.questions + Question(4, "Старый вопрос", 10, active = false, style = Style.SCALE) + Question(5, "Сладость", 5, style = Style.STARS)) }
        .let { it.copy(ratings = it.ratings + Rating(1734768000000, "Агата", mapOf(1L to 3, 2L to 2, 3L to 1, 4L to 9, 5L to 2))) }

    // Simulates what the Apps Script returns: everything as display strings.
    private fun asStrings(m: Map<String, List<List<Any>>>) = m.mapValues { (_, rows) -> rows.map { r -> r.map { it.toString() } } }

    @Test fun roundTrip() {
        val back = Sheets.fromSheets(asStrings(Sheets.toSheets(db)), Db(sheetUrl = "u"))
        assertEquals(db.copy(sheetUrl = "u"), back)
    }

    @Test fun toleratesUserEdits() {
        val s = asStrings(Sheets.toSheets(db)).toMutableMap()
        // user added a column to ratings, blank rows, numbers formatted as "4.0", and an unrelated sheet
        s[Sheets.RATINGS] = s[Sheets.RATINGS]!!.mapIndexed { i, r -> r + (if (i == 0) "Мой комментарий" else "вкусно") } + listOf(listOf("", ""))
        s[Sheets.BATCHES] = s[Sheets.BATCHES]!!.map { r -> r.map { if (it == "4") "4.0" else it } }
        s["Анализ"] = listOf(listOf("x"))
        assertEquals(db, Sheets.fromSheets(s, Db()))
    }
}
