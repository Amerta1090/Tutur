# Sprint 04 — Immersive Reader UI, Synced Highlight & Speed Control

## Context Files (Baca HANYA file ini)
- `docs/design.md` (Bagian 1, 2, 3, 4 Layar 2 & 3, 5)
- `docs/PRD.md` (Bagian 4: Must-Have #4, #5, #6)

## Tujuan
Menghubungkan `AudioPlaybackPipeline` ke layar membaca premium (`ReaderScreen`) yang tenang, bebas gangguan, dengan highlight kalimat+kata yang mulus, smart auto-scroll, tap-to-read, kontrol kecepatan, dan bottom sheet pengaturan tampilan (`Aa`).

## Deliverables
1. **Immersive `ReaderScreen` (`ui/reader/ReaderScreen.kt`):**
   - Render teks bab per paragraf di `LazyColumn` dengan margin 24dp, line height 1.55x, jarak paragraf 14dp.
   - **Dual-Anchor Highlighting:** `AnnotatedString` menyorot kalimat aktif (`highlight.sentence`) dan kata aktif (`highlight.word`) sesuai tema aktif.
   - **Tap-to-Read:** ketuk kalimat mana pun langsung melompatkan audio ke kalimat tersebut + haptic feedback ringan.
   - **Smart Auto-Scroll:** otomatis menjaga kalimat aktif di ~30% atas layar. Jika user scroll manual, auto-scroll pause dan tampilkan pill melayang `"Kembali ke suara"`.
   - **Auto-Hide Chrome:** ketuk area kosong atau saat membaca aktif untuk menyembunyikan top bar (mode fokus).
2. **Bottom Audio Dock (One-Handed Thumb Zone):**
   - Progress scrubber tipis di tepi atas dock.
   - Kontrol: `[Speed 1.0x]` · `[⏮ Kalimat]` · `[▶/⏸ Play 56dp]` · `[⏭ Kalimat]` · `[Daftar Bab / TOC]`.
   - Picker Speed cepat: `0.8x`, `1.0x`, `1.2x`, `1.5x`, `1.8x`, `2.0x` + slider halus.
3. **Bottom Sheet Tampilan (`Aa`) + DataStore Persistence:**
   - Pilih Tema (`Sepia` / `Siang` / `Malam`), Ukuran Font (`14sp`–`28sp`), Font (`Literata` / `Plus Jakarta Sans`), Mode Highlight (`Kata + Kalimat` / `Kalimat saja` / `Mati`).
   - Semua preferensi & speed disimpan permanen di Jetpack DataStore.

## Ponytail Guardrails
- Jangan buat animasi page-flip 3D ala buku fisik (scroll vertikal jauh lebih natural untuk TTS auto-scroll).
- Jangan buat fitur catatan/anotasi/warna highlight manual user di sprint ini.

## Acceptance Criteria
- [ ] Semua 3 tema (Sepia, Siang, Malam) tampil sesuai hex `docs/design.md` tanpa flash/jank.
- [ ] Tap-to-read, speed change, dan smart auto-scroll bekerja mulus tanpa freeze UI (60fps).
- [ ] Preferensi font/tema/speed tersimpan setelah app di-restart.
- [ ] Screenshot layar `ReaderScreen` diambil dari HP USB (jika tersambung) untuk evaluasi Judge.

## Judge Focus
Evaluasi visual & UX secara ketat terhadap `docs/design.md`: keterbacaan tipografi, kontras highlight di ke-3 tema, jangkauan thumb-zone (touch target ≥ 48dp), dan kelancaran interaksi smart auto-scroll.
