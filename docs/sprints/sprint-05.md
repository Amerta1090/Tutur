# Sprint 05 — Background Playback, Sleep Timer & Auto-Resume

## Context Files (Baca HANYA file ini)
- `docs/research/audio-pipeline.md` (Bagian 3D: Threading, Baterai & Audio Focus)
- `docs/PRD.md` (Bagian 4: Must-Have #7 & #8)

## Tujuan
Membuat pemutaran audio tetap berjalan stabil saat layar mati atau aplikasi diminimize menggunakan Android `ForegroundService`, lengkap dengan kontrol notifikasi media, auto-resume posisi terakhir, dan Sleep Timer.

## Deliverables
1. **Media `ForegroundService` (`service/TtsPlaybackService.kt`):**
   - Deklarasi `foregroundServiceType="mediaPlayback"` di `AndroidManifest.xml` (wajib Android 14/15) + izin `FOREGROUND_SERVICE` & `POST_NOTIFICATIONS`.
   - `AudioPlaybackPipeline` dikelola oleh Service sehingga tidak mati saat `Activity` ditutup/rotate.
   - Notifikasi media persisten (`MediaStyle` / `MediaSession`): menampilkan judul buku, judul bab, tombol Play/Pause, Prev/Next kalimat, dan Stop.
   - Auto-release `OfflineTts` jika idle (paused) > 10 menit untuk hemat RAM.
2. **Audio Focus & Headphone Safety:**
   - Request `AudioManager.AUDIOFOCUS_GAIN` sebelum play; otomatis pause saat ada telepon/audio lain, dan otomatis pause saat earphone/Bluetooth tercabut (`ACTION_AUDIO_BECOMING_NOISY`).
3. **Auto-Save & Auto-Resume Posisi Baca:**
   - Simpan `(lastChapterIndex, lastSentenceIndex, progressPercent)` ke Room setiap pergantian kalimat (debounced) dan saat pause/stop.
   - Saat user membuka buku dari Hero Card `LibraryScreen`, langsung scroll ke kalimat terakhir.
4. **Sleep Timer (`ui/reader/SleepTimerSheet.kt`):**
   - Preset cepat dari Bottom Audio Dock (`🌙`): `10 mnt`, `15 mnt`, `30 mnt`, `60 mnt`, `Akhir Bab`, `Mati`.
   - 5 detik terakhir melakukan volume fade-out halus sebelum pause & simpan posisi.

## Ponytail Guardrails
- Jangan pakai ExoPlayer/Media3 full stack jika `AudioTrack` + `MediaSessionCompat` / `Notification.MediaStyle` sudah cukup bersih dan ringan.
- Jangan buat sinkronisasi cloud atau widget homescreen.

## Acceptance Criteria
- [ ] Audio tetap berjalan lancar saat layar HP dimatikan dan kontrol Play/Pause di lockscreen/notifikasi berfungsi.
- [ ] Cabut earphone / matikan Bluetooth langsung mem-pause audio.
- [ ] Sleep Timer menghitung mundur, fade-out, dan berhenti tepat waktu.
- [ ] Tutup paksa app lalu buka lagi: posisi kalimat terakhir tersimpan akurat.

## Judge Focus
Cek kepatuhan Android 14/15 `ForegroundService` lifecycle, tidak ada memory/context leak pada Service, dan kualitas UX notifikasi + Sleep Timer.
