Proyek aplikasi Android native menggunakan Kotlin dan Jetpack Compose (Material 3) bernama "AT Logbook" untuk pencatatan logbook kegiatan teknisi Elektronika Bandara (Airport Technology Department) yang terintegrasi dengan Google Apps Script Web App.

### 1. Tech Stack & Arsitektur
- Bahasa: Kotlin, Min SDK 26, Target SDK 35.
- UI: Jetpack Compose + Material 3 + Navigation Compose:
  - Layar Login (`LoginScreen`) sebelum masuk ke navigasi utama.
  - Bottom Navigation role `USER`: `"Input Logbook"`, `"Riwayat & Sync"` (khusus riwayat milik akun tersebut), `"Pengaturan"`.
  - Bottom Navigation role `ADMIN`: `"Input Logbook"`, `"Riwayat & Sync"` (monitoring seluruh akun), `"Admin"`, `"Pengaturan"`.
  - Kedua role juga memiliki layar `"Detail Aktivitas"` (`LogbookDetailScreen`) dan `"Edit Aktivitas"` (`EditLogbookScreen`).
- Arsitektur: MVVM (`ViewModel` + `StateFlow`) dengan Repository pattern (`AppContainer`).
- Database Lokal (Offline-First): Room Database (`AppDatabase` versi 3 dengan `LogbookEntity` & `UserEntity`, migrasi `MIGRATION_1_2` dan `MIGRATION_2_3`).
- Background Sync: WorkManager (`CoroutineWorker`) dengan `NetworkType.CONNECTED` dan `BackoffPolicy.EXPONENTIAL`.
- Networking: Retrofit + OkHttp + Gson (timeout 60 detik untuk upload gambar).
- Koneksi Google Apps Script: Nilai default disimpan di `AppsScriptConfig.kt` (`SCRIPT_URL` & `API_KEY`), dan khusus role `ADMIN` dapat mengubahnya melalui layar Pengaturan (`SettingsDataStore`).
- Penyimpanan Konfigurasi & Sesi: Jetpack DataStore Preferences (`scriptUrl`, `apiKey`, `defaultTechnicians`, `customEquipments`, `customCategories`, serta sesi login `username`, `fullName`, dan `role`).
- Image Loading: Coil.

### 2. Struktur Data & Kontrak JSON API
Aplikasi mengirim HTTP POST (JSON) ke `scriptUrl` aktif (`SettingsDataStore` dengan fallback default `AppsScriptConfig.SCRIPT_URL`) menuju `apps_script/Code.gs`:

1. **Tambah Logbook (`action`: `"create"` atau tanpa `action`)**:
```json
{
  "apiKey": "SUPER_TEKNIK",
  "peralatan": "string",
  "kategori": "string",
  "lokasi": "string",
  "tindakan": "string",
  "tglJamKerusakan": "yyyy-MM-dd HH:mm:ss",
  "tglJamSelesai": "yyyy-MM-dd HH:mm:ss",
  "petugas": "string",
  "dokumentasiBase64": "string",
  "submittedByUsername": "string",
  "submittedByName": "string"
}
```
- Data disimpan ke kolom `A..J` serta nama & username penginput pada kolom `K..L`.

2. **Edit / Update Logbook (`action`: `"update"`)**:
```json
{
  "action": "update",
  "apiKey": "SUPER_TEKNIK",
  "originalRowNumber": 173,
  "originalSheetName": "DESEMBER 2026",
  "originalPeralatan": "string",
  "originalTglJamKerusakan": "yyyy-MM-dd HH:mm:ss",
  "peralatan": "string",
  "kategori": "string",
  "lokasi": "string",
  "tindakan": "string",
  "tglJamKerusakan": "yyyy-MM-dd HH:mm:ss",
  "tglJamSelesai": "yyyy-MM-dd HH:mm:ss",
  "petugas": "string",
  "imageAction": "keep | replace | remove",
  "dokumentasiBase64": "string"
}
```

3. **Monitoring & Riwayat Terpaginasi (`action`: `"list_logbooks"`)**:
- Menerima parameter `page` (default `1`), `pageSize` (default `10`), `startDate` (`yyyy-MM-dd`), `endDate` (`yyyy-MM-dd`), dan `username` (kosong untuk `ADMIN`, diisi untuk `USER`).
- Server hanya membaca indeks ringan dan mengambil 12 kolom lengkap untuk **maksimal 10 baris** pada halaman aktif (diurutkan berdasarkan sheet bulan terbaru lalu nomor baris terbesar ke terkecil, dengan filter tetap berdasarkan tanggal), sehingga hemat bandwidth dan memori.

4. **Hapus Baris Logbook & Geser Baris ke Atas (`action`: `"delete"`)**:
```json
{
  "action": "delete",
  "apiKey": "SUPER_TEKNIK",
  "rowNumber": 12,
  "tglJamKerusakan": "yyyy-MM-dd HH:mm:ss",
  "peralatan": "string"
}
```
- Menghapus baris target di Google Sheets (serta memindahkan file Drive terkait ke Trash), menggeser seluruh baris di bawahnya naik 1 baris ke atas (termasuk kolom `K..L`), memperbarui `NO.` dan formula durasi kolom `H`, mempertahankan formula `=IMAGE(...)` kolom `I`, serta mengosongkan baris paling bawah.

