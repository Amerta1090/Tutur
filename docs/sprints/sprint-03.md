# Sprint 03 — Offline TTS Engine & Anti-Lag Streaming Pipeline

## Context Files (Baca HANYA file ini)
- `docs/research/tts-models.md`
- `docs/research/audio-pipeline.md`

## Tujuan
Membangun inti audio offline Bahasa Indonesia berbasis `sherpa-onnx` (Piper `id_ID-news_tts-medium`) + fallback Android System TTS, lengkap dengan smart chunking, lookahead buffer 3 kalimat, `AudioTrack` PCM player, dan sync clock posisi kalimat + kata.

## Deliverables
1. **Text Normalizer & Smart Sentence Chunker (`tts/TextProcessor.kt`):**
   - Normalisasi teks Indonesia (singkatan umum `yg/dgn/tsb/dll`, em-dash, simbol, angka/Rp dasar).
   - Pecah teks bab menjadi daftar `SentenceSegment(index, text, startChar, endChar, isParagraphEnd)`.
   - **Fast-Start:** jika kalimat pertama pada sesi Play >15 kata, pecah sementara di koma/klausa pertama agar suara keluar < 400ms.
   - **Weighted Word Timing Estimator:** hitung proporsi durasi tiap kata dalam kalimat (panjang kata + bobot jeda tanda baca). Catat `shortcut: weighted estimation, upgrade to ForcedAligner if millisecond-exact word sync needed`.
2. **TTS Engine Abstraction (`tts/TtsEngine.kt`):**
   - `SherpaPiperEngine`: wrapper `OfflineTts` (`numThreads = 2`, `sampleRate = 22050`), baca model dari `context.filesDir/models/piper-id/`, mendukung `generateWithCallback` untuk abort instan saat user seek/pause.
   - `SystemTtsFallbackEngine`: fallback memakai Android `TextToSpeech` (locale `id-ID`) jika model Piper belum tersedia.
3. **Lookahead Audio Pipeline (`tts/AudioPlaybackPipeline.kt`):**
   - Producer coroutine (`Dispatchers.Default`) mengisi `Channel<SynthesizedChunk>(capacity = 3)`.
   - Consumer memutar ke `AudioTrack` (`MODE_STREAM`, PCM 16-bit/Float, 22050 Hz) + jeda alami (320ms antar kalimat, 650ms antar paragraf).
   - Sync ticker 16ms membaca `audioTrack.playbackHeadPosition` (-50ms kompensasi DAC) dan emit `PlaybackProgress(sentenceIndex, wordIndex)` via `StateFlow`.
   - Kontrol penuh: `playFrom(sentenceIndex)`, `pause()`, `resume()`, `setSpeed(0.75f..2.0f)`, `release()`.

## Ponytail Guardrails
- Belum perlu UI Download Manager model di sprint ini (cukup cek keberadaan folder model + instruksi `adb push` untuk dev test, otomatis fallback ke System TTS jika belum ada).
- Belum perlu `ForegroundService` (dikerjakan di Sprint 05).

## Acceptance Criteria
- [ ] Unit test lulus untuk `TextProcessor` (normalisasi ID, chunking, fast-start split, weighted word timing).
- [ ] Unit test lulus untuk state machine `AudioPlaybackPipeline` (play, pause, seek cancel, speed change) menggunakan fake `TtsEngine`.
- [ ] Smoke test di HP USB: suara Bahasa Indonesia mengalir antar kalimat tanpa jeda loading & `PlaybackProgress` ter-emit sinkron.

## Judge Focus
Audit potensi memory leak (`OfflineTts.release()`, `AudioTrack.release()`), blocking di Main Thread, race condition saat user tap/seek cepat, dan kepatuhan arsitektur terhadap `docs/research/audio-pipeline.md`.
