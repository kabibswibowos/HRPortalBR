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
