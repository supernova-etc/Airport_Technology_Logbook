// ============================================================================
// KONFIGURASI UTAMA
// ============================================================================
const CONFIG = {
  API_KEY: "SUPER_TEKNIK", // Samakan dengan API Key di aplikasi Android
  SPREADSHEET_ID: "1OAJZKTa1VD_sRejFxVB-wU0XtcsBjP8WdG4DY-06mTo", // ID Google Spreadsheet terbaru (kosongkan jika script terpasang langsung di dalam spreadsheet)
  ROOT_FOLDER_NAME: "DOKUMENTASI_LOGBOOK_AT", // Nama folder utama di Google Drive
  START_DATA_ROW: 12, // Baris pertama data (di bawah header baris 10-11)
  IMAGE_ROW_HEIGHT: 130, // Tinggi baris (px) agar foto terlihat jelas
  EMPTY_ROW_HEIGHT: 21, // Tinggi baris standar setelah data dihapus
  USERS_SHEET_NAME: "USERS" // Nama sheet tersembunyi untuk manajemen akun
};

const NAMA_BULAN = [
  "JANUARI", "FEBRUARI", "MARET", "APRIL", "MEI", "JUNI",
  "JULI", "AGUSTUS", "SEPTEMBER", "OKTOBER", "NOVEMBER", "DESEMBER"
];

// ============================================================================
// ENDPOINT UTAMA (Menerima HTTP POST dari Aplikasi Android)
// ============================================================================
function doPost(e) {
  const lock = LockService.getScriptLock();
  try {
    // Tunggu maksimal 30 detik jika ada teknisi lain yang sedang mengirim bersamaan
    lock.waitLock(30000);

    if (!e || !e.postData || !e.postData.contents) {
      return jsonResponse("error", "Payload kosong atau tidak valid.");
    }

    const data = JSON.parse(e.postData.contents);

    // 1. Validasi API Key
    if (data.apiKey !== CONFIG.API_KEY) {
      return jsonResponse("error", "Unauthorized: API Key tidak sesuai.");
    }

    // Routing berdasarkan action
    const action = (data.action || "create").toString().toLowerCase();
    if (action === "update") {
      return handleUpdateLogbook(data);
    }
    if (action === "delete") {
      return handleDeleteLogbook(data);
    }
    if (action === "list_logbooks") {
      return handleListLogbooks(data);
    }
    if (action === "login") {
      return handleLogin(data);
    }
    if (action === "logout") {
      return handleLogout(data);
    }
    if (action === "heartbeat") {
      return handleHeartbeat(data);
    }
    if (action === "list_users") {
      return handleListUsers();
    }
    if (action === "create_user") {
      return handleCreateUser(data);
    }
    if (action === "change_password") {
      return handleChangePassword(data);
    }
    if (action === "delete_user") {
      return handleDeleteUser(data);
    }

    return handleCreateLogbook(data);

  } catch (err) {
    return jsonResponse("error", "Server Error: " + err.message);
  } finally {
    lock.releaseLock();
  }
}

// Endpoint GET sederhana untuk mengecek apakah Web App aktif
function doGet() {
  return jsonResponse("success", "AT Logbook API aktif dan siap menerima data.");
}

// ============================================================================
// HANDLER TAMBAH DATA (CREATE)
// ============================================================================
function handleCreateLogbook(data) {
  // Validasi field wajib
  if (!data.peralatan || !data.kategori || !data.tglJamKerusakan || !data.tglJamSelesai) {
    return jsonResponse("error", "Data wajib (peralatan, kategori, atau waktu) belum lengkap.");
  }

  // Parsing tanggal kerusakan & selesai ("yyyy-MM-dd HH:mm:ss")
  const tglKerusakan = parseDateTime(data.tglJamKerusakan);
  const tglSelesai = parseDateTime(data.tglJamSelesai);
  if (!tglKerusakan || !tglSelesai) {
    return jsonResponse("error", "Format tanggal tidak valid. Gunakan yyyy-MM-dd HH:mm:ss.");
  }

  // Tentukan nama tab berdasarkan bulan & tahun kejadian (misal: "DESEMBER 2026")
  const bulanStr = NAMA_BULAN[tglKerusakan.getMonth()];
  const tahunStr = tglKerusakan.getFullYear();
  const sheetName = `${bulanStr} ${tahunStr}`;

  const ss = getTargetSpreadsheet();
  const sheet = getOrCreateMonthSheet(ss, sheetName, bulanStr, tahunStr);

  // Upload foto ke Google Drive (jika ada)
  let imageFormula = "-";
  if (data.dokumentasiBase64 && data.dokumentasiBase64.trim() !== "") {
    const fileName = `Logbook_${sanitizeFileName(data.peralatan)}_${Utilities.formatDate(tglKerusakan, ss.getSpreadsheetTimeZone(), "yyyyMMdd_HHmmss")}.jpg`;
    const fileId = saveBase64ImageToDrive(data.dokumentasiBase64, fileName, sheetName);
    // URL direct view agar =IMAGE() dapat merender gambar di dalam sel Google Sheets
    imageFormula = `=IMAGE("https://lh3.googleusercontent.com/d/${fileId}")`;
  }

  // Tentukan baris berikutnya & nomor urut (NO.) otomatis di atas blok tanda tangan
  const bounds = getTableBounds(sheet);
  const nextRow = bounds.nextEmptyRow;
  if (bounds.footerStartRow !== null && nextRow >= bounds.footerStartRow) {
    sheet.insertRowBefore(bounds.footerStartRow);
  }
  const nomorUrut = (nextRow - CONFIG.START_DATA_ROW) + 1;

  // Siapkan data 1 baris sesuai urutan kolom A sampai J (+ K-L untuk nama user penginput)
  const durasiFormula = buildDurationFormula(ss, nextRow);
  const submittedByName = (data.submittedByName || data.submittedByUsername || "-").toString().trim();
  const submittedByUsername = (data.submittedByUsername || "").toString().trim();

  const rowValues = [[
    nomorUrut,                  // A: NO.
    data.peralatan,             // B: PERALATAN
    data.kategori,              // C: KATEGORI
    data.lokasi || "-",         // D: LOKASI
    data.tindakan || "-",       // E: TINDAKAN
    tglKerusakan,               // F: TGL/JAM KERUSAKAN
    tglSelesai,                 // G: TGL/JAM SELESAI
    durasiFormula,              // H: JAM Ops.Terputus
    imageFormula,               // I: DOKUMENTASI
    data.petugas || "-",        // J: PETUGAS / PELAKSANA
    submittedByName,            // K: DIINPUT OLEH (NAMA)
    submittedByUsername         // L: DIINPUT OLEH (USERNAME)
  ]];

  // Pastikan header K & L tercatat rapi di baris 11 bila kosong
  if (!sheet.getRange(11, 11).getValue()) {
    sheet.getRange(11, 11).setValue("DIINPUT OLEH");
  }
  if (!sheet.getRange(11, 12).getValue()) {
    sheet.getRange(11, 12).setValue("USERNAME");
  }

  const targetRange = sheet.getRange(nextRow, 1, 1, 12);
  targetRange.setValues(rowValues);

  // Rapikan format sel A..J (border, alignment, format tanggal, tinggi baris)
  formatLogbookRow(sheet, nextRow);

  // Update status online & aktivitas terakhir user penginput
  if (submittedByUsername !== "") {
    touchUserOnlineStatus(submittedByUsername, true);
  }

  return jsonResponse("success", "Logbook berhasil disimpan.", nextRow);
}

