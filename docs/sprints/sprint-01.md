# Sprint 01 — Fondasi Proyek, Cloud CI & USB Smoke Test

## Context Files (Baca HANYA file ini)
- `docs/design.md` (Bagian 2: Sistem Warna & Bagian 3: Tipografi)
- `docs/PRD.md` (Bagian 3: Stack Teknologi)

## Tujuan
Menyiapkan skeleton proyek Android Native (Kotlin + Jetpack Compose + Material 3) yang ramping, sistem tema 3 mode (Sepia/Siang/Malam), workflow CI build APK di GitHub Actions (offload komputasi berat), dan verifikasi smoke test.

## Deliverables
1. **Struktur Proyek Android Minimalis:**
   - Gradle Kotlin DSL (`settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle/libs.versions.toml`).
   - `minSdk = 28`, `targetSdk = 35`, Kotlin + Jetpack Compose + Material 3 + Navigation Compose.
2. **Design System Tokens (`ui/theme/`):**
   - `Theme.kt`, `Color.kt`, `Type.kt` menerapkan tepat palet **Sepia (default)**, **Siang**, dan **Malam** dari `docs/design.md`.
   - Font **Literata** (serif buku) dan **Plus Jakarta Sans** (UI/sans-serif) terpasang di `res/font/`.
3. **Cloud Build CI (`.github/workflows/android-ci.yml`):**
   - Build debug APK + jalankan `./gradlew testDebugUnitTest` di Ubuntu runner dengan Gradle cache, upload APK sebagai artifact.
4. **Placeholder Home Shell + Theme Switcher Smoke Test:**
   - Layar awal sederhana menampilkan sampel paragraf Bahasa Indonesia + tombol ganti tema (Sepia/Siang/Malam) untuk membuktikan tipografi & warna langsung di HP fisik.

## Ponytail Guardrails (JANGAN dikerjakan dulu)
- Jangan pasang Hilt/Dagger DI dulu — cukup manual DI / simple `AppContainer` di `Application` class.
- Jangan pasang Room, Sherpa-ONNX, atau parser buku di sprint ini.

## Acceptance Criteria
- [ ] Struktur Gradle valid & unit test dasar lulus.
- [ ] `.github/workflows/android-ci.yml` valid dan siap pakai.
- [ ] Jika HP tersambung via USB (`adb devices`), APK ter-install & layar tema Sepia/Siang/Malam tampil rapi tanpa crash.

## Judge Focus
Cek kerapian struktur proyek (zero bloat), ketepatan token warna & tipografi terhadap `docs/design.md`, dan validitas workflow CI cloud build.
