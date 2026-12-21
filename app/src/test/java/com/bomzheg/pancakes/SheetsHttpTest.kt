package com.bomzheg.pancakes

import kotlinx.serialization.json.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

/** Fake Apps Script web app: POST/GET on /exec answer 302 to /echo, which serves the result. */
class SheetsHttpTest {
    private var stored: JsonObject = JsonObject(emptyMap())
    private var pending = ""
    private val server = ServerSocket(0)
    private val base = "http://127.0.0.1:${server.localPort}"

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                s.use {
                    val input = s.getInputStream().buffered()
                    fun line() = generateSequence { input.read().takeIf { it >= 0 } }
                        .takeWhile { it != '\n'.code }.map { it.toByte() }.toList().toByteArray().decodeToString().trimEnd('\r')
                    val (method, path) = line().split(" ")
                    val headers = generateSequence { line().takeIf { it.isNotEmpty() } }.toList()
                    val len = headers.find { it.startsWith("Content-Length:", true) }?.substringAfter(":")?.trim()?.toInt() ?: 0
                    val body = ByteArray(len).also { b -> var r = 0; while (r < len) r += input.read(b, r, len - r) }.decodeToString()
                    val (status, extra, out) = when (path) {
                        "/exec" -> {
                            pending = if (method == "POST") {
                                stored = Json.parseToJsonElement(body).jsonObject; """{"ok":true}"""
                            } else stored.toString()
                            Triple("302 Found", "Location: $base/echo\r\n", "")
                        }
                        "/echo" -> Triple("200 OK", "", pending)
                        else -> Triple("200 OK", "", "<html><body>Sign in to continue</body></html>")
                    }
                    val bytes = out.toByteArray()
                    s.getOutputStream().write("HTTP/1.1 $status\r\n${extra}Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray() + bytes)
                }
            }
        }
    }

    @After fun stop() = server.close()

    @Test fun exportThenImport() {
        val db = Db(
            batches = listOf(Batch(1, "2026-12-20", 4, 520, 0, 600, 600, listOf(Extra("счастье", "10")))),
            ratings = listOf(Rating(1, "Ника", mapOf(1L to 5, 2L to 5, 3L to 5))),
        )
        Sheets.export("$base/exec", db)
        assertEquals(db, Sheets.import("$base/exec", Db()))
    }

    @Test fun loginPageGivesReadableError() {
        val e = runCatching { Sheets.import("$base/login", Db()) }.exceptionOrNull()
        assertEquals("HTTP 200: Sign in to continue", e?.message)
    }
}
