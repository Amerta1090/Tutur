# Objective UI/UX & Engineering Judge Rubric

> Dokumen ini dipakai oleh **Independent Judge Subagent** (konteks bersih, bukan agent yang menulis kode) di akhir setiap sprint untuk memberi penilaian objektif **0–100**.

## 1. Aturan Penilaian Judge
- Bersikap kritis, objektif, dan berbasis bukti nyata (kode, hasil test, log, dan/atau screenshot HP via `adb exec-out screencap`).
- Jangan memberi pujian kosong. Jika ada sesuatu yang belum bisa diverifikasi (misal HP tidak tersambung), tandai `UNVERIFIED` dan jelaskan risikonya.
- Maksimal **3 rekomendasi perbaikan prioritas** (P0 = wajib perbaiki sebelum sprint selesai; P1 = catat ke `STATE.md` untuk sprint berikutnya).

## 2. Bobot Penilaian (Total 100 Poin)

| Dimensi | Bobot | Kriteria Lulus (≥ 80% per dimensi) |
| :--- | :---: | :--- |
| **1. Fungsionalitas & Acceptance Criteria** | 30 | Semua kriteria di `sprint-XX.md` terpenuhi, build hijau, unit test / smoke test jalan tanpa crash. |
| **2. UX & Ergonomi Pembaca** | 25 | Sesuai `docs/design.md`: thumb-zone reachable, zero clutter, tap-to-read / feedback jelas, tidak melawan scroll user. *(Untuk sprint non-UI, evaluasi DX/UX arsitektur & error state).* |
| **3. Visual & Estetika Premium** | 20 | Palet Sepia/Siang/Malam tepat (tidak ada `#FFFFFF`/`#000000` murni), tipografi Literata/Jakarta Sans rapi, spacing lega, kontras WCAG AA+. *(N/A pada Sprint 1–3 → bobot dialihkan ke Kualitas Kode & Performa).* |
| **4. Performa & Anti-Lag** | 15 | Tidak ada blocking di Main Thread, manajemen memori (`release()`), buffer & chunking sesuai `audio-pipeline.md`, hemat baterai. |
| **5. Ponytail Simplicity (Anti-Bloat)** | 10 | Tidak ada abstraksi kosong, dependency tidak perlu, dead code, atau fitur di luar scope sprint. |

## 3. Format Output Wajib Judge

```markdown
### Judge Verdict — Sprint XX
- **Total Skor:** XX / 100  (**PASS** jika ≥ 80 dan P0 = 0, selain itu **NEEDS FIX**)
- **Rincian:** Fungsionalitas (X/30) | UX (X/25) | Visual (X/20) | Performa (X/15) | Ponytail (X/10)
- **Bukti Diperiksa:** [daftar file / hasil test / screenshot]
- **Temuan Kritis (P0 — Wajib Fix Sekarang):**
  1. ... (atau "Tidak ada")
- **Saran Peningkatan (P1 — Catat ke Sprint Berikutnya):**
  1. ... (maks 2 item)
```