// ============================================================================
// HANDLER AMBIL DATA LOGBOOK TERPAGINASI & FILTER TANGGAL (LIST)
// ============================================================================
function handleListLogbooks(data) {
  const req = data || {};
  const page = Math.max(1, parseInt(req.page, 10) || 1);
  const pageSize = Math.min(50, Math.max(1, parseInt(req.pageSize, 10) || 10));
  const startDate = (req.startDate || "").toString().trim();
  const endDate = (req.endDate || "").toString().trim();
  const filterUsername = (req.username || "").toString().trim().toLowerCase();

  const ss = getTargetSpreadsheet();
  const sheets = ss.getSheets().filter(s => s.getName() !== CONFIG.USERS_SHEET_NAME);
  const tz = ss.getSpreadsheetTimeZone();
  const locale = ss.getSpreadsheetLocale() || "";

  const startYm = startDate.length >= 7 ? startDate.substring(0, 7) : "";
  const endYm = endDate.length >= 7 ? endDate.substring(0, 7) : "";

  const matchedIndex = [];

  for (let s = 0; s < sheets.length; s++) {
    const sheet = sheets[s];
    const sheetYm = parseSheetYearMonth(sheet.getName());
    if (sheetYm !== null) {
      if (startYm && sheetYm < startYm) continue;
      if (endYm && sheetYm > endYm) continue;
    }

    const bounds = getTableBounds(sheet);
    const lastDataRow = bounds.lastDataRow;
    if (lastDataRow < CONFIG.START_DATA_ROW) continue;

    const numRows = lastDataRow - CONFIG.START_DATA_ROW + 1;
    const colVals = sheet.getRange(CONFIG.START_DATA_ROW, 2, numRows, 5).getValues(); // B..F
    const colL = sheet.getLastColumn() >= 12
      ? sheet.getRange(CONFIG.START_DATA_ROW, 12, numRows, 1).getValues()
      : null;

    const fallbackSheetMs = sheetYmToFallbackMs(sheetYm);
    let lastKnownPeralatan = "";

    for (let i = 0; i < numRows; i++) {
      const peralatan = (colVals[i][0] || "").toString().trim();
      const kategori = (colVals[i][1] || "").toString().trim();
      const tindakan = (colVals[i][3] || "").toString().trim();
      const rawTgl = colVals[i][4];

      if (peralatan !== "") {
        lastKnownPeralatan = peralatan;
      }

      // Lewati baris template kosong (yang hanya berisi rumus 0.00 di kolom H atau teks default di kolom J)
      if (!peralatan && !kategori && !tindakan && !rawTgl) continue;

      if (filterUsername !== "") {
        const rowUsername = colL ? (colL[i][0] || "").toString().trim().toLowerCase() : "";
        if (rowUsername !== filterUsername) continue;
      }

      const parsedTgl = parseFlexibleDateTime(rawTgl, tz, sheetYm, locale, fallbackSheetMs);
      const tglStr = parsedTgl.str;
      const dateOnly = parsedTgl.isoDate;

      if (startDate !== "" && (dateOnly === "" || dateOnly < startDate)) continue;
      if (endDate !== "" && (dateOnly === "" || dateOnly > endDate)) continue;

      matchedIndex.push({
        sheet: sheet,
        sheetName: sheet.getName(),
        sheetSortKey: sheetYm || ("0000-" + ("000" + s).slice(-3)),
        rowNumber: CONFIG.START_DATA_ROW + i,
        tglJamKerusakan: tglStr,
        sortTimeMs: parsedTgl.ms,
        fallbackPeralatan: peralatan || lastKnownPeralatan || "-"
      });
    }
  }

  // Urutkan berdasarkan sheet bulan terbaru, lalu nomor baris terbesar ke terkecil
  matchedIndex.sort((a, b) => {
    if (a.sheetSortKey !== b.sheetSortKey) {
      return b.sheetSortKey.localeCompare(a.sheetSortKey);
    }
    return b.rowNumber - a.rowNumber;
  });

  const totalCount = matchedIndex.length;
  const totalPages = Math.max(1, Math.ceil(totalCount / pageSize));
  const safePage = Math.min(page, totalPages);
  const startIdx = (safePage - 1) * pageSize;
  const pageSlice = matchedIndex.slice(startIdx, startIdx + pageSize);

  // Baca 12 kolom lengkap hanya untuk 10 baris di halaman aktif
  const pageLogbooks = pageSlice.map(entry => {
    const sh = entry.sheet;
    const row = entry.rowNumber;
    const maxCol = Math.max(12, sh.getLastColumn());
    const rowRange = sh.getRange(row, 1, 1, maxCol);
    const val = rowRange.getValues()[0];
    const form = rowRange.getFormulas()[0];

    const durasiRaw = val[7];
    const durasiJam = (typeof durasiRaw === "number") ? durasiRaw : parseFloat(durasiRaw);
    const imageUrl = extractImageUrlFromFormula(form[8] || "");
    const submittedByName = (val[10] || "").toString().trim();
    const submittedByUsername = (val[11] || "").toString().trim();
    const parsedSelesai = parseFlexibleDateTime(val[6], tz, null, locale, 0);

    return {
      sheetName: entry.sheetName,
      rowNumber: row,
      peralatan: (val[1] || "").toString().trim() || entry.fallbackPeralatan,
      kategori: (val[2] || "").toString().trim() || "-",
      lokasi: (val[3] || "-").toString().trim(),
      tindakan: (val[4] || "-").toString().trim(),
      tglJamKerusakan: entry.tglJamKerusakan,
      tglJamSelesai: parsedSelesai.str,
      durasiJam: isNaN(durasiJam) ? null : durasiJam,
      imageUrl: imageUrl,
      petugas: (val[9] || "-").toString().trim(),
      submittedByName: submittedByName || submittedByUsername || "Tidak tercatat",
      submittedByUsername: submittedByUsername || null
    };
  });

  return ContentService
    .createTextOutput(JSON.stringify({
      status: "success",
      message: `Halaman ${safePage}/${totalPages} (${totalCount} total data).`,
      page: safePage,
      pageSize: pageSize,
      totalCount: totalCount,
      totalPages: totalPages,
      logbooks: pageLogbooks
    }))
    .setMimeType(ContentService.MimeType.JSON);
}

