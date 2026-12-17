# Changelog 1.1.0

- Menyelaraskan repository Firestore dengan nama koleksi desktop (`employees`, `attendance`, `absences`, `late_permissions`, `overtimes`, `attempts`, `config`).
- Menambahkan perhitungan keterlambatan WIB dan catatan verifikasi check-in/check-out.
- Menambahkan filter tanggal riwayat absensi dan tautan peta koordinat.
- Menambahkan pencarian serta filter perangkat pada daftar karyawan.
- Menambahkan bagian kerja (`workArea`) saat memperbarui profil.
- Menyamakan persetujuan izin terlambat agar `allowedTime` memakai `requestedTime`.
- Menambahkan durasi lembur dan log percobaan verifikasi.
- Menambahkan perhitungan saldo cuti sesuai fungsi murni `logic.py` desktop.
- Tidak memasukkan rahasia Supabase ke APK; fitur foto dan retensi memerlukan backend tepercaya.


### Ikon aplikasi
- Menambahkan ikon launcher HR Portal BR untuk seluruh density Android (mdpi hingga xxxhdpi).
- Mengatur `android:icon` dan `android:roundIcon` pada manifest agar ikon tampil pada launcher perangkat.
- Menyertakan master ikon 512×512 untuk kebutuhan distribusi.
