# pancake-rates

Android app (Kotlin, Jetpack Compose) for collecting family feedback on pancake batches.

- **New batch**: date, recipe (default 4 eggs, 520 g flour, 600 g milk, 600 g water), protein replaces flour 1:1 up to ⅕ of total flour, extra ingredients/details with suggestions from past batches.
- **Rate**: pick a name (or type a new one, with suggestions), answer the active questions.
- **Questions**: add/remove questions (scale 1–5 stars or 1–10). Removed questions keep their past answers in results.
- **Results**: table of all ratings; share as CSV or copy as tab-separated text to paste into Google Sheets.
- **Google Sheets sync**: export/import via a small Apps Script bound to your spreadsheet ([`app/src/main/assets/Code.gs`](app/src/main/assets/Code.gs), setup steps are in the app). Only the sheets «Партии», «Оценки», «Вопросы» are rewritten; add your own analysis sheets freely. Import replaces the data on the phone.

Data is stored locally in `db.json` inside the app's private files.

Build: `./gradlew assembleDebug` (needs Android SDK; set `sdk.dir` in `local.properties`).