function parseSheetYearMonth(sheetName) {
  const parts = sheetName.trim().toUpperCase().split(/[\s/]+/);
  if (parts.length !== 2) return null;
  const monthIdx = NAMA_BULAN.indexOf(parts[0]);
  const year = parseInt(parts[1], 10);
  if (monthIdx === -1 || isNaN(year) || parts[1].length !== 4) return null;
  const mm = ("0" + (monthIdx + 1)).slice(-2);
  return `${year}-${mm}`;
}

// ============================================================================
// HANDLER UPDATE / EDIT DATA LOGBOOK
// ============================================================================
function handleUpdateLogbook(data) {
  if (!data.peralatan || !data.kategori || !data.tglJamKerusakan || !data.tglJamSelesai) {
    return jsonResponse("error", "Data wajib (peralatan, kategori, atau waktu) belum lengkap.");
  }

  const tglKerusakan = parseDateTime(data.tglJamKerusakan);
  const tglSelesai = parseDateTime(data.tglJamSelesai);
  if (!tglKerusakan || !tglSelesai) {
    return jsonResponse("error", "Format tanggal tidak valid. Gunakan yyyy-MM-dd HH:mm:ss.");
  }

  const ss = getTargetSpreadsheet();
  let sheet = null;
  if (data.originalSheetName && data.originalSheetName.toString().trim() !== "") {
    sheet = ss.getSheetByName(data.originalSheetName.toString().trim());
  }
  if (!sheet) {
    const refDate = data.originalTglJamKerusakan ? parseDateTime(data.originalTglJamKerusakan) : tglKerusakan;
    const bulanStr = NAMA_BULAN[(refDate || tglKerusakan).getMonth()];
    const tahunStr = (refDate || tglKerusakan).getFullYear();
    sheet = findMonthSheet(ss, `${bulanStr} ${tahunStr}`, bulanStr, tahunStr);
  }
  if (!sheet) {
    return jsonResponse("error", "Sheet tujuan untuk update tidak ditemukan.");
  }

  const bounds = getTableBounds(sheet);
  const lastDataRow = bounds.lastDataRow;
  if (lastDataRow < CONFIG.START_DATA_ROW) {
    return jsonResponse("error", `Tidak ada data pada sheet '${sheet.getName()}'.`);
  }

  let targetRow = parseInt(data.originalRowNumber, 10);
  const origPeralatan = (data.originalPeralatan || "").toString().trim();
  const origTgl = (data.originalTglJamKerusakan || data.tglJamKerusakan).toString().trim();
  const isRowInRange = !isNaN(targetRow) && targetRow >= CONFIG.START_DATA_ROW && targetRow <= lastDataRow;

  if (!isRowInRange || (origPeralatan !== "" && !rowMatchesData(sheet, targetRow, origPeralatan, origTgl))) {
    const matchedRow = findMatchingRow(sheet, CONFIG.START_DATA_ROW, lastDataRow, origPeralatan, origTgl);
    if (matchedRow !== -1) {
      targetRow = matchedRow;
    } else if (!isRowInRange) {
      return jsonResponse("error", `Baris #${data.originalRowNumber} tidak ditemukan pada sheet '${sheet.getName()}'.`);
    }
  }

  const nomorUrut = (targetRow - CONFIG.START_DATA_ROW) + 1;
  const durasiFormula = buildDurationFormula(ss, targetRow);

  sheet.getRange(targetRow, 1, 1, 8).setValues([[
    nomorUrut,
    data.peralatan,
    data.kategori,
    data.lokasi || "-",
    data.tindakan || "-",
    tglKerusakan,
    tglSelesai,
    durasiFormula
  ]]);
  sheet.getRange(targetRow, 10).setValue(data.petugas || "-");

  const imageAction = (data.imageAction || "keep").toString().toLowerCase();
  if (imageAction === "replace" && data.dokumentasiBase64 && data.dokumentasiBase64.trim() !== "") {
    const oldFormula = sheet.getRange(targetRow, 9).getFormula();
    trashDriveImageFromFormula(oldFormula);
    const fileName = `Logbook_${sanitizeFileName(data.peralatan)}_${Utilities.formatDate(tglKerusakan, ss.getSpreadsheetTimeZone(), "yyyyMMdd_HHmmss")}.jpg`;
    const fileId = saveBase64ImageToDrive(data.dokumentasiBase64, fileName, sheet.getName());
    sheet.getRange(targetRow, 9).setValue(`=IMAGE("https://lh3.googleusercontent.com/d/${fileId}")`);
  } else if (imageAction === "remove") {
    const oldFormula = sheet.getRange(targetRow, 9).getFormula();
    trashDriveImageFromFormula(oldFormula);
    sheet.getRange(targetRow, 9).setValue("-");
  }

  formatLogbookRow(sheet, targetRow);

  return jsonResponse("success", `Data logbook baris #${targetRow} berhasil diperbarui.`, targetRow);
}

