# Sprint Execution State — **Tutur** (`id.tutur.app`)

> File ini adalah **single source of truth** status proyek. Selalu baca file ini PERTAMA kali saat memulai sesi baru.

- **Current Sprint:** `sprint-06`
- **Status:** `READY` (`READY` | `IN_PROGRESS` | `BLOCKED` | `DONE`)
- **Completed Sprints:** `sprint-01, sprint-02, sprint-03, sprint-04, sprint-05`
- **Target Device / Build Mode:** Physical Android via USB (`adb`) — **vivo V2157** (`34454119440004U`, Android 14 / API 34, `arm64-v8a`, ~7.5 GB RAM, `1080x2408`) + GitHub Actions Cloud Build (zero local emulator)
- **Local Env Note:** `adb` & Android SDK (`android-35`, `android-36`) tersedia lokal; JDK default sistem adalah OpenJDK 27 (untuk build Gradle lokal gunakan JDK 17/21 atau offload penuh ke GitHub Actions CI).
- **Active Skills:** `/ponytail` (level: `full`), `/ponytail-review`, `android-cli`, `android-device-hub`, `compose-preview`, `mobbin` (`best-practices`, `search`, `redesign-screen`)

## Open P1 Notes from Previous Judge
- **Sprint 05 P1 #1 (Baterai Sleep Timer & ikon badge):** Di `TtsPlaybackService.kt`, ubah tick `sleepTimerJob` menjadi `1_000ms` saat `remaining > 5_000ms` (dan `200ms` hanya saat 5 detik fade-out); di `ReaderScreen.kt`, ganti emoji `🌙` di badge `"🌙 14:59"` dengan `SleepMoonIcon` monokrom kecil (`14.dp`).
- **Sprint 05 P1 #2 (Edge case Audio Focus & QA fisik):** Di `TtsPlaybackService.handlePlayBook()`, jika `!requestAudioFocus()`, panggil `demoteForegroundKeepNotification()` agar FGS tidak tertahan saat `PAUSED`; lakukan uji fisik cabut earphone/Bluetooth (`ACTION_AUDIO_BECOMING_NOISY`) + impor file SAF nyata saat QA Sprint 06.

## History Log
| Sprint | Status | Judge Score | Ringkasan |
| :--- | :--- | :---: | :--- |
| sprint-01 | DONE | 92/100 | Skeleton Kotlin+Compose (`id.tutur.app`), tema Sepia/Siang/Malam, font Literata & Plus Jakarta Sans, CI GitHub Actions hijau (`#47650919642`), install & smoke test di vivo V2157 |
| sprint-02 | DONE | 92/100 | Room DB (`BookEntity`/`ChapterEntity`), parser `TXT`/`EPUB`/`PDF` (Jsoup + PdfBox-Android + hyphenation cleanup), contoh bacaan 2 bab otomatis, `LibraryScreen` (Hero Card, daftar buku, delete dialog, empty state, SAF FAB), CI hijau (`#47653397607`), verifikasi di vivo V2157 |
| sprint-03 | DONE | 92/100 | `TextProcessor` (normalizer ID, smart chunker, Fast-Start, weighted word timing), `SherpaPiperEngine` (`sherpa-onnx` v1.13.8 AAR + `generateWithCallback` abort) + `SystemTtsFallbackEngine`, `AudioPlaybackPipeline` (Channel capacity 3, `AudioTrack` PCM16 + jeda 320/650ms, sync ticker 16ms -50ms DAC), CI hijau (`#47732067095`), 22/22 unit test & smoke test nyata `SherpaPiperEngine` (`id_ID-news_tts-medium.onnx`, 9.4s) + `SystemTtsFallbackEngine` (13.9s) di vivo V2157 lulus |
| sprint-04 | DONE | 89/100 | `ReaderPreferencesRepository` (Jetpack DataStore), `ReaderViewModel` (chunking `Dispatchers.Default`, progress Room + auto-advance bab), `ReaderScreen` (Dual-Anchor Highlighting, Tap-to-Read + toggle chrome di kalimat aktif, Smart Auto-Scroll 30% + pill "Kembali ke suara", opaque Audio Dock 48–56dp, Speed/Aa/TOC sheets), `NavHost` di `MainActivity`, 26/26 unit test lulus, 3/3 tema (Sepia/Siang/Malam) + `Aa` sheet terverifikasi visual di vivo V2157, seluruh P1 Sprint 04 beres |
| sprint-05 | DONE | 93/100 | `TtsPlaybackService` (`mediaPlayback` FGS Android 14/15, `MediaSession` + `Notification.MediaStyle` 4 aksi, Audio Focus, `ACTION_AUDIO_BECOMING_NOISY`, idle 10 mnt auto-release `OfflineTts`, auto-save Room debounced/flush + auto-advance bab di background), `AudioSink.setVolume`, `ReaderViewModel`/`MainActivity` deep-link + auto-resume scroll, `SleepTimerSheet` (6 preset + fade-out 5 dtk), 31/31 unit test lulus, verifikasi FGS + force-stop auto-resume + screenshot nyata di vivo V2157 |
| sprint-06 | READY | - | Menunggu eksekusi |
