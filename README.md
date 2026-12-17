# HR Portal BR — Android

Aplikasi HR Portal BR untuk Android, menggunakan Kotlin, Jetpack Compose, Firebase Authentication, dan Cloud Firestore.

- Android application ID: `com.belgindo.hrportal`
- Nama aplikasi: `HR Portal BR`
- Versi awal: `1.0.0`
- Build otomatis: GitHub Actions
- Ekspor Excel: tidak disertakan.

## Struktur folder

```text
HR-Portal-BR/
├── .github/workflows/android-build.yml  # Build APK otomatis
├── app/
│   ├── google-services.json             # Konfigurasi Firebase Android
│   ├── src/main/
│   │   ├── java/com/belgindo/hrportal/  # Source Kotlin
│   │   ├── res/                         # Resource Android
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── gradle/wrapper/                      # Konfigurasi Gradle wrapper
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
└── README.md
```

## Upload ke GitHub

1. Buat repository baru bernama `HR-Portal-BR` di GitHub.
2. Pilih repository **Private** karena ini aplikasi internal perusahaan.
3. Extract ZIP proyek ini di komputer.
4. Buka folder `HR-Portal-BR`, lalu upload seluruh isi folder ke root repository GitHub (jangan mengupload folder pembungkus tambahan).
5. Pastikan file `.github/workflows/android-build.yml` ikut terunggah.
6. Setelah commit ke branch `main`, buka tab **Actions**. Workflow **Android APK Build** akan berjalan otomatis.

## Mengunduh APK hasil build

1. Buka repository GitHub → **Actions**.
2. Pilih workflow **Android APK Build** yang berhasil.
3. Buka detail run terbaru.
4. Di bagian **Artifacts**, unduh `HR-Portal-BR-debug-apk`.
5. Extract ZIP artifact untuk memperoleh file APK.

Build otomatis berjalan saat ada push ke branch `main`/`master`, pull request ke branch tersebut, atau dijalankan manual melalui **Actions → Run workflow**.

## Build lokal (opsional)

Memerlukan JDK 17, Android SDK, dan Gradle 8.9:

```bash
gradle assembleDebug
```

APK debug berada di `app/build/outputs/apk/debug/`.

## Firebase

`app/google-services.json` adalah konfigurasi Firebase untuk package `com.belgindo.hrportal`. Jangan memasukkan Firebase Admin service-account JSON, Supabase secret/service-role key, atau file signing ke repository. File-file tersebut tidak diperlukan untuk build APK debug.

Sebelum login Google diuji, pastikan SHA-1/SHA-256 signing certificate yang dipakai sudah didaftarkan di Firebase Console dan Google provider aktif. Build CI debug menggunakan signing debug otomatis dari Android Gradle Plugin; untuk login Google, daftarkan fingerprint debug yang sesuai.

## Catatan keamanan

- Repository disarankan Private.
- Jangan pernah commit `serviceAccount.json`, `hr_local.json`, Supabase secret/service-role key, atau keystore release.
- `google-services.json` berisi konfigurasi client Firebase Android, bukan service-account key.
- APK dari workflow ini adalah **debug APK**, bukan APK release untuk distribusi produksi.