// ============================================================================
// HANDLER HAPUS DATA & GESER BARIS KE ATAS (DELETE)
// ============================================================================
function handleDeleteLogbook(data) {
  if (!data.tglJamKerusakan) {
    return jsonResponse("error", "Tanggal kerusakan wajib dikirim untuk menentukan sheet.");
  }

  const tglKerusakan = parseDateTime(data.tglJamKerusakan);
  if (!tglKerusakan) {
    return jsonResponse("error", "Format tglJamKerusakan tidak valid.");
  }

  const bulanStr = NAMA_BULAN[tglKerusakan.getMonth()];
  const tahunStr = tglKerusakan.getFullYear();
  const sheetName = `${bulanStr} ${tahunStr}`;

  const ss = getTargetSpreadsheet();
  const sheet = findMonthSheet(ss, sheetName, bulanStr, tahunStr);
  if (!sheet) {
    return jsonResponse("error", `Sheet '${sheetName}' tidak ditemukan.`);
  }

  const bounds = getTableBounds(sheet);
  const lastDataRow = bounds.lastDataRow;
  if (lastDataRow < CONFIG.START_DATA_ROW) {
    return jsonResponse("error", `Tidak ada data pada sheet '${sheetName}'.`);
  }

  let targetRow = parseInt(data.rowNumber, 10);
  const peralatanQuery = (data.peralatan || "").toString().trim();

  // Validasi kecocokan baris; jika bergeser, cari berdasarkan peralatan + tglJamKerusakan
  const isRowInRange = !isNaN(targetRow) && targetRow >= CONFIG.START_DATA_ROW && targetRow <= lastDataRow;
  if (!isRowInRange || (peralatanQuery !== "" && !rowMatchesData(sheet, targetRow, peralatanQuery, data.tglJamKerusakan))) {
    const matchedRow = findMatchingRow(sheet, CONFIG.START_DATA_ROW, lastDataRow, peralatanQuery, data.tglJamKerusakan);
    if (matchedRow !== -1) {
      targetRow = matchedRow;
    } else if (!isRowInRange) {
      return jsonResponse("error", `Baris #${data.rowNumber} tidak ditemukan pada sheet '${sheetName}'.`);
    }
  }

  // Hapus/trash file foto di Google Drive milik baris yang dihapus (jika ada)
  const deletedDocFormula = sheet.getRange(targetRow, 9).getFormula();
  trashDriveImageFromFormula(deletedDocFormula);

  // Jika yang dihapus bukan baris terakhir, naikkan semua baris di bawahnya ke atas
  if (targetRow < lastDataRow) {
    const numRowsToMove = lastDataRow - targetRow;
    const srcRange = sheet.getRange(targetRow + 1, 1, numRowsToMove, 12);
    const srcValues = srcRange.getValues();
    const srcFormulas = srcRange.getFormulas();

    const shiftedRows = [];
    for (let i = 0; i < numRowsToMove; i++) {
      const destRowNum = targetRow + i;
      const nomorUrut = (destRowNum - CONFIG.START_DATA_ROW) + 1;
      const durasiFormula = buildDurationFormula(ss, destRowNum);
      const docFormula = srcFormulas[i][8];
      const docCell = (docFormula && docFormula !== "") ? docFormula : (srcValues[i][8] || "-");

      shiftedRows.push([
        nomorUrut,        // A: NO. diperbarui berurutan
        srcValues[i][1],  // B: PERALATAN
        srcValues[i][2],  // C: KATEGORI
        srcValues[i][3],  // D: LOKASI
        srcValues[i][4],  // E: TINDAKAN
        srcValues[i][5],  // F: TGL/JAM KERUSAKAN
        srcValues[i][6],  // G: TGL/JAM SELESAI
        durasiFormula,    // H: JAM Ops.Terputus (referensi baris diperbarui)
        docCell,          // I: DOKUMENTASI (formula =IMAGE dipertahankan)
        srcValues[i][9],  // J: PETUGAS / PELAKSANA
        srcValues[i][10], // K: DIINPUT OLEH (NAMA)
        srcValues[i][11]  // L: DIINPUT OLEH (USERNAME)
      ]);
    }

    sheet.getRange(targetRow, 1, numRowsToMove, 12).setValues(shiftedRows);
    for (let i = 0; i < numRowsToMove; i++) {
      formatLogbookRow(sheet, targetRow + i);
    }
  }

  // Kosongkan baris paling bawah karena datanya sudah dipindahkan ke atas (tetap jaga border/tinggi template)
  const emptyBottomRange = sheet.getRange(lastDataRow, 1, 1, 12);
  emptyBottomRange.clearContent();
  if (bounds.footerStartRow === null) {
    sheet.getRange(lastDataRow, 1, 1, 10).setBorder(false, false, false, false, false, false);
    sheet.setRowHeight(lastDataRow, CONFIG.EMPTY_ROW_HEIGHT);
  }

  return jsonResponse(
    "success",
    `Baris #${targetRow} pada sheet '${sheetName}' berhasil dihapus dan baris di bawahnya telah dinaikkan.`,
    targetRow
  );
}

