# Sprint Execution State — **Tutur** (`id.tutur.app`)

> File ini adalah **single source of truth** status proyek. Selalu baca file ini PERTAMA kali saat memulai sesi baru.

- **Current Sprint:** `sprint-05`
- **Status:** `READY` (`READY` | `IN_PROGRESS` | `BLOCKED` | `DONE`)
- **Completed Sprints:** `sprint-01, sprint-02, sprint-03, sprint-04`
- **Target Device / Build Mode:** Physical Android via USB (`adb`) — **vivo V2157** (`34454119440004U`, Android 14 / API 34, `arm64-v8a`, ~7.5 GB RAM, `1080x2408`) + GitHub Actions Cloud Build (zero local emulator)
- **Local Env Note:** `adb` & Android SDK (`android-35`, `android-36`) tersedia lokal; JDK default sistem adalah OpenJDK 27 (untuk build Gradle lokal gunakan JDK 17/21 atau offload penuh ke GitHub Actions CI).
- **Active Skills:** `/ponytail` (level: `full`), `/ponytail-review`, `android-cli`, `android-device-hub`, `compose-preview`, `mobbin` (`best-practices`, `search`, `redesign-screen`)

## Open P1 Notes from Previous Judge
- **Sprint 01 P1-1 (Aksesibilitas & Visual):** Gunakan `Modifier.selectableGroup()` + `Modifier.selectable(selected = ...)` untuk radio/theme selector agar TalkBack mengumumkan state terpilih; animasikan juga `accent`/`textSecondary`/`highlight*` saat ganti tema; verifikasi screenshot mode Siang & Malam (di Sprint 01 baru Sepia yang terverifikasi visual).
- **Sprint 01 P1-2 (Kontras WCAG AA & Alokasi):** Kontras `OnAccentLight` (`#FAF9F6`) di atas `SepiaAccent` (`#B85D3B`) ~4.31:1 (sedikit di bawah 4.5:1 untuk teks 14sp) — perhalus sedikit saat membuat komponen tombol permanen; jadikan palet di `paletteFor()` sebagai `private val` konstan agar tidak alokasi ulang saat rekomposisi; perluas `TuturThemeTest` untuk seluruh token Siang/Malam & highlight.
- **Sprint 02 P1-1 (SAF E2E & Guard `TxtParser`):** Lakukan smoke test impor file `.txt`, `.epub`, dan `.pdf` nyata via SAF di vivo V2157 (verifikasi runtime `PDFBoxResourceLoader` & deteksi MIME `.epub`), serta tambahkan batas ukuran defensif di `TxtParser` setara guard `EpubParser`.
- **Sprint 02 P1-2 (Polish `LibraryScreen`):** Bungkus `EmptyLibraryState` dengan `verticalScroll` (aman untuk font besar/landscape), rapikan tampilan saat hanya ada 1 buku (Hero Card vs Koleksi Buku), dan hilangkan stop-indicator M3 di ujung kanan `LinearProgressIndicator` saat progres 0%.
- **Sprint 03 P1-1 (Stall-guard & Race `pause()` vs `consumer` di `AudioPlaybackPipeline`):** Tambahkan stall-guard (mis. >500ms tidak bergerak saat tidak pause → keluar drain loop) untuk OEM yang `playbackHeadPosition`-nya tidak persis mencapai `writtenFrames`, serta sinkronkan cek `isPaused` dan `audioSink.play()` di bawah lock.
- **Sprint 03 P1-2 (`SystemTtsFallbackEngine` Init/Release Race & Dependency):** Pastikan instance `TextToSpeech` yang selesai init saat `released.get() == true` langsung di-`shutdown()` (cegah potensi `ServiceConnection` leak), dan hapus/manfaatkan `kotlinx-coroutines-test` yang belum terpakai.
- **Sprint 04 P1-1 (Toggle Top Bar saat Fokus Aktif di `ReaderScreen`):** Saat `chromeVisible == false` dan audio sedang `PLAYING`, izinkan tap pada kalimat yang sedang aktif (atau area margin kosong) untuk men-toggle `chromeVisible` agar user tidak perlu pause untuk membuka `Back`/`Aa`.
- **Sprint 04 P1-2 (Optimasi Main Thread & Recomposition `ReaderScreen`):** Pindahkan `pipeline.loadChapter()` + `groupSegmentsIntoParagraphs()` di `loadChapterAt()` ke `Dispatchers.Default` untuk bab panjang, dan kunci `activeWordIndex` di `remember` hanya pada paragraf yang memuat `activeSentenceIndex` (serta hapus unused import `TextProcessor` di `ReaderViewModel`).
- **Sprint 04 P1-3 (Opaque Surface Bottom Audio Dock & Top Bar):** Ubah `animSurface.copy(alpha = 0.97f)` di `ReaderAudioDock` & `ReaderTopBar` menjadi solid opaque `animSurface` agar teks buku tidak tembus samar di belakang dock, serta ambil screenshot tema `Siang` untuk verifikasi visual penuh 3 tema.

## History Log
| Sprint | Status | Judge Score | Ringkasan |
| :--- | :--- | :---: | :--- |
| sprint-01 | DONE | 92/100 | Skeleton Kotlin+Compose (`id.tutur.app`), tema Sepia/Siang/Malam, font Literata & Plus Jakarta Sans, CI GitHub Actions hijau (`#47650919642`), install & smoke test di vivo V2157 |
| sprint-02 | DONE | 92/100 | Room DB (`BookEntity`/`ChapterEntity`), parser `TXT`/`EPUB`/`PDF` (Jsoup + PdfBox-Android + hyphenation cleanup), contoh bacaan 2 bab otomatis, `LibraryScreen` (Hero Card, daftar buku, delete dialog, empty state, SAF FAB), CI hijau (`#47653397607`), verifikasi di vivo V2157 |
| sprint-03 | DONE | 92/100 | `TextProcessor` (normalizer ID, smart chunker, Fast-Start, weighted word timing), `SherpaPiperEngine` (`sherpa-onnx` v1.13.8 AAR + `generateWithCallback` abort) + `SystemTtsFallbackEngine`, `AudioPlaybackPipeline` (Channel capacity 3, `AudioTrack` PCM16 + jeda 320/650ms, sync ticker 16ms -50ms DAC), CI hijau (`#47732067095`), 22/22 unit test & smoke test nyata `SherpaPiperEngine` (`id_ID-news_tts-medium.onnx`, 9.4s) + `SystemTtsFallbackEngine` (13.9s) di vivo V2157 lulus |
| sprint-04 | DONE | 89/100 | `ReaderPreferencesRepository` (Jetpack DataStore), `ReaderViewModel` (progress Room + auto-advance bab), `ReaderScreen` (Dual-Anchor Highlighting, Tap-to-Read + haptic, Smart Auto-Scroll 30% + pill "Kembali ke suara", Auto-Hide Top Bar, Bottom Audio Dock 48–56dp, Speed/Aa/TOC sheets), `NavHost` di `MainActivity`, 26/26 unit test lulus, verifikasi visual Sepia/Aa/Malam di vivo V2157 |
| sprint-05 | READY | - | Menunggu eksekusi |
| sprint-06 | PENDING | - | - |
