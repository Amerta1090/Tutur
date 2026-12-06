# PRD — **Tutur** (`id.tutur.app`, Offline Android TTS Book Reader)

## 1. Visi & Masalah
Membaca buku di HP sering terasa membosankan atau cepat kehilangan fokus. **Tutur** adalah aplikasi pembaca buku Android **100% offline** yang memadukan teks buku yang nyaman di mata dengan suara TTS Bahasa Indonesia yang natural, mengalir tanpa lag, dan tersinkronisasi dengan highlight teks.

## 2. Target Pengguna & Konteks Penggunaan
- Pembaca buku digital (EPUB, PDF teks, TXT) berbahasa Indonesia.
- Membaca sambil mendengarkan audio (immersive reading) untuk meningkatkan fokus, atau mendengarkan dengan layar mati (komuter, menjelang tidur).
- Perangkat: Android 9+ (API 28+), 100% offline setelah unduh model suara 1x.

## 3. Stack Teknologi & Strategi Komputasi
- **App Framework:** **Android Native — Kotlin + Jetpack Compose (Material 3)**
  - *Alasan:* Integrasi langsung ke `sherpa-onnx` JNI, kontrol low-level `AudioTrack`, dan `ForegroundService` tanpa overhead bridge Flutter.
- **TTS Engine:** `sherpa-onnx` + Piper `vits-piper-id_ID-news_tts-medium` (Primary) + Android `TextToSpeech` (Fallback).
- **Database Lokal:** Room (buku, bab, posisi baca terakhir, bookmark) + DataStore (preferensi tampilan & speed).
- **Parser Buku:**
  - `TXT`: Native Kotlin stream.
  - `EPUB`: Lightweight ZIP + Jsoup HTML parser (ponytail: hindari SDK raksasa).
  - `PDF`: `PdfBox-Android` (ekstraksi teks saja, tanpa render halaman berat).
- **Offload Komputasi Berat (Zero Local Emulator):**
  - **Build APK:** GitHub Actions (CI Ubuntu runner dengan Gradle cache) untuk build cloud, atau Gradle CLI ringan tanpa emulator.
  - **Testing & UI Verification:** HP Android fisik via USB (`adb install`, `adb logcat`, `adb exec-out screencap`).
  - **Eksperimen ML/Model (opsional):** Google Colab.

---

## 4. Prioritas Fitur (Anti-Overengineering)

### Must-Have (MVP — Target Sprint 1–6)
1. **Impor & Pustaka Lokal:** Impor `EPUB`, `PDF` (teks), dan `TXT` lewat file picker sistem (SAF) + 1 contoh bacaan bawaan.
2. **Offline Indonesian Neural TTS:** Piper `id_ID-news_tts-medium` via `sherpa-onnx` + fallback System TTS.
3. **Anti-Lag Streaming Pipeline:** Smart sentence chunking + Fast-start (< 400ms) + Lookahead buffer 3 kalimat + jeda tanda baca alami.
4. **Synced Text Highlighting:** Highlight kalimat (akurat hardware) + kata (weighted estimation) + smart auto-scroll yang tidak melawan scroll manual user.
5. **Kontrol Pemutaran Inti:** Play/Pause instan, Tap-to-Read (ketuk kalimat), lompat ±1 kalimat, kontrol kecepatan (`0.75x`–`2.0x`).
6. **Reading Comfort UI:** 3 tema ergonomis (Sepia default, Siang, Malam), kontrol ukuran font & jenis font (Literata / Plus Jakarta Sans), mode fokus (auto-hide toolbar).
7. **Background Playback & Auto-Resume:** `ForegroundService` dengan notifikasi kontrol media (bisa didengar saat layar mati), otomatis simpan posisi kalimat terakhir, auto-pause saat earphone tercabut.
8. **Sleep Timer:** Mati otomatis setelah 10 / 15 / 30 / 60 menit atau akhir bab (dengan fade-out halus).

### Nice-to-Have (Pasca-MVP — Fase 2)
1. **Bookmark & Kutipan:** Simpan kalimat favorit + catatan singkat.
2. **Daftar Isi (TOC) & Lompat Bab:** Navigasi cepat antar bab EPUB.
3. **Custom Pronunciation Dictionary:** Aturan pengucapan manual user (misal istilah asing / nama karakter novel).
4. **Statistik Baca Sederhana:** Total menit membaca hari ini & estimasi waktu selesai bab.

### Premium / Future Ideas (Fase 3 — Jangan Dibangun di MVP)
1. **Multi-Voice / Multi-Model Switcher:** Unduh beberapa pilihan suara (pria/wanita, model baru saat tersedia).
2. **Export Bab ke Audio (`.wav`/`.m4a`):** Render bab menjadi file audiobook offline.
3. **Import Artikel Web / Paste Teks:** Baca artikel panjang atau teks dari clipboard.
4. **OCR untuk PDF Scan (ML Kit On-Device):** Hanya jika user sering punya PDF hasil scan gambar.

### Non-Goals (Ditolak secara eksplisit)
- Cloud sync, akun login, atau server backend.
- Toko buku / DRM decryption.
- Sosial media, gamifikasi berlebihan, atau iklan.

---

## 5. Kriteria Sukses (Acceptance Metrics)
- **Time-to-First-Audio:** < 500ms setelah klik Play di HP kelas menengah.
- **Zero Inter-Sentence Gap:** Tidak ada jeda loading buatan antar kalimat selama RTF < 0.8.
- **Stabilitas Background:** Pemutaran lancar minimal 30 menit dengan layar terkunci tanpa di-kill OS.
- **Skor Objective UI/UX Judge:** ≥ 80/100 pada rubrik `docs/judge/ui-ux-rubric.md`.
