# AT Logbook

Aplikasi Android native berbasis **Kotlin** dan **Jetpack Compose (Material 3)** untuk pencatatan logbook kegiatan pemeliharaan dan perbaikan peralatan teknisi **Airport Technology Department** yang terintegrasi dengan **Google Sheets** dan **Google Drive** melalui **Google Apps Script Web App**.

## Fitur Utama

- **Autentikasi & Hak Akses Berbasis Role (`ADMIN` & `USER`)**
  - Login dengan hashing password **SHA-256** serta sinkronisasi akun lintas perangkat melalui tab `USERS` di Google Sheets (dengan fallback Room Database saat offline).
  - Role **`USER`**: mengakses *Input Logbook*, *Riwayat & Sync* (khusus entri miliknya sendiri), *Detail Aktivitas*, *Edit Aktivitas*, dan *Pengaturan* (daftar teknisi default & logout).
  - Role **`ADMIN`**: seluruh akses `USER`, ditambah monitoring riwayat seluruh akun beserta nama penginputnya, tab **Admin** (tambah akun, ganti password, hapus akun, pantau status `Online (Sedang Login)` / `Offline`), serta konfigurasi **Endpoint Web App** & **API Key** di halaman *Pengaturan*.

- **Input Logbook Offline-First**
  - Dropdown **Peralatan** dan **Kategori** yang mendukung pencarian ketik (*searchable*) sekaligus menambah pilihan baru (*creatable*) yang tersimpan di perangkat.
  - Pemilihan waktu kerusakan & selesai via `DatePickerDialog` + `TimePicker` (24 jam) atau tombol cepat **Sekarang**, lengkap dengan kalkulasi otomatis **Estimasi Jam Ops.Terputus**.
  - Input **Dokumentasi Foto** dari Kamera (`FileProvider`) atau Galeri (`PickVisualMedia`), diproses otomatis oleh `ImageProcessor` (orientasi EXIF, maksimal sisi terpanjang `1200px`, kompresi JPEG `< 450 KB`).
  - Multi-select **Petugas / Pelaksana** menggunakan `FilterChip` + input `Petugas Lainnya` dengan format koma & `&`.
  - Antrean lokal di **Room Database** dan sinkronisasi latar belakang otomatis via **WorkManager** (`NetworkType.CONNECTED` & *exponential backoff*).

- **Riwayat, Monitoring, Paginasi & CRUD**
  - Paginasi server & lokal: menampilkan **10 baris terbaru per halaman** dengan navigasi **Prev / Next** dan **Filter Tanggal** (*Dari Tanggal*, *Sampai Tanggal*, *Hari Ini*, *Reset*) untuk menghemat waktu muat dan memori.
  - Halaman **Detail Aktivitas** (rincian lengkap & preview zoom foto) serta **Edit Aktivitas** (memperbarui data lokal maupun baris Google Sheets).
  - Hapus entri tersinkronisasi: menghapus baris di Google Sheets beserta file gambarnya di Google Drive dan otomatis menggeser baris di bawahnya naik ke atas tanpa mengganggu blok tanda tangan laporan.

## Tech Stack

- **Bahasa & SDK**: Kotlin, Min SDK 26 (Android 8.0), Target SDK 35 (Android 15)
- **UI**: Jetpack Compose, Material 3, Navigation Compose
- **Arsitektur**: MVVM (`ViewModel` + `StateFlow`) + Repository Pattern
- **Penyimpanan Lokal**: Room Database (`LogbookEntity`, `UserEntity`), Jetpack DataStore Preferences
- **Background Sync**: WorkManager (`CoroutineWorker`)
- **Networking**: Retrofit 2, OkHttp 4 (timeout 60 detik), Gson
- **Image Loading**: Coil
- **Backend**: Google Apps Script Web App (`apps_script/Code.gs`)

## Struktur Proyek

```text
AT Logbook/
├── app/
│   └── src/
│       ├── main/java/com/atlogbook/app/
│       │   ├── data/local/        # Room entities, DAO, database, DataStore
│       │   ├── data/remote/       # Retrofit API service, DTOs, AppsScriptConfig
│       │   ├── data/repository/   # AuthRepository, LogbookRepository, SettingsRepository
│       │   ├── worker/            # SyncLogbookWorker (WorkManager)
│       │   ├── util/              # ImageProcessor, DateTimeUtils, PasswordUtils, dll.
│       │   ├── ui/components/     # Dropdown searchable, DateTimePicker, Card, Badge
│       │   ├── ui/screens/        # Login, Form, History, Detail, Edit, Admin, Settings
│       │   ├── ui/viewmodel/      # ViewModel & Factory
│       │   └── ui/theme/          # Material 3 Theme & Colors
│       └── test/                  # Unit tests (JUnit)
├── apps_script/
│   └── Code.gs                    # Backend Google Apps Script (Sheets + Drive)
└── rules.md                       # Blueprint arsitektur & kontrak API
```

## Cara Menjalankan & Build

### 1. Setup Backend (Google Apps Script)
1. Buka Google Spreadsheet target laporan, lalu masuk ke **Extensions → Apps Script**.
2. Salin isi [`apps_script/Code.gs`](apps_script/Code.gs) ke editor Apps Script dan sesuaikan `CONFIG.API_KEY` / `CONFIG.SPREADSHEET_ID` bila diperlukan.
3. Klik **Deploy → New deployment → Web app** (*Execute as: Me*, *Who has access: Anyone*), lalu salin URL `/exec` yang dihasilkan.
4. Masukkan URL `/exec` dan API Key ke [`AppsScriptConfig.kt`](app/src/main/java/com/atlogbook/app/data/remote/AppsScriptConfig.kt), atau ubah langsung dari dalam aplikasi melalui menu **Pengaturan** menggunakan akun **`ADMIN`**.

### 2. Build & Install Aplikasi Android
Buka proyek di **Android Studio** dan klik **Run**, atau jalankan lewat terminal dari root direktori proyek:

```powershell
# Menjalankan unit test
.\gradlew.bat testDebugUnitTest

# Build APK debug
.\gradlew.bat assembleDebug

# Build & install langsung ke HP via kabel USB (USB Debugging aktif)
.\gradlew.bat installDebug
```

Output APK debug berada di `app/build/outputs/apk/debug/app-debug.apk`.
