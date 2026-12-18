# QA Report - Pindai LJK v0.1

## Build
- Perintah: `JAVA_HOME=~/jdk21 ANDROID_HOME=~/Android/Sdk ./gradlew :app:assembleDebug`
- Hasil: BUILD SUCCESSFUL (build pertama 5m 56s; incremental 14s)
- APK: `PindaiLJK-0.1-debug.apk` (34 MB)
- Package: `com.sman3pb.pindailjk`, versionName `0.1`, minSdk 26, targetSdk 36
- Permission: CAMERA saja (INTERNET dan ACCESS_NETWORK_STATE sudah dihapus lewat manifest merge)

## Verifikasi yang sudah dilakukan
- `aapt dump badging`: package, label "Pindai LJK", launchable activity `MainActivity`.
- `aapt dump permissions`: hanya CAMERA.
- Simulasi logika baca (template subtraction + Otsu + alignment) pada gambar contoh 35 PG: jawaban terbaca, ragu terdeteksi di nomor 7, 27, 33.
- QR template `LJK35-V1|POS` sudah diuji decode di PDF.

## Belum diverifikasi
- Instalasi dan jalan di HP Android fisik. Tidak ada emulator/KVM; pengujian perangkat dilakukan user setelah APK dikirim.
- Akurasi pada foto asli (cetakan, pensil/bolpoin, bayangan, miring) belum diuji.

## Known gaps v1
- Capture masih manual lewat tombol "Potret lembar"; belum auto-capture saat QR stabil.
- Identitas siswa diketik manual di field "No. Ujian (opsional)"; belum ada QR per siswa/OCR.
- Hasil scan disimpan di memori sesi; kunci jawaban tersimpan di SharedPreferences. Daftar hasil belum bertahan setelah app ditutup.
- Hanya template `LJK35-V1` 35 PG; belum esai, belum multi-template.
- Belum ada galeri/fallback impor foto.
- Threshold ragu masih nilai awal; perlu kalibrasi dengan lembar cetak asli.
