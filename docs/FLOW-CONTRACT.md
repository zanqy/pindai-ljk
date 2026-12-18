# Flow Contract - Pindai LJK

Status: approved (desain disetujui, implementasi v1 berjalan)
Tanggal: 18 Desember 2026
Pemilik: Za Sd
Versi target: v1 offline Android

## 1. Maksud produk

Pindai LJK membantu guru memeriksa LJK kertas sekolah yang berisi 35 soal pilihan ganda dalam 3 blok (15/15/5), dengan jawaban berupa huruf A-E yang dicoret X dan satu QR posisi di kanan atas. Guru cukup memfoto lembar; app mendeteksi QR, meluruskan lembar, membaca coretan X, menandai sel yang ragu, menghitung skor dari kunci, lalu menyimpan hasil. Semua diproses di HP tanpa internet, dan kertas LJK tetap dipakai seperti sekarang.

## 2. Aktor dan hak

| Aktor | Bisa apa | Tidak bisa apa |
|---|---|---|
| Guru | Membuat sesi ujian, mengisi kunci, memindai lembar, memutuskan item ragu, melihat hasil, ekspor CSV, menghapus sesi | Memindai lembar tanpa QR template; menilai esai; memfinalkan lembar yang masih punya item ragu |
| App | Mendeteksi QR, meluruskan, membaca grid 35 x 5, menandai ragu/dobel/kosong, menghitung skor | Memilih jawaban saat ragu; mengarang nilai; mengenali nama tulisan tangan sebagai identitas resmi |

## 3. Alur inti

| ID | Alur | Entry | Langkah | Sukses | Gagal + pulih | Back/exit | Data berubah |
|---|---|---|---|---|---|---|---|
| CORE-01 | Siapkan ujian | Beranda > "Ujian baru" | Pilih template LJK 35 PG, isi nama ujian/mapel/kelas, isi kunci A-E untuk 35 nomor, simpan | Sesi tersimpan, status "Siap" | Kunci kurang: nomor kosong ditandai, tombol simpan terkunci sampai lengkap | Draft tersimpan, kembali ke Beranda | exam, answer_key |
| CORE-02 | Pindai lembar | Tombol "Mulai pindai" di sesi | Arahkan kamera ke lembar; QR terbaca; app luruskan, cek template, baca 35 x 5 sel, tampilkan ringkasan | Lembar tersimpan dengan status "Perlu review" atau "Selesai" | QR tidak terlihat: tetap di kamera + pesan; template beda: tolak; lembar gagal dibaca: tawarkan potret ulang | Kembali ke Beranda, progres tersimpan | sheet, scan, cell_result |
| CORE-03 | Periksa ragu | Tombol "Periksa N ragu" di Hasil | Lihat crop sel, pilih A-E atau tandai kosong, simpan dan lanjut | Item ragu terselesaikan; kalau sisa 0, lembar siap final | Gagal simpan lokal: tampilkan error dan tombol coba lagi; pilihan tidak hilang | Kembali ke Hasil; perubahan tersimpan | cell_result, sheet.status |
| CORE-04 | Hitung dan lihat hasil | Otomatis setelah review selesai | Cocokkan jawaban final dengan kunci, hitung benar/salah/kosong, nilai 0-100 | Skor final tampil dan tersimpan | Masih ada ragu: skor final belum tersedia, tombol "Periksa ragu" tetap utama | Kembali ke Beranda; hasil tersimpan | score |
| CORE-05 | Ekspor rekap | Tombol "Ekspor CSV" di Hasil/Rekap | Pilih lokasi simpan, tulis CSV berisi No Ujian, kelas, jawaban, benar, nilai, status | File CSV tersimpan | Gagal menulis file: pesan dan pilih lokasi lain | Kembali ke Rekap | export file |
| CORE-06 | Cocokkan identitas | Setelah lembar terbaca | Tampilkan crop No. Ujian/Nama; guru pilih siswa dari daftar atau ketik No. Ujian | Lembar terikat ke siswa | No. Ujian kosong: tandai "tanpa identitas", tetap bisa direview tapi tidak bisa diekspor final | Kembali ke Hasil | sheet.student |
| FAIL-01 | QR tidak ditemukan | Kamera | Pesan "QR posisi belum terlihat, pastikan kanan atas tidak tertutup"; tidak ada capture | - | Tetap di kamera, minta ulang | - | tidak ada |
| FAIL-02 | Lembar terlipat/terpotong | Kamera | App menolak capture bila QR terpotong atau grid tidak lolos cek | - | Minta ratakan lembar atau potret ulang | - | tidak ada |
| FAIL-03 | Template tidak cocok | Kamera | QR terbaca tetapi ID template bukan LJK35-V1 | - | Pesan "Lembar ini bukan template yang dipilih" | - | tidak ada |

## 4. State matrix layar