// ============================================================================
// HANDLER AUTENTIKASI, STATUS ONLINE & MANAJEMEN USER
// ============================================================================
function getOrCreateUsersSheet() {
  const ss = getTargetSpreadsheet();
  let sheet = ss.getSheetByName(CONFIG.USERS_SHEET_NAME);
  if (!sheet) {
    sheet = ss.insertSheet(CONFIG.USERS_SHEET_NAME);
    sheet.getRange(1, 1, 1, 6).setValues([[
      "USERNAME", "FULL_NAME", "PASSWORD_HASH", "ROLE", "IS_ONLINE", "LAST_ACTIVE"
    ]]);
    sheet.getRange(1, 1, 1, 6).setFontWeight("bold");
    sheet.appendRow(["admin", "Administrator AT", sha256Hex("admin123"), "ADMIN", "OFFLINE", ""]);
    sheet.hideSheet();
  } else {
    const h1 = (sheet.getRange(1, 1).getValue() || "").toString().trim();
    const h2 = (sheet.getRange(1, 2).getValue() || "").toString().trim();
    if (h1 === "username" && h2 === "passwordHash") {
      // Migrasi otomatis dari format USERS lama 3 kolom (['username','passwordHash','role'])
      const lastRow = sheet.getLastRow();
      const legacyRows = lastRow >= 2 ? sheet.getRange(2, 1, lastRow - 1, 3).getValues() : [];
      const migrated = legacyRows
        .filter(r => r[0] && r[0].toString().trim() !== "")
        .map(r => {
          const uname = r[0].toString().trim();
          const roleUpper = (r[2] || "USER").toString().trim().toUpperCase() === "ADMIN" ? "ADMIN" : "USER";
          const rawHash = (r[1] || "").toString().trim();
          const isHex64 = /^[0-9a-f]{64}$/i.test(rawHash);
          const finalHash = isHex64 ? rawHash : sha256Hex(uname === "admin" ? "admin123" : "1234");
          const fullName = uname === "admin" ? "Administrator AT" : uname;
          return [uname, fullName, finalHash, roleUpper, "OFFLINE", ""];
        });
      sheet.clearContents();
      sheet.getRange(1, 1, 1, 6).setValues([[
        "USERNAME", "FULL_NAME", "PASSWORD_HASH", "ROLE", "IS_ONLINE", "LAST_ACTIVE"
      ]]);
      sheet.getRange(1, 1, 1, 6).setFontWeight("bold");
      if (migrated.length > 0) {
        sheet.getRange(2, 1, migrated.length, 6).setValues(migrated);
      } else {
        sheet.appendRow(["admin", "Administrator AT", sha256Hex("admin123"), "ADMIN", "OFFLINE", ""]);
      }
      sheet.hideSheet();
    } else {
      // Pastikan kolom 5 & 6 tersedia pada sheet USERS lama 4 kolom
      if (!sheet.getRange(1, 5).getValue()) {
        sheet.getRange(1, 5).setValue("IS_ONLINE").setFontWeight("bold");
      }
      if (!sheet.getRange(1, 6).getValue()) {
        sheet.getRange(1, 6).setValue("LAST_ACTIVE").setFontWeight("bold");
      }
    }
  }
  return sheet;
}

function readAllUsers(sheet) {
  const lastRow = sheet.getLastRow();
  if (lastRow < 2) return [];
  const tz = getSpreadsheetTimeZone();
  const rows = sheet.getRange(2, 1, lastRow - 1, 6).getValues();
  return rows
    .filter(r => r[0] && r[0].toString().trim() !== "")
    .map((r, idx) => {
      const onlineVal = (r[4] || "").toString().trim().toUpperCase();
      const isOnline = onlineVal === "ONLINE" || onlineVal === "TRUE";
      const lastActiveAt = formatCellDateTime(r[5], tz);
      return {
        rowIndex: idx + 2,
        username: r[0].toString().trim(),
        fullName: (r[1] || r[0]).toString().trim(),
        passwordHash: (r[2] || "").toString().trim(),
        role: (r[3] || "USER").toString().trim().toUpperCase(),
        isOnline: isOnline,
        lastActiveAt: lastActiveAt || null
      };
    });
}

function touchUserOnlineStatus(username, isOnline) {
  const sheet = getOrCreateUsersSheet();
  const users = readAllUsers(sheet);
  const found = users.find(u => u.username.toLowerCase() === username.toLowerCase());
  if (!found) return null;

  const nowStr = Utilities.formatDate(new Date(), getSpreadsheetTimeZone(), "yyyy-MM-dd HH:mm:ss");
  sheet.getRange(found.rowIndex, 5).setValue(isOnline ? "ONLINE" : "OFFLINE");
  sheet.getRange(found.rowIndex, 6).setValue(nowStr);
  found.isOnline = isOnline;
  found.lastActiveAt = nowStr;
  return found;
}

function handleLogin(data) {
  const username = (data.username || "").toString().trim();
  const passwordHash = (data.passwordHash || "").toString().trim();
  if (!username || !passwordHash) {
    return jsonAuthResponse("error", "Username dan password wajib diisi.");
  }

  const sheet = getOrCreateUsersSheet();
  const users = readAllUsers(sheet);
  const found = users.find(u => u.username.toLowerCase() === username.toLowerCase());
  if (!found) {
    return jsonAuthResponse("error", `Username '${username}' tidak ditemukan.`);
  }
  if (found.passwordHash !== passwordHash) {
    return jsonAuthResponse("error", "Password salah.");
  }

  const updated = touchUserOnlineStatus(found.username, true) || found;
  return jsonAuthResponse("success", "Login berhasil.", {
    username: updated.username,
    fullName: updated.fullName,
    passwordHash: updated.passwordHash,
    role: updated.role,
    isOnline: true,
    lastActiveAt: updated.lastActiveAt
  });
}

function handleLogout(data) {
  const username = (data.username || "").toString().trim();
  if (!username) {
    return jsonAuthResponse("error", "Username wajib diisi.");
  }
  touchUserOnlineStatus(username, false);
  return jsonAuthResponse("success", "Logout tercatat.");
}

