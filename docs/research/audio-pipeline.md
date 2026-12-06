# Arsitektur Audio Pipeline Anti-Lag & Sync Highlight

> Solusi teknis agar klik **Play** langsung berbunyi (< 400ms), bacaan mengalir mulus antar kalimat tanpa jeda loading, dan highlight teks selalu sinkron dengan suara.

## 1. Akar Masalah Lag di Aplikasi TTS Offline

1. **Chunk terlalu besar (1 halaman / 1 paragraf panjang):** Model VITS butuh waktu sintesis berbanding lurus dengan panjang teks. Jika 1 paragraf = 40 detik audio dan RTF = 0.4, user harus menunggu **16 detik** sebelum suara pertama keluar!
2. **Chunk terlalu kecil (1–2 kata):** Prosodi/intonasi jadi patah-patah seperti robot, dan overhead pemanggilan JNI berulang.
3. **Sintesis sinkron (tunggu selesai putar baru generate berikutnya):** Menimbulkan jeda hening 1–3 detik setiap ganti kalimat.

## 2. Solusi: 4-Stage Streaming Lookahead Pipeline

```text
[Teks Bab]
   │
   ▼
[1. Smart Sentence Chunker] ──► Pecah per kalimat / klausa (target 8–22 kata)
   │
   ▼
[2. Lookahead Producer (Coroutine, Dispatchers.Default, 1 worker)]
   │  Selalu pre-generate 2–3 kalimat di depan (Ring Buffer / Channel capacity = 3)
   │  Kalimat pertama dipecah di koma pertama jika >15 kata (Fast-Start < 350ms!)
   ▼
[3. AudioTrack Consumer (MODE_STREAM, PCM 16-bit / Float, 22050 Hz)]
   │  Memutar PCM secara kontinu + menyisipkan silence alami:
   │  - Antar kalimat: ~320ms silence
   │  - Antar paragraf: ~650ms silence
   ▼
[4. Sync Clock (16ms ticker membaca audioTrack.playbackHeadPosition)]
   │  Menghitung posisi waktu aktual hardware DAC (-50ms kompensasi latency)
   ▼
[UI Reader (Jetpack Compose StateFlow)] ──► Highlight kalimat + kata + auto-scroll halus
```

## 3. Teknik Optimalisasi Kunci

### A. Fast-Start First Chunk (Time-to-First-Audio < 400ms)
- Saat user menekan **Play** pada paragraf panjang, kalimat pertama yang >15 kata dipecah sementara di batas klausa (`,`, `;`, `:`, `—`) jika ada di kata ke-5..12.
- Hasil: ~8 kata pertama (durasi ~3 detik audio) disintesis dalam **~0.25–0.35 detik** di CPU ARM64.
- Begitu chunk pertama masuk ke `AudioTrack`, **Producer** langsung menyintesis kalimat #2 dan #3 di background sementara user mendengarkan kalimat #1.

### B. Lookahead Bounded Channel (`Channel<AudioChunk>(capacity = 3)`)
- Menggunakan Kotlin `Channel` berkapasitas **3 kalimat** (bukan unbounded list, supaya RAM tetap hemat < 15 MB untuk PCM buffer).
- Jika user menekan **Pause**: `AudioTrack.pause()` langsung menghentikan suara instan (0ms), buffer 3 kalimat tetap hangat di RAM sehingga **Resume** juga instan (0ms)!
- Jika user **Tap kalimat lain (Jump/Seek)** atau **ubah kecepatan (Speed)**:
  1. Cancel `producerJob` saat itu juga (via callback `generateWithCallback` return `false` untuk abort sintesis yang sedang jalan).
  2. `audioTrack.pause(); audioTrack.flush()`.
  3. Mulai pipeline baru dari kalimat target.

### C. Sinkronisasi Highlight (Sentence-Exact + Weighted Word Estimation)
Karena Piper VITS via Sherpa-ONNX standar tidak langsung mengembalikan timestamp per kata tanpa menjalankan model *Forced Aligner* tambahan (yang akan menggandakan beban CPU & baterai):
1. **Level Kalimat (100% Akurat):** Kita tahu persis `startSample` dan `endSample` setiap kalimat yang ditulis ke `AudioTrack`, lalu dicocokkan dengan `audioTrack.playbackHeadPosition`.
2. **Level Kata (Ringan & Responsif, 0% Extra ML Cost):** Di dalam rentang durasi kalimat tersebut, kita membagi durasi ke setiap kata secara **berbobot (weighted)**:
   - Bobot dasar = jumlah suku kata / panjang karakter efektif (`max(2, word.length)`).
   - Bonus bobot jeda tanda baca: koma (`,`) +3.5 unit, titik koma (`;`, `:`) +4.5 unit, akhir kalimat (`.`, `!`, `?`) +5 unit.
   - Ini jauh lebih akurat daripada pembagian rata per kata, tanpa membebani CPU dengan model ASR/Aligner kedua.
   - *Upgrade path (catat sebagai `shortcut:` di kode):* Jika suatu saat butuh akurasi kata tingkat milidetik (misal untuk belajar bahasa), tinggal ganti estimator dengan `sherpa-onnx ForcedAligner` atau phoneme duration export.

### D. Threading, Baterai & Manajemen Memori
- `OfflineTtsModelConfig.numThreads = 2` (sweet spot ARM big.LITTLE; 4 thread sering memicu throttling & boros baterai).
- **Warm Instance:** `OfflineTts` di-load sekali saat Reader dibuka (di `Dispatchers.IO`) dan disimpan di `PlaybackService` (ForegroundService), lalu di-`release()` saat service berhenti idle > 10 menit.
- **Audio Focus & Becoming Noisy:** Otomatis pause saat ada telepon masuk atau earphone/Bluetooth tercabut (`ACTION_AUDIO_BECOMING_NOISY`).
- **Speed Control (`0.75x` – `2.0x`):** Gunakan parameter `speed` bawaan `OfflineTts.generate(..., speed)` agar pitch suara tetap natural (tidak seperti chipmunk).