| Layar | Kosong | Loading | Isi | Error | Offline | Keyboard |
|---|---|---|---|---|---|---|
| Beranda | Belum ada sesi: tombol "Buat ujian" | Memuat sesi lokal | Daftar sesi + tombol buat baru | Gagal baca database: tombol coba lagi | Semua fitur lokal, tidak perlu internet | Tidak berlaku |
| Ujian / Kunci | Form kosong, 35 nomor kunci belum diisi | Menyimpan sesi | Form terisi + status kunci | Nomor kunci kurang ditandai inline | Semua jalan | Keyboard muncul untuk nama dan kunci |
| Kamera | Panduan arahkan QR ke bingkai | "Mencari QR..." | QR terbaca, auto-capture, progres lembar | QR hilang, template salah, atau lembar ditolak | Semua jalan | Tidak berlaku |
| Hasil | Belum ada lembar | "Membaca 35 jawaban..." | Skor sementara, grid, daftar ragu | Gagal membaca: coba potret ulang | Semua jalan | Tidak berlaku |
| Periksa ragu | Tidak ada ragu: langsung ke skor final | Menyimpan pilihan | Crop + pilihan A-E | Gagal simpan: coba lagi, pilihan tetap | Semua jalan | Tidak berlaku |
| Rekap | Belum ada hasil untuk diekspor | "Menyiapkan CSV..." | Tabel hasil + ekspor | Gagal ekspor: pilih lokasi lain | Semua jalan | Tidak berlaku |

## 5. Peta navigasi

- Root: Beranda (daftar sesi ujian).
- Detail: Beranda > Ujian > Kamera > Hasil > Periksa ragu > Hasil final.
- Modal/sheet: konfirmasi keluar kamera saat ada progres; pilih siswa; info template.
- Hardware back: Kamera > Beranda dengan konfirmasi; Hasil > Beranda; Periksa ragu > Hasil; Ujian > Beranda (draft tersimpan).
- Setelah sukses: Hasil; setelah gagal: tetap di layar dengan aksi pulih.
- Setelah sesi selesai: Rekap bisa dibuka dari Beranda.

## 6. Aturan logic dan data

- State machine sesi: draft > siap > memindai > perlu_review > final.
- State machine lembar: menunggu > diproses > perlu_review > selesai.
- State machine sel: yakin > ragu > diputuskan.
- Sumber kebenaran: database lokal (Room/SQLite) di HP; UI mengamati aliran data yang sama.
- Yang bertahan setelah restart: sesi, kunci, hasil scan, foto asli, crop bukti, override guru, status ekspor.
- Penjagaan double submit: tombol simpan/final/ekspor dinonaktifkan selama proses; aksi idempoten.
- Angka: jumlah benar disimpan integer; nilai = benar / 35 x 100, dibulatkan 2 desimal dengan aturan setengah ke atas; tidak ada nilai final jika masih ada ragu.
- Zona waktu: tanggal sesi memakai zona waktu perangkat (WIB).
- Invariant: total soal 35; satu jawaban final per nomor; jumlah ragu tersisa = item berstatus ragu; foto asli tidak diubah; skor final hanya setelah ragu 0; QR template wajib cocok.
- Template: LJK35-V1, 3 blok 15/15/5, satu QR kanan atas payload `LJK35-V1|POS`.

## 7. Platform floor

- OS minimum: Android 8.0 (API 26).
- Database/API: Room/SQLite; CameraX; OpenCV Android; ZXing core untuk QR (offline). Tidak ada Google Play Services wajib.
- Permission: CAMERA; ekspor memakai Storage Access Framework / MediaStore tanpa izin storage luas; tanpa INTERNET.
- Perangkat uji: HP Android user; tidak memakai emulator.
- Breakpoint layout: HP portrait 360-430 dp; tablet tidak dioptimalkan di v1.

## 8. Non-goals

- Menilai esai atau jawaban uraian.
- Ujian online, sinkron cloud, akun, atau multi-pengguna.
- OCR nama tulisan tangan sebagai identitas otomatis.
- Mengubah format LJK sekolah atau mencetak ulang massal.
- Aplikasi iOS atau web.

## 9. Asumsi

- LJK yang dipakai adalah template sekolah 35 PG, 3 blok 15/15/5, satu QR posisi kanan atas, A4 portrait.
- Satu lembar difoto satu per satu; QR harus terlihat; lembar tidak terlipat berat.
- Identitas siswa dikonfirmasi manual (pilih dari daftar atau isi No. Ujian); nama tulisan tangan tidak dianggap identitas resmi.
- Kunci jawaban diisi guru; app tidak menebak kunci.
- Master asli belum tersedia; template PDF adalah rekonstruksi. Akurasi wajib diuji pada cetakan asli sebelum diklaim.

## 10. Persetujuan

Disetujui oleh: Za Sd
Tanggal: 18 Desember 2026
Catatan: Mockup alur 4 layar disetujui; lanjut scaffolding APK v1.
