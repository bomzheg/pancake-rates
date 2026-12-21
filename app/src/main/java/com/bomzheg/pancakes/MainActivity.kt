package com.bomzheg.pancakes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

sealed interface Screen {
    data object Home : Screen
    data object NewBatch : Screen
    data class BatchView(val id: Long) : Screen
    /** [index] into Db.ratings when editing an existing rating. */
    data class Rate(val batchId: Long, val index: Int? = null) : Screen
    data object Questions : Screen
    data object Results : Screen
    data object Sheets : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val store = Store(File(filesDir, "db.json"))
        setContent {
            MaterialTheme(colorScheme = PancakeColors) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) { App(store) }
            }
        }
    }
}

@Composable
fun App(store: Store) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    val db = store.db
    BackHandler(screen != Screen.Home) {
        screen = when (val s = screen) {
            is Screen.Rate -> Screen.BatchView(s.batchId)
            Screen.Sheets -> Screen.Results
            else -> Screen.Home
        }
    }
    when (val s = screen) {
        Screen.Home -> HomeScreen(db, go = { screen = it })
        Screen.NewBatch -> NewBatchScreen(db) { b ->
            store.update { it.copy(batches = it.batches + b) }
            screen = Screen.BatchView(b.id)
        }
        is Screen.BatchView -> BatchScreen(
            db, s.id,
            rate = { screen = Screen.Rate(s.id, it) },
            delete = {
                store.update { d -> d.copy(batches = d.batches.filter { it.id != s.id }, ratings = d.ratings.filter { it.batchId != s.id }) }
                screen = Screen.Home
            },
        )
        is Screen.Rate -> RateScreen(db, s.index?.let { db.ratings[it] }) { name, answers ->
            val r = Rating(s.batchId, name, answers)
            store.update { d ->
                d.copy(ratings = s.index?.let { i -> d.ratings.toMutableList().also { it[i] = r } } ?: (d.ratings + r))
            }
            screen = Screen.BatchView(s.batchId)
        }
        Screen.Questions -> QuestionsScreen(db, store::update)
        Screen.Results -> ResultsScreen(db) { screen = Screen.Sheets }
        Screen.Sheets -> SheetsScreen(db, store::update)
    }
}

@Composable
fun Page(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
fun HomeScreen(db: Db, go: (Screen) -> Unit) = Page("🥞 Блинчики") {
    Button({ go(Screen.NewBatch) }, Modifier.fillMaxWidth()) { Text("Новая партия") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ go(Screen.Results) }, Modifier.weight(1f)) { Text("Результаты") }
        OutlinedButton({ go(Screen.Questions) }, Modifier.weight(1f)) { Text("Вопросы") }
    }
    db.batches.reversed().forEach { b ->
        val n = db.ratings.count { it.batchId == b.id }
        Card(onClick = { go(Screen.BatchView(b.id)) }, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("${b.date} · оценок: $n", fontWeight = FontWeight.Bold)
                Text(b.recipe(), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) =
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() }) }, modifier,
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )

/** Text field that suggests previously used values. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuggestField(label: String, value: String, suggestions: List<String>, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val matches = suggestions.filter { it.contains(value, ignoreCase = true) && it != value }
    ExposedDropdownMenuBox(expanded && matches.isNotEmpty(), { expanded = it }, modifier) {
        OutlinedTextField(
            value, { onChange(it); expanded = true },
            Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
            label = { Text(label) }, singleLine = true,
        )
        ExposedDropdownMenu(expanded && matches.isNotEmpty(), { expanded = false }) {
            matches.forEach { m -> DropdownMenuItem({ Text(m) }, { onChange(m); expanded = false }) }
        }
    }
}

@Composable
fun NewBatchScreen(db: Db, save: (Batch) -> Unit) = Page("Новая партия") {
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var eggs by remember { mutableStateOf("4") }
    var flour by remember { mutableStateOf("520") }
    var protein by remember { mutableStateOf("0") }
    var milk by remember { mutableStateOf("600") }
    var water by remember { mutableStateOf("600") }
    val extras = remember { mutableStateListOf<Extra>() }

    val maxProtein = (flour.toIntOrNull() ?: 0) / 5
    val proteinOk = (protein.toIntOrNull() ?: 0) <= maxProtein

    OutlinedTextField(date, { date = it }, Modifier.fillMaxWidth(), label = { Text("Дата") }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("Яйца, шт", eggs, { eggs = it }, Modifier.weight(1f))
        NumberField("Мука всего, г", flour, { flour = it }, Modifier.weight(1f))
    }
    OutlinedTextField(
        protein, { v -> protein = v.filter { it.isDigit() } }, Modifier.fillMaxWidth(),
        label = { Text("Из них протеин, г (до $maxProtein)") }, singleLine = true, isError = !proteinOk,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("Молоко, г", milk, { milk = it }, Modifier.weight(1f))
        NumberField("Вода, г", water, { water = it }, Modifier.weight(1f))
    }
    Text("Доп. ингредиенты и детали", fontWeight = FontWeight.Bold)
    extras.forEachIndexed { i, e ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SuggestField("Что", e.name, db.extraNames, { extras[i] = e.copy(name = it) }, Modifier.weight(1f))
            OutlinedTextField(e.value, { extras[i] = e.copy(value = it) }, Modifier.weight(0.7f), label = { Text("Сколько") }, singleLine = true)
            TextButton({ extras.removeAt(i) }) { Text("✕") }
        }
    }
    OutlinedButton({ extras.add(Extra("")) }) { Text("+ Добавить") }
    Button(
        {
            save(Batch(
                id = System.currentTimeMillis(), date = date,
                eggs = eggs.toIntOrNull() ?: 0, flour = flour.toIntOrNull() ?: 0, protein = protein.toIntOrNull() ?: 0,
                milk = milk.toIntOrNull() ?: 0, water = water.toIntOrNull() ?: 0,
                extras = extras.filter { it.name.isNotBlank() }.map { Extra(it.name.trim(), it.value.trim()) },
            ))
        },
        Modifier.fillMaxWidth(), enabled = proteinOk,
    ) { Text("Сохранить") }
}

@Composable
fun BatchScreen(db: Db, id: Long, rate: (Int?) -> Unit, delete: () -> Unit) {
    val b = db.batches.find { it.id == id } ?: return
    Page("Партия ${b.date}") {
        Text(b.recipe())
        b.extras.forEach { Text("• ${it.name} ${it.value}") }
        Button({ rate(null) }, Modifier.fillMaxWidth()) { Text("Оценить") }
        db.ratings.forEachIndexed { i, r ->
            if (r.batchId != id) return@forEachIndexed
            Card(onClick = { rate(i) }, Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.Bold)
                        Text(db.questions.filter { it.id in r.answers }.joinToString(", ") { "${r.answers[it.id]}/${it.max}" })
                    }
                    Text("✎", style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        var confirm by remember { mutableStateOf(false) }
        TextButton({ if (confirm) delete() else confirm = true }) { Text(if (confirm) "Точно удалить?" else "Удалить партию") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RateScreen(db: Db, initial: Rating?, save: (String, Map<Long, Int>) -> Unit) = Page(if (initial == null) "Оценка" else "Изменить оценку") {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    val answers = remember { mutableStateMapOf<Long, Int>().apply { initial?.let { putAll(it.answers) } } }

    Text("Ваше имя", fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        db.names.forEach { n -> FilterChip(name == n, { name = n }, { Text(n) }) }
    }
    SuggestField("Другое имя", name, db.names, { name = it }, Modifier.fillMaxWidth())

    db.activeQuestions.forEach { q ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(q.text, fontWeight = FontWeight.Bold)
                Rater(q, answers[q.id] ?: 0) { answers[q.id] = it }
            }
        }
    }
    Button(
        { save(name.trim(), answers.toMap()) }, Modifier.fillMaxWidth(),
        enabled = name.isNotBlank() && db.activeQuestions.all { it.id in answers },
    ) { Text("Готово") }
}

@Composable
fun QuestionsScreen(db: Db, update: ((Db) -> Db) -> Unit) = Page("Вопросы") {
    db.activeQuestions.forEach { q ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${q.text} · ${q.kind.label}", Modifier.weight(1f))
            TextButton({ update { d -> d.copy(questions = d.questions.map { if (it.id == q.id) it.copy(active = false) else it }) } }) { Text("✕") }
        }
    }
    var text by remember { mutableStateOf("") }
    var style by remember { mutableStateOf(Style.STARS) }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Новый вопрос") })
    Style.entries.forEach { st ->
        Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(style == st, { style = st }); Text(st.label) }
    }
    Button(
        {
            update { d -> d.copy(questions = d.questions + Question((d.questions.maxOfOrNull { it.id } ?: 0) + 1, text.trim(), style.max, style = style)) }
            text = ""
        },
        enabled = text.isNotBlank(),
    ) { Text("Добавить") }
}

@Composable
fun ResultsScreen(db: Db, openSheets: () -> Unit) {
    val ctx = LocalContext.current
    val table = db.table()
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Результаты", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Button(openSheets, Modifier.fillMaxWidth()) { Text("Google Таблицы: экспорт / импорт") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ shareCsv(ctx, table) }) { Text("Поделиться CSV") }
            OutlinedButton({ copyForSheets(ctx, table) }) { Text("Копировать для Таблиц") }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())) {
            table.forEachIndexed { i, row ->
                Row {
                    row.forEachIndexed { j, cell ->
                        Text(
                            cell, Modifier.width(if (j == 1) 220.dp else if (j < 4) 110.dp else 90.dp).padding(4.dp),
                            fontWeight = if (i == 0) FontWeight.Bold else null,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
fun SheetsScreen(db: Db, update: ((Db) -> Db) -> Unit) = Page("Google Таблицы") {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(db.sheetUrl) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmImport by remember { mutableStateOf(false) }
    fun run(label: String, block: suspend () -> Unit) {
        busy = true; status = "$label…"
        scope.launch {
            status = runCatching { block() }
                .fold({ "$label: готово" }, { "Ошибка: ${it.message}" })
            busy = false
        }
    }

    Text(
        "Настройка (один раз, удобнее с компьютера):\n" +
            "1. Создайте Google Таблицу → Расширения → Apps Script.\n" +
            "2. Вставьте туда скрипт (кнопка ниже) и сохраните.\n" +
            "3. Начать развертывание → Новое развертывание → Веб-приложение. " +
            "Запуск от имени: меня, доступ: все.\n" +
            "4. Вставьте URL веб-приложения сюда.\n\n" +
            "Приложение перезаписывает только листы «Партии», «Оценки» и «Вопросы» — " +
            "свои листы для анализа добавляйте смело, но эти три не редактируйте."
    )
    OutlinedButton({
        val script = ctx.assets.open("Code.gs").bufferedReader().readText()
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, script), "Скрипт"))
    }) { Text("Поделиться скриптом") }
    OutlinedTextField(
        url, { v -> url = v.trim(); update { it.copy(sheetUrl = v.trim()) } }, Modifier.fillMaxWidth(),
        label = { Text("URL веб-приложения") }, singleLine = true,
    )
    val ready = url.startsWith("https://") && !busy
    Button({ run("Экспорт") { withContext(Dispatchers.IO) { Sheets.export(url, db) } } }, Modifier.fillMaxWidth(), enabled = ready) {
        Text("Экспорт в таблицу")
    }
    OutlinedButton(
        {
            if (!confirmImport) confirmImport = true
            else {
                confirmImport = false
                run("Импорт") {
                    val new = withContext(Dispatchers.IO) { Sheets.import(url, db) }
                    update { new }
                }
            }
        },
        Modifier.fillMaxWidth(), enabled = ready,
    ) { Text(if (confirmImport) "Заменить данные в телефоне данными из таблицы?" else "Импорт из таблицы") }
    if (status.isNotEmpty()) Text(status)
}

private fun csv(table: List<List<String>>) =
    table.joinToString("\n") { row -> row.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" } }

private fun shareCsv(ctx: Context, table: List<List<String>>) {
    val file = File(ctx.cacheDir, "pancakes.csv").apply { writeText("\uFEFF" + csv(table)) }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType("text/csv")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Экспорт"))
}

/** Tab-separated text pastes straight into Google Sheets as cells. */
private fun copyForSheets(ctx: Context, table: List<List<String>>) {
    val tsv = table.joinToString("\n") { row -> row.joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ') } }
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("pancakes", tsv))
    Toast.makeText(ctx, "Скопировано — вставьте в Google Таблицу", Toast.LENGTH_SHORT).show()
}
