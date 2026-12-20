// Pancake rates sync. Paste into Extensions → Apps Script of your Google Sheet,
// then Deploy → New deployment → Web app (Execute as: Me, Who has access: Anyone)
// and paste the web app URL into the app.
// Only the sheets below are rewritten; any other sheets you add are left alone.
const SHEETS = ['Партии', 'Оценки', 'Вопросы'];

function doGet() {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const tz = ss.getSpreadsheetTimeZone();
  const out = {};
  SHEETS.forEach(name => {
    const sh = ss.getSheetByName(name);
    out[name] = sh ? sh.getDataRange().getValues().map(row => row.map(v =>
      v instanceof Date ? Utilities.formatDate(v, tz, 'yyyy-MM-dd') : String(v))) : [];
  });
  return json(out);
}

function doPost(e) {
  const data = JSON.parse(e.postData.contents);
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  SHEETS.forEach(name => {
    const rows = data[name];
    if (!rows) return;
    // Clear in place (not delete) so formulas in other sheets keep their references.
    const sh = ss.getSheetByName(name) || ss.insertSheet(name);
    sh.clearContents();
    if (!rows.length) return;
    const range = sh.getRange(1, 1, rows.length, rows[0].length);
    range.setNumberFormats(rows.map(r => r.map(v => typeof v === 'number' ? '0' : '@')));
    range.setValues(rows);
    sh.setFrozenRows(1);
  });
  return json({ ok: true });
}

function json(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
