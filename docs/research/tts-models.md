# Riset Model TTS Bahasa Indonesia (Offline Android)

> Ringkasan teknis untuk memilih engine dan model TTS lokal Bahasa Indonesia yang natural, cepat, dan hemat RAM di Android.

## 1. Perbandingan Kandidat Model Offline

| Model / Engine | Arsitektur | Ukuran Model | Sample Rate | Lisensi | Kecepatan (ARM64 Mid-Range) | Naturalness (ID) | Status Android |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Piper `id_ID-news_tts-medium`** (via Sherpa-ONNX) | VITS + espeak-ng | ~64 MB (`.onnx` + `tokens.txt` + `espeak-ng-data`) | 22.05 kHz | MIT / Apache 2.0 (Komersial OK) | **RTF ~0.25–0.45** (2–4x lebih cepat dari realtime) | **Tinggi** — intonasi berita/bacaan jelas, jeda tanda baca rapi | **Production-ready** (`sherpa-onnx` AAR/JNI Kotlin) |
| **Meta MMS `vits-mms-ind`** (via Sherpa-ONNX) | VITS | ~140 MB | 16 kHz | **CC-BY-NC-4.0** (Non-komersial!) | RTF ~0.4–0.6 | Sedang — cukup jelas tapi agak datar & 16 kHz | Production-ready via Sherpa-ONNX |
| **Android Native `TextToSpeech` (Google Offline ID)** | OS-managed | 0 MB (sudah di OS) | Variabel | Sistem Android | Sangat cepat | Sedang–Baik (tergantung paket suara HP user) | Built-in, **tapi** tidak punya akses PCM `AudioTrack` & pause/resume native lemah |
| **Kokoro-82M (ONNX)** | StyleTTS2 (82M) | ~80–300 MB (FP32/INT8) | 24 kHz | Apache 2.0 | RTF ~0.7–1.2 di CPU HP mid-range | Sangat tinggi (EN/JP/ZH), **ID belum native resmi** | Eksperimental untuk ID |
| **Pocket-TTS / Fine-tune Komunitas ID** | Distilled backbone | Bervariasi | 24 kHz | Bervariasi | Belum teruji stabil di Android ARM64 | Menjanjikan | Eksperimental |

## 2. Keputusan Arsitektur (Ponytail: Paling Praktis & Kuat)

1. **Primary Engine: `Sherpa-ONNX` + Piper `vits-piper-id_ID-news_tts-medium`**
   - **Sumber resmi:** `csukuangfj/vits-piper-id_ID-news_tts-medium` (Hugging Face / Sherpa-ONNX release).
   - **Alasan:**
     - **100% offline**, zero API cost, zero privasi bocor.
     - **RTF < 0.5** di CPU HP kelas menengah dengan `numThreads = 2` (optimal untuk arsitektur big.LITTLE agar tidak thermal throttling).
     - Menghasilkan raw PCM float array (`22050 Hz`), sehingga bisa langsung di-feed ke `AudioTrack` untuk kontrol pause/resume instan, speed presisi, dan sinkronisasi highlight.
     - Lisensi aman jika suatu saat dipublikasikan ke Play Store.
   - **Strategi Distribusi Model (On-Demand Download saat First-Run):**
     - Jangan bundle 64 MB di dalam APK utama jika ingin APK ringan (~15–20 MB). Saat pertama kali buka app, user cukup 1x download paket suara Indonesia (~64 MB) ke `context.filesDir/models/piper-id/`, setelah itu 100% offline selamanya.
     - *Alternatif MVP Dev (Sprint 3):* Bisa push langsung via `adb push` ke HP saat development agar testing cepat.

2. **Secondary / Fallback Engine: Android Built-in `TextToSpeech` (id-ID)**
   - Berguna jika HP user punya storage sangat penuh atau belum sempat download model 64 MB.
   - Menggunakan interface `TtsEngine` yang sama, namun dengan kapabilitas degradasi (sentence-level highlight via `UtteranceProgressListener`).

## 3. Catatan Normalisasi Teks Bahasa Indonesia (Krusial!)

Model Piper `news_tts` menggunakan `espeak-ng` sebagai phonemizer. Teks buku sering mengandung pola yang bikin TTS terdengar aneh jika tidak dibersihkan sebelum masuk model:
- **Singkatan umum:** `yg` → `yang`, `dg` / `dgn` → `dengan`, `tsb` → `tersebut`, `dll.` → `dan lain-lain`, `hlm.` → `halaman`, `Rp15.000` → `lima belas ribu rupiah`.
- **Angka & Simbol:** Tahun (`1945`), persentase (`50%`), tanda kutip ganda/tipografi (`“ ”`, `—` em-dash diubah menjadi jeda koma `, `).
- **Header/Footer PDF:** Nomor halaman berulang dan hyphenation pemenggalan kata di akhir baris (`mem-\nbaca` → `membaca`) wajib dibersihkan saat import.

> **Prinsip Ponytail:** Mulai dengan regex normalizer kecil (~30 baris) yang menangani kasus buku nyata (em-dash, angka, `Rp`, pemenggalan baris, singkatan umum). Jangan bangun NLP pipeline rumit dulu.

## 4. Keputusan Voice Cloning (OmniVoice / PocketTTS / ZipVoice)
- **MVP (Sprint 1–6): Tidak dimasukkan.** OmniVoice (~0.6B param, ~2.5 GB ONNX, ~4 GB RAM) terlalu berat untuk streaming real-time di CPU HP (berisiko OOM, panas, lag). PocketTTS (~100M INT8) & ZipVoice-Distill (~123M INT8) lebih ringan di `sherpa-onnx`, tetapi model Bahasa Indonesia-nya masih eksperimental.
- **Upgrade Path (Fase 3):** Karena arsitektur memakai abstraksi `TtsEngine`, dukungan voice cloning lokal bisa ditambahkan kemudian tanpa membongkar app, atau dilakukan lewat render offline di Google Colab.
