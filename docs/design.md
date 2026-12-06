# Design System & UX Blueprint — **Tutur**

> Prinsip utama: **Calm Reading Companion**. UI harus menghilang saat membaca, tetapi kontrol audio selalu mudah dijangkau dengan satu ibu jari.

## 1. Filosofi UX (Mengapa Desain Ini Cocok untuk Pembaca)

Masalah utama user: *bosan saat membaca teks saja, lebih fokus saat membaca sambil mendengar audio*.
Implikasi UX:
1. **Zero Visual Noise (Immersive First):** Saat mode baca aktif, top bar & bottom player bisa auto-fade atau mengecil menjadi **Floating Mini-Pill**, sehingga 85%+ layar adalah teks buku.
2. **Dual-Anchor Highlighting (Mata + Telinga Selaras):**
   - **Kalimat aktif** diberi latar belakang halus (soft tint) agar mata tidak pernah kehilangan baris.
   - **Kata aktif** diberi aksen sedikit lebih tegas (underline halus atau subtle pill) agar fokus terus terbawa tanpa terasa seperti "karaoke norak" yang bikin pusing.
3. **One-Handed Thumb Zone:** Semua kontrol yang sering disentuh (**Play/Pause, Mundur 1 kalimat, Maju 1 kalimat, Speed 1.0x**) berada di 25% bawah layar.
4. **Tap-to-Read (Interaksi Paling Alami):** Ketuk kalimat mana pun di layar untuk langsung melompatkan audio ke kalimat tersebut (atau tahan untuk bookmark/catatan).
5. **Smart Auto-Scroll yang Tidak Melawan User:** Saat audio berjalan, halaman otomatis menggeser kalimat aktif ke **sepertiga atas layar (30% dari atas)** — area paling nyaman secara ergonomis. Jika user menggulir layar secara manual (untuk melihat halaman atas/bawah), auto-scroll **berhenti sementara** dan memunculkan tombol kecil `"Kembali ke suara"` (pill melayang).

---

## 2. Sistem Warna & Alasan Psikologis/Ergonomis

> **Aturan Keras:** Jangan pernah memakai `#FFFFFF` murni di atas `#000000` murni (memicu efek *halation* / teks tampak berpendar bagi mata lelah & astigmatisme).

Kita menyediakan **3 Tema Inti** yang dirancang berdasarkan riset *Digital Eye Strain (DES)*:

### A. Tema Sepia — **Default Utama** ("Kertas Hangat")
*Alasan:* Warna krem hangat meredam emisi spektrum biru dari layar AMOLED/IPS, meniru kertas buku cetak sehingga menurunkan ketegangan otot siliaris mata saat sesi baca 30–90 menit.

| Token | Hex | Peran & Alasan |
| :--- | :--- | :--- |
| `bg.canvas` | `#F6EFE2` | Latar halaman hangat, nyaman di cahaya ruangan maupun siang |
| `bg.surface` | `#EDE3D2` | Kartu library, bottom sheet, mini-player |
| `text.primary` | `#2E251C` | Cokelat tua arang (kontras ~11.5:1 — tajam tapi tidak menusuk) |
| `text.secondary` | `#6E5D4B` | Metadata bab, durasi, progress |
| `accent.primary` | `#B85D3B` | Terracotta hangat — tombol Play & indikator aktif, terasa editorial & tenang |
| `highlight.sentence` | `#E8D7BC` | Tint halus untuk kalimat aktif (cukup terlihat tanpa memutus ritme baca) |
| `highlight.word` | `#D9B68C` | Penekanan lembut kata yang sedang diucapkan |

### B. Tema Siang ("Kertas Bersih")
*Alasan:* Untuk lingkungan sangat terang / outdoor di mana layar butuh reflektansi lebih tinggi agar teks tetap terbaca jelas.

| Token | Hex | Peran |
| :--- | :--- | :--- |
| `bg.canvas` | `#FAF9F6` | Off-white (bukan `#FFFFFF` yang menyilaukan) |
| `bg.surface` | `#F0EEE9` | Surface UI |
| `text.primary` | `#1C1E21` | Charcoal gelap |
| `text.secondary` | `#5F6368` | Metadata |
| `accent.primary` | `#2B6CB0` | Biru editorial tenang (fokus & kepercayaan) |
| `highlight.sentence` | `#E6F0FA` | Biru sangat muda untuk kalimat aktif |
| `highlight.word` | `#BDD8F2` | Aksen kata aktif |

### C. Tema Malam ("Arang Teduh")
*Alasan:* Untuk membaca sebelum tidur / ruangan gelap. Menghindari `#000000` murni agar tidak terjadi halation dan *OLED black smearing* saat auto-scroll.