5. **Autentikasi, Status Online & Manajemen User (`action`: `"login"`, `"logout"`, `"heartbeat"`, `"list_users"`, `"create_user"`, `"change_password"`, `"delete_user"`)**:
- Password dikirim dan disimpan dalam bentuk hash SHA-256 (`PasswordUtils.kt` & `sha256Hex` di `Code.gs`) pada tab tersembunyi `"USERS"` (`USERNAME`, `FULL_NAME`, `PASSWORD_HASH`, `ROLE`, `IS_ONLINE`, `LAST_ACTIVE`) dan disinkronkan ke Room Database lokal (`UserEntity`).

### 3. Spesifikasi Detail Fitur & UI
A. **Sistem Login, Status Online & Role (`LoginScreen`, `AdminScreen`, `AuthRepository`)**:
- Mendukung 2 role: `ADMIN` dan `USER`.
- Akun admin default awal: `admin` / `admin123` (role `ADMIN`, otomatis di-seed jika belum ada admin).
- Role `USER`: mengakses `"Input Logbook"`, `"Riwayat & Sync"` (hanya menampilkan riwayat yang diinput oleh akunnya sendiri + detail aktivitas), dan `"Pengaturan"` (info akun, tombol Logout, status koneksi Apps Script, dan daftar teknisi default).
- Role `ADMIN`: seluruh fitur `USER` dengan `"Riwayat & Sync"` yang memonitor seluruh inputan dari semua akun beserta nama penginput, ditambah tab `"Admin"` (`AdminScreen`) untuk manajemen user (tambah user `USER`/`ADMIN`, ganti password, hapus user, serta indikator status `Online (Sedang Login)` / `Offline` dan waktu aktif terakhir).

B. **Layar Input Logbook (`LogbookFormScreen`)**:
- Field `Peralatan`: `SearchableCreatableDropdown` dengan pencarian ketik, 31 pilihan default, serta kemampuan menambah & menyimpan peralatan baru.
- Field `Kategori`: `SearchableCreatableDropdown` dengan pencarian ketik, 14 pilihan default, serta kemampuan menambah & menyimpan kategori baru.
- Field `Lokasi`: `OutlinedTextField` wajib diisi.
- Field `Tindakan` (`minLines = 4`), `Tgl/Jam Kerusakan` & `Tgl/Jam Selesai` (`DatePickerDialog` + `TimePicker` + tombol `"Sekarang"` + kalkulasi `Estimasi Jam Ops.Terputus`), `Dokumentasi Foto` (1 foto via Kamera / Galeri diproses `ImageProcessor.kt` maks. `1200px` dan `< 450 KB`), dan `Petugas / Pelaksana` (`FlowRow` `FilterChip` + `Petugas Lainnya`).
- Tombol `"Simpan & Kirim Logbook"`: menyimpan entitas ke Room beserta identitas user penginput (`submittedByUsername`, `submittedByName`) dan menjadwalkan `OneTimeWorkRequest` pada WorkManager.

C. **Layar Riwayat, Monitoring, Filter Tanggal, Paginasi & Detail (`HistoryScreen`, `LogbookDetailScreen`)**:
- Default hanya memuat dan menampilkan **10 baris data terbaru** per halaman.
- Dilengkapi **Filter Tanggal** di bagian atas (`Dari Tanggal`, `Sampai Tanggal`, `Hari Ini`, `Reset`) dan **Page Navigation** (`Prev` / `Next` + indikator `Halaman X / Y`) di bagian bawah.
- Untuk `ADMIN`: menampilkan seluruh entri dari Google Sheets (semua akun) digabung dengan entri lokal `PENDING`/`UPLOADING`/`FAILED`, lengkap dengan nama user penginput, badge status, dan `rowNumber`.
- Untuk `USER`: hanya menampilkan entri milik akun yang sedang login (`submittedByUsername`).
- Mengklik item membuka `LogbookDetailScreen` yang menampilkan rincian lengkap aktivitas, nama penginput, foto dokumentasi ukuran penuh, status sync, serta tombol `Edit Aktivitas`, `Retry`, dan `Hapus Logbook`.
- Fitur Edit (`EditLogbookScreen`) tersedia untuk `USER` dan `ADMIN` (mengubah data lokal yang belum sync maupun memperbarui baris di Google Sheets via `action: "update"`).

D. **Layar Pengaturan (`SettingsScreen`)**:
- Menampilkan info akun login dan tombol `"Logout"`, serta manajemen daftar teknisi default.
- Untuk role `USER`: menampilkan status koneksi otomatis tanpa opsi edit endpoint/API Key.
- Khusus role `ADMIN`: tersedia form untuk mengubah, menyimpan, dan me-reset **`Endpoint Web App (URL)`** dan **`API Key`** di DataStore.

### 4. Struktur Package & Proyek
- Package aplikasi Android: `data/local`, `data/remote`, `data/repository`, `worker`, `util`, `ui/screens`, `ui/viewmodel`, `ui/components`, `ui/theme`.
- Script backend Google Apps Script: `apps_script/Code.gs`.
- `AndroidManifest.xml` menyertakan permission `INTERNET`, `ACCESS_NETWORK_STATE`, `CAMERA`, serta konfigurasi `FileProvider` (`res/xml/file_paths.xml`).
