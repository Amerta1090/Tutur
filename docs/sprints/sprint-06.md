# Sprint 06 — Voice Manager UI, Optimasi Performa & Release Polish

## Context Files (Baca HANYA file ini)
- `docs/research/tts-models.md`
- `docs/design.md` (Bagian 4 Layar 3 & Bagian 5 Aksesibilitas)
- `docs/PRD.md` (Bagian 5: Kriteria Sukses)

## Tujuan
Menyempurnakan aplikasi menjadi siap pakai harian (production-ready): menambahkan UI pengunduh model suara offline 1x klik, mengoptimasi performa/RAM/RTF, memperbaiki semua temuan P1 dari sprint sebelumnya, dan menghasilkan Release APK bersih.

## Deliverables
1. **Voice Manager Screen (`ui/voice/VoiceManagerScreen.kt`):**
   - Menampilkan status paket suara offline Piper Indonesia (`Siap · 64 MB` / `Belum diunduh`).
   - Unduh 1x klik dengan progress bar, verifikasi checksum/ekstraksi aman (atomic move agar tidak korup jika terputus), tombol hapus model, toggle fallback Android System TTS, dan tombol *"Tes Suara"*.
   - Alur onboarding lembut saat pertama kali buka app (tawarkan download 64 MB atau pakai System TTS dulu).
2. **Audit Performa & Resolusi Open P1 Notes:**
   - Selesaikan semua `Open P1 Notes` yang tercatat di `docs/sprints/STATE.md`.
   - Profil & verifikasi: Time-to-First-Audio < 500ms, RAM stabil, tidak ada ANR/strict-mode violation.
3. **Aksesibilitas & Polish:**
   - Content descriptions (TalkBack) untuk semua ikon kontrol audio.
   - Verifikasi kontras warna & touch target ≥ 48dp di seluruh layar.
4. **Release Build & CI Final:**
   - Konfigurasi R8/ProGuard rules untuk `sherpa-onnx`, `Room`, `PdfBox`, `Jsoup`.
   - Update `.github/workflows/android-ci.yml` untuk menghasilkan Release APK (unsigned/local-key ready) + checklist QA final.

## Ponytail Guardrails
- Jangan tambah katalog multi-bahasa atau multi-suara dulu; fokus 1 model Indonesia terbaik (`id_ID-news_tts-medium`) + 1 fallback sistem agar UX jernih.

## Acceptance Criteria
- [ ] Alur download model offline tahan terhadap koneksi putus (tidak meninggalkan file korup).
- [ ] Semua unit test + release build (`minifyEnabled = true`) hijau di CI.
- [ ] Seluruh kriteria sukses di `docs/PRD.md` Bagian 5 terpenuhi.
- [ ] Skor akhir Objective Judge ≥ 85/100 dengan 0 temuan P0.

## Judge Focus
Audit menyeluruh akhir MVP: kesan premium UI/UX di semua layar, kelancaran audio tanpa lag, aksesibilitas, dan kesiapan Release APK.