| Token | Hex | Peran |
| :--- | :--- | :--- |
| `bg.canvas` | `#16181D` | Deep slate charcoal — foton rendah, nyaman untuk melatonin |
| `bg.surface` | `#20232B` | Bottom player & sheet |
| `text.primary` | `#D8DCE3` | Soft off-white (~10.5:1 kontras, bebas silau) |
| `text.secondary` | `#8A92A0` | Metadata |
| `accent.primary` | `#E09165` | Warm amber-peach — tetap hangat di malam hari |
| `highlight.sentence` | `#262C38` | Tint biru-abu lembut untuk kalimat aktif |
| `highlight.word` | `#3B4659` | Aksen kata aktif yang tidak menyilaukan |

---

## 3. Sistem Tipografi (Legibilitas Jangka Panjang)

- **Font Teks Buku (Pilihan User):**
  1. **Literata** *(Default — Serif)*: Dirancang khusus oleh Google untuk e-reading (Google Play Books); serif membantu mata melacak garis horizontal lebih cepat.
  2. **Plus Jakarta Sans** *(Sans-Serif)*: Sangat bersih, cocok untuk buku non-fiksi/teknis dan pengguna yang lebih suka sans-serif.
- **Font UI / Navigasi:** `Plus Jakarta Sans` (modern, ramah, terbaca jelas pada ukuran kecil).
- **Ukuran & Spasi Default:**
  - Body text: **18sp** (rentang user: `14sp`–`28sp`).
  - Line height: **1.55x** (`28sp` untuk font `18sp`) — mencegah baris saling menempel saat highlight aktif.
  - Horizontal margin: **24dp** (menjaga panjang baris ideal ~45–65 karakter di layar ponsel).
  - Jarak antar paragraf: **14dp**.

---

## 4. Struktur Layar Utama (Hanya 3 Layar Inti — Anti-Bloat)

### Layar 1: Perpustakaan (`LibraryScreen`)
- **Hero Card "Lanjutkan Membaca"** di bagian paling atas: sampul buku/inisial tipografi, judul, progress bar (`42% · Sisa ~1 jam 15 mnt`), dan tombol Play langsung.
- **Daftar Buku** (Grid 2 kolom atau List bersih) dengan badge format (`EPUB` / `PDF` / `TXT`).
- **FAB "+ Impor Buku"** di kanan bawah (picker file sistem Android via SAF — zero storage permission ribet).
- **Empty State Hangat:** Ilustrasi/ikon minimal + 1 tombol impor + opsi *"Coba Contoh Cerita"* (artikel/cerpen pendek bawaan agar user bisa langsung rasakan TTS dalam 5 detik pertama!).

### Layar 2: Pembaca (`ReaderScreen`)
- **Top Bar (Auto-hide saat membaca):** Tombol kembali, judul bab, tombol Daftar Isi (TOC), tombol Pengaturan Tampilan (`Aa`).
- **Area Teks:** Scroll vertikal mulus (`LazyColumn` per paragraf) dengan highlight kalimat + kata yang dianimasikan halus (`animateColorAsState`).
- **Bottom Audio Dock (Thumb Zone):**
  - Scrubber tipis progress bab di tepi atas dock.
  - Baris kontrol utama: `[Speed 1.0x]` · `[⏮ Kalimat]` · **`[▶ / ⏸ Play Besar 56dp]`** · `[⏭ Kalimat]` · `[🌙 Sleep Timer]`.
  - Tombol Speed membuka preset cepat sekali ketuk: `0.8x`, `1.0x`, `1.2x`, `1.5x`, `1.8x`, `2.0x` (plus slider halus).

### Layar 3: Pengaturan & Model Suara (`SettingsSheet` / `VoiceScreen`)
- **Bottom Sheet `Aa` (di dalam Reader):** Pilih tema (Sepia / Siang / Malam), ukuran font (`A-` / `A+`), pilih font (Literata / Jakarta Sans), toggle Highlight Mode (`Kata + Kalimat` / `Kalimat saja` / `Mati`).
- **Manajer Suara Offline:** Status model Piper Indonesia (`Siap · 64 MB`), tombol download/hapus, toggle fallback Android System TTS, dan tombol *"Tes Suara"*.

---

## 5. Micro-Interactions & Aksesibilitas
- **Haptic feedback ringan** (`HapticFeedbackType.TextHandleMove`) saat tap-to-jump kalimat atau ubah speed.
- **Touch target minimum 48x48dp** untuk semua tombol kontrol audio.
- **Kontras WCAG AA+** (minimal 4.5:1 untuk UI, >10:1 untuk teks bacaan di semua tema).
- **Transisi halus 200ms** saat auto-hide chrome dan ganti tema agar mata tidak kaget.
