# HR Portal BR — Android

Aplikasi administrasi HR untuk Android, menggunakan Kotlin, Jetpack Compose, Firebase Authentication, dan Cloud Firestore.

- Android application ID: `com.belgindo.hrportal`
- Nama aplikasi: `HR Portal BR`
- Versi sumber: `1.1.0` (pembaruan penyelarasan fitur desktop)
- Build otomatis: GitHub Actions
- Ekspor Excel: tidak disertakan pada Android.

## Pembaruan 1.1.0

Pembaruan ini menyelaraskan alur dan aturan Android dengan aplikasi desktop Hadiranku pada `HRPOrtal.zip`.

- Dashboard: karyawan aktif, pelamar menunggu, hadir, belum absen/tidak masuk, terlambat, dan daftar aktivitas harian.
- Dashboard menggunakan jam kerja masing-masing karyawan dan memperhitungkan status pengajuan tidak masuk yang disetujui.
- Data karyawan: filter karyawan tetap/pelamar/nonaktif, pencarian nama/email/posisi, filter perangkat terikat/bebas, pengaturan jabatan, bagian kerja, jam masuk/pulang, dan status.
- Tindakan karyawan: reset perangkat dengan konfirmasi dan hapus profil untuk pendaftaran ulang. Riwayat absensi tidak dihapus.
- Detail karyawan: menampilkan data profil, identitas foto yang tersimpan, ID perangkat, dan ringkasan riwayat cuti/tidak masuk/izin terlambat.
- Riwayat absensi: filter tanggal `YYYY-MM-DD`, pencarian, jam masuk/pulang WIB, keterlambatan, jarak, skor wajah, catatan sinkronisasi waktu/wajah/spoof/radius, dan tautan peta jika koordinat tersedia.
- Pengajuan tidak masuk dan izin terlambat: rincian rentang tanggal, alasan, status, lampiran (jalur file), persetujuan/penolakan; persetujuan izin terlambat menetapkan `allowedTime` dari `requestedTime` seperti desktop.
- Lembur: menampilkan waktu mulai/selesai, durasi, status, dan alasan; tidak meminta persetujuan HR karena desktop juga tidak memerlukannya.
- Log percobaan verifikasi dan pengaturan lokasi/radius/akurasi/ambang wajah/spoof/kontak HR.
- Aturan hitung cuti pada `logic.py` desktop dipindahkan ke repository Android: kuota 12, potongan Lebaran 6, Senin/Sabtu/tanggal merah dihitung 3, Selasa–Jumat 1 per hari, Minggu tidak dihitung.

## Batasan yang memerlukan backend tepercaya

Aplikasi desktop memakai Supabase Storage dengan `supabase_secret_key` yang hanya tersimpan pada komputer HR. Kunci tersebut **tidak boleh ditanam di APK**.

Karena ZIP yang diberikan belum menyertakan Cloud Function/API aman untuk Storage, tindakan berikut belum dipindahkan menjadi operasi langsung di Android:

1. Mengunduh dan menampilkan byte foto KTP, foto master wajah, foto absensi, serta lampiran privat.
2. Menghapus file foto master saat profil dihapus.
3. Menjalankan pembersihan foto bulanan di folder `attendance` dan `attempts` di bucket `absensi`.

Saat ini Android menampilkan path lampiran/foto sebagai informasi, tetapi tidak mengunduh konten privat. Penghapusan profil Android menghapus dokumen `employees` saja; file foto master tetap berada di Storage sampai layanan backend tepercaya menghapusnya. Riwayat absensi Firestore tetap dipertahankan.

Untuk menyelesaikan tiga kemampuan tersebut secara aman, tambahkan endpoint/Cloud Functions yang memvalidasi akun HR, lalu melakukan operasi Supabase di sisi server. Jangan pernah menambahkan `serviceAccount.json`, Supabase secret/service-role key, atau kredensial administrator ke APK.

## Struktur folder

