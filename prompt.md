# Prompt Pipeline — **Tutur** (`id.tutur.app`)

> **Cara pakai user di setiap sesi baru:** ketik saja `"lanjutkan menggunakan prompt.md"`.
> **Aturan mutlak:** Kerjakan **TEPAT SATU SPRINT** per sesi, lalu **BERHENTI** dan laporkan hasilnya.

---

## Protokol Eksekusi Agent (Ikuti Urutan Ini Secara Ketat)

### Tahap 1 — Bootstrapping Hemat Token
1. Aktifkan mode **`/ponytail`** (baca skill `ponytail` jika belum aktif di sesi ini — level `full`).
2. Baca **`docs/sprints/STATE.md`** untuk mengetahui `Current Sprint` dan `Open P1 Notes`.
   - Jika semua sprint sudah `DONE`, laporkan ke user bahwa MVP selesai dan tawarkan Fase 2 dari `docs/PRD.md`.
3. Baca **HANYA** file sprint aktif (`docs/sprints/<Current Sprint>.md`) dan dokumen yang secara eksplisit tercantum di bagian **"Context Files"** pada file sprint tersebut. **Jangan baca semua file di `docs/` sekaligus.**
4. Ubah status di `docs/sprints/STATE.md` menjadi `IN_PROGRESS`.

### Tahap 2 — Implementasi Berdisiplin Ponytail
1. Kerjakan seluruh deliverables pada sprint aktif dengan perubahan paling ringkas, bersih, dan langsung menyelesaikan masalah (tanpa abstraksi/boilerplate tidak perlu).
   - Untuk sprint UI (**Sprint 02, 04, 06**), boleh gunakan skill **Mobbin** (`best-practices` → `search` / `redesign-screen`) secara hemat untuk benchmark pola layar aplikasi baca/audio nyata sebelum atau sesudah implementasi.
2. **Komputasi Ringan Lokal:**
   - **JANGAN** pernah menjalankan Android Emulator lokal.
   - Manfaatkan skill **`android-cli`**, **`android-device-hub`** (untuk koneksi HP fisik via USB & screenshot/layout inspection), dan **`compose-preview`** (untuk verifikasi UI Compose cepat tanpa emulator).
   - Cek apakah HP Android terhubung via `adb devices`. Jika terhubung, install & verifikasi langsung di HP fisik (`adb install -r`, `adb logcat`).
   - Jika build lokal terlalu berat atau Android SDK tidak tersedia di mesin lokal, gunakan workflow GitHub Actions (CI cloud build) dan beri instruksi singkat ke user.
3. Tulis unit test minimal untuk setiap logika non-trivial (parser, chunker, normalizer, sync timing, state).

### Tahap 3 — Self-Audit Ponytail + Objective Independent Judge
1. Jalankan prinsip **`/ponytail-review`** pada perubahan sprint ini: buang dead code, cek edge case, pastikan tidak ada kebocoran resource (`AudioTrack`, `OfflineTts`, `CoroutineScope`).
2. Jika sprint melibatkan UI dan HP USB terhubung, ambil screenshot layar nyata:
   `adb exec-out screencap -p > /tmp/ttsbuku_sprint_screen.png`
3. **Wajib panggil Independent Judge Subagent** (gunakan `invoke_subagent` dengan `TypeName: "research"` atau `"self"` ber-konteks baru, `Role: "Objective UI/UX & QA Judge"`):
   - Berikan HANYA: `docs/judge/ui-ux-rubric.md`, `docs/design.md`, file sprint aktif, daftar file yang diubah / hasil test, dan path screenshot (jika ada).
   - Minta Judge menilai **0–100** secara objektif sesuai rubrik.
4. **Gate Kelulusan:**
   - Jika Judge melaporkan temuan **P0** atau skor **< 80**: perbaiki HANYA temuan P0 tersebut, jalankan ulang test terkait, dan konfirmasi ulang.
   - Temuan **P1**: jangan dikerjakan sekarang (hindari scope creep); catat ke bagian `Open P1 Notes` di `docs/sprints/STATE.md`.

### Tahap 4 — Penutupan & STOP
1. Update `docs/sprints/STATE.md`:
   - Catat skor Judge & ringkasan sprint di tabel History Log.
   - Majukan `Current Sprint` ke sprint berikutnya dengan status `READY` (atau `DONE` jika Sprint 06 selesai).
2. Sajikan ringkasan singkat ke user:
   - Apa yang selesai dibangun.
   - Hasil test & **Judge Verdict** (skor + catatan P1).
   - 1–2 baris catatan Ponytail (apa yang sengaja di-skip & risiko jika ada).
3. **BERHENTI.** Jangan mulai sprint berikutnya sebelum user memberi perintah di sesi berikutnya.
