# CegahKu (aplikasi Android, peran Pasien)

Prototipe aplikasi pencegahan stunting untuk orang tua dan ibu hamil.
Kotlin + Jetpack Compose, tema biru dan putih, maskot ibu dan anak beranimasi.

## Cara membuka
1. Buka Android Studio, pilih **File > Open**, lalu pilih folder `CegahKu` ini.
2. Tunggu Gradle Sync selesai (pertama kali butuh internet untuk mengunduh Gradle dan library).
3. Pasang database: buat proyek Supabase, lalu jalankan `supabase/cegahku_supabase.sql` sekali di SQL Editor. Untuk prototipe, matikan konfirmasi email di Authentication.
4. Isi `local.properties` dengan `SUPABASE_URL=` dan `SUPABASE_KEY=` (publishable key, bukan secret key) dari menu Connect.
5. Jalankan di emulator atau HP (Android 8.0 / API 26 ke atas).
6. Website: isi `js/config.js` di repo CegahKu-Web dengan Project URL dan publishable key yang sama. Admin pertama dibuat lewat SQL Editor dengan `jadikan_admin`, lalu admin membuat akun nakes di website (butuh Edge Function `kelola-akun`).

## Isi prototipe
- Akun: daftar dan masuk sebagai pasien, lalu isi data anak.
- Beranda: sapaan, kartu utama dengan maskot beranimasi (anak masuk, ibu muncul, lalu pose sesuai status), fitur, tenaga kesehatan online, riwayat.
- Anak: kurva z-score tinggi menurut umur, catat pengukuran bulanan (maskot berganti ke pose mengukur).
- Cek gejala dan asupan: orang tua menjawab pertanyaan (gejala dan riwayat penyakit anak, lingkungan rumah, asupan makan) yang dikelola nakes di website, lalu mengirimnya ke tenaga kesehatan.
- Konsultasi: chat terkunci sampai tenaga kesehatan mengirim rekomendasi. Rekomendasi dan balasan dari website nakes muncul secara real-time.
- Rekomendasi dan riwayat: pasien hanya melihat teks saran, tidak ada vonis stunting, skor, atau kategori risiko.
- Profil: bagian ibu (fase hamil/nifas/menyusui, tinggi, LILA, Hb, penyakit, risiko) hanya bisa dilihat karena diisi nakes; bagian anak dibatasi pemantauannya sampai 5 tahun (60 bulan).
- SOS: pilih kondisi, hitung mundur 5 detik yang bisa dibatalkan, lokasi HP dikirim ke rumah sakit terdekat, status penjemputan dari admin rumah sakit, tombol telepon 112.

## Catatan
- Kalkulator WHO baru mencakup usia 0 sampai 24 bulan, jadi status anak 25 sampai 60 bulan belum tampil sampai tabel `standar_who` di database diisi.
- Asupan detail (protein, karbohidrat, serat) belum dibuat; sementara pertanyaan asupan masih umum.
- Akun, data ibu, anak, pengukuran, dan daftar nakes dibaca dari Supabase (`data/AccountRepository.kt`). Konsultasi, chat, dan SOS ada di `data/ConsultationRepository.kt`.
- Nilai standar WHO di `domain/WhoGrowthCalculator.kt` masih perkiraan; ganti dengan tabel LMS WHO lengkap sebelum dipakai sungguhan.
- Tahap berikutnya: Room untuk offline, dan notifikasi saat aplikasi ditutup.