```text
HR-Portal-BR/
├── .github/workflows/android-build.yml
├── app/
│   ├── google-services.json
│   ├── src/main/
│   └── build.gradle.kts
├── gradle/wrapper/gradle-wrapper.properties
├── build.gradle.kts
├── gradle.properties
└── settings.gradle.kts
```

## Upload ke GitHub dan build APK

1. Buat repository **Private** bernama `HR-Portal-BR`.
2. Extract ZIP proyek ini.
3. Upload isi folder `HR-Portal-BR` ke root repository (bukan folder pembungkusnya).
4. Pastikan folder `.github/workflows` ikut terunggah.
5. Push ke branch `main`/`master`, atau jalankan **Actions → Android APK Build → Run workflow**.
6. Buka hasil workflow yang berhasil, lalu unduh artifact `HR-Portal-BR-debug-apk`.

Workflow membangun APK debug menggunakan JDK 17 dan Gradle 8.9. APK debug bukan APK release untuk distribusi Play Store.

## Build lokal

Memerlukan JDK 17, Android SDK, dan Gradle 8.9:

```bash
gradle assembleDebug
```

APK debug berada di `app/build/outputs/apk/debug/`.

## Firebase

`app/google-services.json` adalah konfigurasi client Firebase Android untuk package `com.belgindo.hrportal`, bukan service-account key. Pastikan provider Google aktif dan SHA-1/SHA-256 sertifikat build didaftarkan di Firebase Console.

## Catatan keamanan

- Gunakan repository Private untuk proyek internal.
- Jangan pernah commit `serviceAccount.json`, `hr_local.json`, Supabase secret/service-role key, atau keystore release.
- Pastikan Firestore Security Rules memeriksa hak HR/Admin pada setiap koleksi; pemeriksaan UI Android bukan pengganti aturan keamanan server.


## Persistent APK signing (important)

Release APKs must always be signed with the exact same private keystore that signed the APK already installed on devices. Do not create a new keystore and expect it to update an existing installation.

Untuk build release tanpa mendaftarkan ulang SHA Firebase, GitHub Actions wajib menggunakan private keystore yang menghasilkan fingerprint terdaftar berikut:

- SHA-1: `80:75:2e:63:30:01:fc:a6:26:08:a4:dc:aa:da:b6:09:7c:84:0c:25`
- SHA-256: `1d:25:2f:5f:1a:86:e6:4d:12:d3:10:97:6a:e2:9b:f8:1c:a1:22:1f:99:4a:b9:b2:ed:e4:6e:b6:86:69:c7:72`

Tambahkan GitHub Actions repository secrets berikut menggunakan keystore lama yang cocok dengan kedua fingerprint di atas:

- `ANDROID_KEYSTORE_BASE64`: isi file `.jks`/`.keystore` yang sudah ada, dalam format Base64.
- `ANDROID_KEYSTORE_PASSWORD`: password keystore.
- `ANDROID_KEY_ALIAS`: alias key.
- `ANDROID_KEY_PASSWORD`: password key.

Workflow membangun `assembleRelease`, memverifikasi SHA-1 dan SHA-256 APK terhadap fingerprint di atas, lalu mengunggah artifact `HR-Portal-BR-release-apk`. Jika fingerprint berbeda, build sengaja dihentikan agar APK salah sertifikat tidak terdistribusi. Pull request hanya membangun APK debug. Jangan pernah commit keystore atau password ke repository.

**Penting:** `google-services.json`, package name, Firebase Project ID, dan ikon aplikasi dipertahankan. Firebase tidak perlu didaftarkan ulang selama APK ditandatangani dengan private key yang sama. Fingerprint saja tidak dapat digunakan untuk membuat ulang private key. Jika private keystore yang menghasilkan fingerprint tersebut tidak tersedia, tidak ada cara teknis untuk menghasilkan APK dengan sertifikat yang sama hanya dari SHA-1/SHA-256; jangan menggantinya dengan keystore baru jika targetnya memperbarui instalasi lama tanpa registrasi ulang.