function handleHeartbeat(data) {
  const username = (data.username || "").toString().trim();
  if (!username) {
    return jsonAuthResponse("error", "Username wajib diisi.");
  }
  const updated = touchUserOnlineStatus(username, true);
  if (!updated) {
    return jsonAuthResponse("error", `Akun '${username}' tidak ditemukan.`);
  }
  return jsonAuthResponse("success", "Status online diperbarui.", {
    username: updated.username,
    fullName: updated.fullName,
    passwordHash: updated.passwordHash,
    role: updated.role,
    isOnline: true,
    lastActiveAt: updated.lastActiveAt
  });
}

function handleListUsers() {
  const sheet = getOrCreateUsersSheet();
  const users = readAllUsers(sheet).map(u => ({
    username: u.username,
    fullName: u.fullName,
    passwordHash: u.passwordHash,
    role: u.role,
    isOnline: u.isOnline,
    lastActiveAt: u.lastActiveAt
  }));
  return jsonAuthResponse("success", "Daftar user dimuat.", null, users);
}

function handleCreateUser(data) {
  const username = (data.username || "").toString().trim();
  const fullName = (data.fullName || username).toString().trim();
  const passwordHash = (data.passwordHash || "").toString().trim();
  const role = ((data.role || "USER").toString().trim().toUpperCase() === "ADMIN") ? "ADMIN" : "USER";

  if (!username || !passwordHash) {
    return jsonAuthResponse("error", "Username dan password wajib diisi.");
  }

  const sheet = getOrCreateUsersSheet();
  const users = readAllUsers(sheet);
  if (users.some(u => u.username.toLowerCase() === username.toLowerCase())) {
    return jsonAuthResponse("error", `Username '${username}' sudah terdaftar.`);
  }

  sheet.appendRow([username, fullName, passwordHash, role, "OFFLINE", ""]);
  return jsonAuthResponse("success", `Akun '${username}' berhasil dibuat.`, {
    username: username,
    fullName: fullName,
    passwordHash: passwordHash,
    role: role,
    isOnline: false,
    lastActiveAt: null
  });
}

function handleChangePassword(data) {
  const username = (data.username || "").toString().trim();
  const passwordHash = (data.passwordHash || "").toString().trim();
  if (!username || !passwordHash) {
    return jsonAuthResponse("error", "Username dan password baru wajib diisi.");
  }

  const sheet = getOrCreateUsersSheet();
  const users = readAllUsers(sheet);
  const found = users.find(u => u.username.toLowerCase() === username.toLowerCase());
  if (!found) {
    return jsonAuthResponse("error", `Akun '${username}' tidak ditemukan.`);
  }

  sheet.getRange(found.rowIndex, 3).setValue(passwordHash);
  return jsonAuthResponse("success", `Password untuk '${found.username}' berhasil diperbarui.`);
}

function handleDeleteUser(data) {
  const username = (data.username || "").toString().trim();
  if (!username) {
    return jsonAuthResponse("error", "Username wajib diisi.");
  }

  const sheet = getOrCreateUsersSheet();
  const users = readAllUsers(sheet);
  const found = users.find(u => u.username.toLowerCase() === username.toLowerCase());
  if (!found) {
    return jsonAuthResponse("error", `Akun '${username}' tidak ditemukan.`);
  }

  const adminCount = users.filter(u => u.role === "ADMIN").length;
  if (found.role === "ADMIN" && adminCount <= 1) {
    return jsonAuthResponse("error", "Minimal harus ada 1 akun ADMIN.");
  }

  sheet.deleteRow(found.rowIndex);
  return jsonAuthResponse("success", `Akun '${found.username}' berhasil dihapus.`);
}

function sha256Hex(text) {
  const digest = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, text, Utilities.Charset.UTF_8);
  return digest.map(b => {
    const v = (b < 0) ? b + 256 : b;
    return ("0" + v.toString(16)).slice(-2);
  }).join("");
}

function jsonAuthResponse(status, message, user = null, users = null) {
  const payload = { status: status, message: message };
  if (user !== null) payload.user = user;
  if (users !== null) payload.users = users;
  return ContentService
    .createTextOutput(JSON.stringify(payload))
    .setMimeType(ContentService.MimeType.JSON);
}

// ============================================================================
// FUNGSI BANTUAN (HELPER)
// ============================================================================

function getSpreadsheetTimeZone() {
  return getTargetSpreadsheet().getSpreadsheetTimeZone();
}

function getTargetSpreadsheet() {
  if (CONFIG.SPREADSHEET_ID && CONFIG.SPREADSHEET_ID.trim() !== "") {
    return SpreadsheetApp.openById(CONFIG.SPREADSHEET_ID.trim());
  }
  return SpreadsheetApp.getActiveSpreadsheet();
}

function sheetYmToFallbackMs(sheetYm) {
  if (!sheetYm || sheetYm.length < 7) return 0;
  const parts = sheetYm.split("-");
  const y = parseInt(parts[0], 10);
  const m = parseInt(parts[1], 10);
  if (isNaN(y) || isNaN(m)) return 0;
  return new Date(y, m - 1, 1, 0, 0, 0).getTime();
}

