# Sprint Plan Overview — **Tutur** (`id.tutur.app`)

> 6 Sprint fokus MVP. Setiap sprint menghasilkan deliverable yang bisa di-build, dites, dan dinilai Judge secara objektif. Baca detail hanya untuk sprint yang sedang aktif (`docs/sprints/sprint-XX.md`).

| Sprint | Fokus Utama | Deliverable Inti | Dependensi |
| :--- | :--- | :--- | :--- |
| **[Sprint 01](sprint-01.md)** | Fondasi Proyek, Cloud CI & USB Smoke Test | Project Kotlin + Compose + Material 3, tema Sepia/Siang/Malam, GitHub Actions APK build, install & jalan di HP USB | - |
| **[Sprint 02](sprint-02.md)** | Impor Buku & Pustaka Lokal | Parser TXT/EPUB/PDF, Room DB, `LibraryScreen` (Hero Card + daftar buku + 1 cerita contoh bawaan) | Sprint 01 |
| **[Sprint 03](sprint-03.md)** | Offline TTS Engine & Anti-Lag Pipeline | Integrasi `sherpa-onnx` Piper ID + System TTS fallback, normalizer ID, smart chunker, lookahead buffer, `AudioTrack` + sync clock | Sprint 02 |
| **[Sprint 04](sprint-04.md)** | Immersive Reader UI & Synced Highlight | `ReaderScreen` (Literata/Jakarta Sans, auto-hide chrome), highlight kalimat+kata, smart auto-scroll, tap-to-read, speed `0.75x–2.0x`, sheet `Aa` | Sprint 03 |
| **[Sprint 05](sprint-05.md)** | Background Audio, Sleep Timer & Auto-Resume | `ForegroundService` + notifikasi media, layar mati tetap jalan, auto-pause earphone cabut, simpan posisi otomatis, Sleep Timer + fade-out | Sprint 04 |
| **[Sprint 06](sprint-06.md)** | Polish, Tuning Performa & Release APK | Model Voice Manager UI (download/hapus 1x), optimasi RTF/RAM/baterai, audit aksesibilitas, full E2E QA & signed release APK | Sprint 05 |
