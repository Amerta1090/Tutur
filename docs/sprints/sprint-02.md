# Sprint 02 — Impor Buku (TXT/EPUB/PDF) & Pustaka Lokal

## Context Files (Baca HANYA file ini)
- `docs/design.md` (Bagian 4: Layar 1 Perpustakaan)
- `docs/research/tts-models.md` (Bagian 3: Normalisasi Teks & Pembersihan PDF)

## Tujuan
User dapat mengimpor buku format `TXT`, `EPUB`, dan `PDF` (teks) dari penyimpanan HP tanpa izin storage rumit (pakai Android SAF), menyimpannya di database lokal Room, dan melihatnya di `LibraryScreen` yang bersih dan elegan.

## Deliverables
1. **Database Lokal (Room):**
   - Entitas `BookEntity` (id, title, author, format, totalChapters, lastChapterIndex, lastSentenceIndex, progressPercent, addedAt, lastReadAt).
   - Entitas `ChapterEntity` (id, bookId, index, title, contentText).
   - `BookDao` & `AppDatabase`.
2. **Book Parsers (`data/parser/`):**
   - `TxtParser`: baca UTF-8 stream, pecah paragraf.
   - `EpubParser`: baca `ZipInputStream` + `META-INF/container.xml` + `content.opf` + ekstrak teks bab dengan `Jsoup` (ringan, tanpa SDK berat).
   - `PdfParser`: ekstrak teks dengan `PdfBox-Android` + bersihkan hyphenation pemenggalan kata akhir baris (`mem-\nbaca` → `membaca`).
   - Semua parsing jalan di `Dispatchers.IO`.
3. **Contoh Bacaan Bawaan (Onboarding Instan):**
   - 1 cerpen / artikel Bahasa Indonesia (~400 kata, 2 bab) di-seed otomatis saat library kosong agar user bisa langsung mencoba app tanpa mencari file dulu.
4. **Layar Perpustakaan (`ui/library/LibraryScreen.kt`):**
   - Hero Card *"Lanjutkan Membaca"* (judul, progress bar, estimasi sisa waktu, tombol buka).
   - Daftar buku dengan badge format (`EPUB`/`PDF`/`TXT`) & opsi hapus buku.
   - FAB `"+ Impor Buku"` memicu `ActivityResultContracts.OpenDocument` (`text/plain`, `application/epub+zip`, `application/pdf`).

## Ponytail Guardrails
- Jangan buat ekstraksi cover image kompleks dulu; gunakan tipografi inisial sampul berwarna hangat dari palet tema.
- Jangan buat pencarian/filter/rak buku dulu (cukup urut berdasarkan `lastReadAt` terbaru).

## Acceptance Criteria
- [ ] Unit test lulus untuk `TxtParser`, `EpubParser` (sample minimal), dan `PdfParser` hyphenation cleanup.
- [ ] Impor file TXT/EPUB/PDF tersimpan permanen di Room dan bertahan setelah app ditutup.
- [ ] Empty state & contoh bacaan bawaan tampil rapi di `LibraryScreen`.

## Judge Focus
Evaluasi ergonomi `LibraryScreen`, kejelasan empty state & Hero Card, serta ketahanan parser terhadap file rusak/kosong (error handling).