function parseFlexibleDateTime(val, tz, sheetYm, locale, fallbackMs) {
  if (!val) {
    return { ms: fallbackMs || 0, str: "", isoDate: "" };
  }
  if (val instanceof Date) {
    const formatted = Utilities.formatDate(val, tz, "yyyy-MM-dd HH:mm:ss");
    const ms = val.getFullYear() < 2000 ? (fallbackMs || val.getTime()) : val.getTime();
    return {
      ms: ms,
      str: formatted,
      isoDate: formatted.substring(0, 10)
    };
  }

  const raw = val.toString().trim();
  if (!raw || raw === "-") {
    return { ms: fallbackMs || 0, str: raw, isoDate: "" };
  }

  const isIdLocale = (locale || "").toLowerCase().startsWith("id");
  const formats = isIdLocale
    ? [
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd",
        "d/M/yyyy H:mm:ss", "d/M/yyyy H:mm", "d/M/yyyy",
        "M/d/yyyy H:mm:ss", "M/d/yyyy H:mm", "M/d/yyyy",
        "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm", "dd-MM-yyyy"
      ]
    : [
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd",
        "M/d/yyyy H:mm:ss", "M/d/yyyy H:mm", "M/d/yyyy",
        "d/M/yyyy H:mm:ss", "d/M/yyyy H:mm", "d/M/yyyy",
        "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm", "dd-MM-yyyy"
      ];

  let firstParsed = null;
  for (let i = 0; i < formats.length; i++) {
    try {
      const d = Utilities.parseDate(raw, tz, formats[i]);
      if (d && !isNaN(d.getTime())) {
        const formatted = Utilities.formatDate(d, tz, "yyyy-MM-dd HH:mm:ss");
        const parsedObj = { ms: d.getTime(), str: formatted, isoDate: formatted.substring(0, 10) };
        if (!sheetYm || parsedObj.isoDate.substring(0, 7) === sheetYm) {
          return parsedObj;
        }
        if (!firstParsed) firstParsed = parsedObj;
      }
    } catch (e) {
      // Coba format berikutnya
    }
  }

  if (firstParsed) return firstParsed;
  return { ms: fallbackMs || 0, str: raw, isoDate: "" };
}

function formatCellDateTime(val, tz) {
  if (!val) return "";
  if (val instanceof Date) {
    return Utilities.formatDate(val, tz, "yyyy-MM-dd HH:mm:ss");
  }
  return val.toString().trim();
}

function extractImageUrlFromFormula(formula) {
  if (!formula || typeof formula !== "string") return null;
  const match = formula.match(/=IMAGE\("([^"]+)"\)/i);
  return match ? match[1] : null;
}

function rowMatchesData(sheet, row, peralatan, tglJamKerusakanStr) {
  const rowPeralatan = (sheet.getRange(row, 2).getValue() || "").toString().trim();
  if (rowPeralatan !== peralatan) return false;

  const rowDateVal = sheet.getRange(row, 6).getValue();
  if (rowDateVal instanceof Date) {
    const formatted = Utilities.formatDate(rowDateVal, getSpreadsheetTimeZone(), "yyyy-MM-dd HH:mm:ss");
    if (formatted === tglJamKerusakanStr.trim()) return true;
  }
  return rowPeralatan === peralatan;
}

function findMatchingRow(sheet, startRow, lastRow, peralatan, tglJamKerusakanStr) {
  if (!peralatan) return -1;
  const numRows = lastRow - startRow + 1;
  if (numRows <= 0) return -1;

  const values = sheet.getRange(startRow, 2, numRows, 5).getValues(); // B..F
  const tz = getSpreadsheetTimeZone();

  for (let i = 0; i < values.length; i++) {
    const rowPeralatan = (values[i][0] || "").toString().trim();
    if (rowPeralatan !== peralatan) continue;

    const rowDateVal = values[i][4]; // Col F
    if (rowDateVal instanceof Date) {
      const formatted = Utilities.formatDate(rowDateVal, tz, "yyyy-MM-dd HH:mm:ss");
      if (formatted.substring(0, 16) === tglJamKerusakanStr.trim().substring(0, 16)) {
        return startRow + i;
      }
    }
  }
  return -1;
}

function trashDriveImageFromFormula(formula) {
  if (!formula || typeof formula !== "string") return;
  const match = formula.match(/\/d\/([a-zA-Z0-9_-]+)/);
  if (match && match[1]) {
    try {
      DriveApp.getFileById(match[1]).setTrashed(true);
    } catch (e) {
      // Abaikan jika file sudah dihapus atau tidak memiliki akses
    }
  }
}

function buildDurationFormula(ss, row) {
  const locale = (ss.getSpreadsheetLocale() || "").toLowerCase();
  if (locale.startsWith("id")) {
    return `=IF(OR(F${row}="";G${row}="");0;ROUND((G${row}-F${row})*24;2))`;
  }
  return `=IF(OR(F${row}="",G${row}=""),0,ROUND((G${row}-F${row})*24,2))`;
}

function findMonthSheet(ss, sheetName, bulanStr, tahunStr) {
  let sheet = ss.getSheetByName(sheetName);
  if (sheet) return sheet;

  const candidates = [
    `${bulanStr} ${tahunStr}`.toUpperCase(),
    `${bulanStr}/${tahunStr}`.toUpperCase(),
    bulanStr.toUpperCase()
  ];
  const allSheets = ss.getSheets().filter(s => s.getName() !== CONFIG.USERS_SHEET_NAME);
  for (let i = 0; i < allSheets.length; i++) {
    const nameUpper = allSheets[i].getName().trim().toUpperCase();
    if (candidates.indexOf(nameUpper) !== -1) {
      return allSheets[i];
    }
  }
  return null;
}

function getOrCreateMonthSheet(ss, sheetName, bulanStr, tahunStr) {
  let sheet = findMonthSheet(ss, sheetName, bulanStr, tahunStr);
  if (sheet) return sheet;

  // Jika tab bulan baru belum ada, duplikasi dari tab logbook terakhir (abaikan sheet USERS)
  const sheets = ss.getSheets().filter(s => s.getName() !== CONFIG.USERS_SHEET_NAME);
  const templateSheet = sheets[sheets.length - 1];
  sheet = templateSheet.copyTo(ss).setName(sheetName);

  // Hapus data lama mulai dari baris 12 sampai sebelum blok tanda tangan pada tab baru
  const bounds = getTableBounds(sheet);
  const clearEndRow = bounds.footerStartRow !== null ? bounds.footerStartRow - 1 : sheet.getMaxRows();
  if (clearEndRow >= CONFIG.START_DATA_ROW) {
    sheet.getRange(CONFIG.START_DATA_ROW, 1, clearEndRow - CONFIG.START_DATA_ROW + 1, 12).clearContent();
  }

  // Perbarui keterangan BULAN / TAHUN di sel C7 (format sesuai template: ": DESEMBER/2026")
  sheet.getRange("C7").setValue(`: ${bulanStr}/${tahunStr}`);
  return sheet;
}

