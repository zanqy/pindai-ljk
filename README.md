# Pindai LJK

Aplikasi Android offline untuk memindai LJK sekolah 35 soal pilihan ganda, meluruskan lembar berdasarkan QR posisi atau tepi kertas, membaca coretan X dengan template subtraction, menandai jawaban ragu, dan menghitung skor dari kunci.

## Status

Versi 0.5 (debug). APK tersedia di halaman Releases.

## Alur

1. Atur ujian dan kunci jawaban 35 nomor.
2. Pindai lembar: potret LJK yang sudah memakai QR `LJK35-V1|POS` di kanan atas.
3. App mendeteksi QR atau tepi kertas, meluruskan lembar, lalu menampilkan halaman "Hasil proses" berisi foto lembar setelah diluruskan.
4. Periksa jawaban yang ditandai ragu.
5. Lihat hasil dan ekspor CSV.

## Template LJK

LJK harus memakai template hasil rekonstruksi dengan QR posisi di kanan atas. Template terbaru memakai QR 30 mm (v2) supaya lebih mudah terbaca; file ada di `dokumen/ujian/LJK 35 PG - Template Sekolah - QR v2.pdf` pada folder data sekolah. Lembar v1 dengan QR 20 mm masih didukung kalau QR-nya terbaca. Lembar lama tanpa QR belum bisa dipakai.

## Build

```bash
JAVA_HOME=~/jdk21 ANDROID_HOME=~/Android/Sdk ./gradlew :app:assembleDebug
```

## Batasan v0.5

- Capture manual lewat tombol "Potret lembar"; belum auto-capture.
- Identitas siswa diketik manual di field No. Ujian.
- Hasil scan tersimpan di memori sesi; kunci jawaban tersimpan di SharedPreferences.
- Hanya template LJK35-V1 35 PG; belum esai.
- Threshold ragu masih nilai awal; perlu kalibrasi dengan cetakan asli.

Dokumen desain: `docs/FLOW-CONTRACT.md`, `docs/QA-REPORT.md`.