function getTableBounds(sheet) {
  const lastRow = sheet.getLastRow();
  if (lastRow < CONFIG.START_DATA_ROW) {
    return {
      tableEndRow: CONFIG.START_DATA_ROW - 1,
      footerStartRow: null,
      nextEmptyRow: CONFIG.START_DATA_ROW,
      lastDataRow: CONFIG.START_DATA_ROW - 1
    };
  }

  const numRows = lastRow - CONFIG.START_DATA_ROW + 1;
  const values = sheet.getRange(CONFIG.START_DATA_ROW, 1, numRows, 10).getValues();

  let footerStartRow = null;
  for (let i = 0; i < values.length; i++) {
    const colA = (values[i][0] || "").toString().trim();
    const colB = (values[i][1] || "").toString().trim();
    const colC = (values[i][2] || "").toString().trim();
    const colE = (values[i][4] || "").toString().trim();
    const colF = values[i][5];
    const colH = (values[i][7] || "").toString().trim();
    const colI = (values[i][8] || "").toString().trim();

    const rowText = (colB + " " + colE + " " + colH + " " + colI).toLowerCase();
    const isSignatureKeyword =
      colA === "" && colC === "" && !colF && (
        rowText.indexOf("mengetahui") !== -1 ||
        rowText.indexOf("dibuat oleh") !== -1 ||
        rowText.indexOf("department head") !== -1 ||
        rowText.indexOf("division head") !== -1 ||
        rowText.indexOf("makassar,") !== -1
      );

    if (isSignatureKeyword) {
      footerStartRow = CONFIG.START_DATA_ROW + i;
      break;
    }
  }

  const tableEndRow = footerStartRow !== null ? footerStartRow - 1 : lastRow;
  let lastDataRow = CONFIG.START_DATA_ROW - 1;
  const maxIdx = tableEndRow - CONFIG.START_DATA_ROW;

  for (let i = 0; i <= maxIdx; i++) {
    const colB = (values[i][1] || "").toString().trim();
    const colC = (values[i][2] || "").toString().trim();
    const colE = (values[i][4] || "").toString().trim();
    const colF = values[i][5];
    if (colB !== "" || colC !== "" || colE !== "" || colF) {
      lastDataRow = CONFIG.START_DATA_ROW + i;
    }
  }

  return {
    tableEndRow: tableEndRow,
    footerStartRow: footerStartRow,
    nextEmptyRow: lastDataRow + 1,
    lastDataRow: lastDataRow
  };
}

function saveBase64ImageToDrive(base64Str, fileName, monthFolderName) {
  // Bersihkan prefix data URI jika ada (misal: "data:image/jpeg;base64,")
  const cleanBase64 = base64Str.includes(",") ? base64Str.split(",")[1] : base64Str;
  const decodedBytes = Utilities.base64Decode(cleanBase64);
  const blob = Utilities.newBlob(decodedBytes, "image/jpeg", fileName);

  const rootFolder = getOrCreateFolder(DriveApp.getRootFolder(), CONFIG.ROOT_FOLDER_NAME);
  const monthFolder = getOrCreateFolder(rootFolder, monthFolderName);

  const file = monthFolder.createFile(blob);
  // Beri akses lihat publik agar fungsi =IMAGE() di Google Sheets bisa memuat foto
  file.setSharing(DriveApp.Access.ANYONE_WITH_LINK, DriveApp.Permission.VIEW);

  return file.getId();
}

function getOrCreateFolder(parentFolder, folderName) {
  const folders = parentFolder.getFoldersByName(folderName);
  if (folders.hasNext()) {
    return folders.next();
  }
  return parentFolder.createFolder(folderName);
}

function formatLogbookRow(sheet, row) {
  const range = sheet.getRange(row, 1, 1, 10);
  range.setBorder(true, true, true, true, true, true, "#000000", SpreadsheetApp.BorderStyle.SOLID);
  range.setVerticalAlignment("middle");
  range.setWrap(true);
  range.setFontSize(12);

  // Perataan horizontal per kolom
  sheet.getRange(row, 1).setHorizontalAlignment("center"); // NO.
  sheet.getRange(row, 3, 1, 2).setHorizontalAlignment("center"); // KATEGORI & LOKASI
  sheet.getRange(row, 6, 1, 3).setHorizontalAlignment("center"); // TGL & JAM Ops
  sheet.getRange(row, 9, 1, 2).setHorizontalAlignment("center"); // DOKUMENTASI & PETUGAS

  // Format tampilan tanggal/jam & angka desimal durasi (sesuai format M/d/yyyy H:mm pada sheet baru)
  sheet.getRange(row, 6, 1, 2).setNumberFormat("M/d/yyyy H:mm");
  sheet.getRange(row, 8).setNumberFormat("0.00");

  sheet.setRowHeight(row, CONFIG.IMAGE_ROW_HEIGHT);
}

function parseDateTime(dateTimeStr) {
  // Mengubah "yyyy-MM-dd HH:mm:ss" menjadi Date object sesuai zona waktu Spreadsheet
  const trimmed = dateTimeStr.trim();
  const tz = getSpreadsheetTimeZone();
  try {
    return Utilities.parseDate(trimmed, tz, "yyyy-MM-dd HH:mm:ss");
  } catch (e) {
    try {
      return Utilities.parseDate(trimmed, tz, "yyyy-MM-dd HH:mm");
    } catch (e2) {
      return null;
    }
  }
}

function sanitizeFileName(text) {
  return text.replace(/[^a-zA-Z0-9_-]/g, "_").substring(0, 30);
}

function jsonResponse(status, message, rowNumber = null) {
  const payload = { status: status, message: message };
  if (rowNumber !== null) payload.rowNumber = rowNumber;
  return ContentService
    .createTextOutput(JSON.stringify(payload))
    .setMimeType(ContentService.MimeType.JSON);
}
