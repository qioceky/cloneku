# Changelog

Semua perubahan penting CloneKu dicatat di sini, versi terbaru di atas.

## [1.4.1] - 2026-12-25

### Diperbaiki

- Panel header Beranda tidak lagi memanjang memenuhi layar. Pada 1.4.0
  dekorasi latar header ikut menentukan tinggi panel, sehingga statistik,
  pencarian, daftar layanan, dan navbar terdorong keluar layar dan yang
  terlihat hanya header di atas ruang kosong. Dekorasi kini tidak
  menentukan ukuran panel; tinggi header mengikuti isinya.

## [1.4.0] - 2026-12-24

Dialog, pemberitahuan, dan tampilan dirapikan agar konsisten di tema
terang dan gelap.

### Diubah

- Semua dialog (ganti nama, hapus akun dan layanan, pilihan sortir dan
  filter, layanan kustom, proxy, format export, pengaturan, menu akun, dan
  menu halaman WebView) memakai tampilan sendiri: ikon konteks, tombol
  utama terisi, dan aksi hapus berwarna bahaya yang jelas.
- Form dialog berlabel dengan pesan validasi di dekat kolomnya; isian tidak
  hilang saat data belum valid, termasuk host dan port proxy.
- Pemberitahuan hasil aksi memakai pill melayang berikon status yang
  mengikuti tema, diantrekan agar tidak bertumpuk, dan pesan yang sama
  beruntun tidak diulang.
- Beranda, kartu layanan dan akun, navbar, pencarian, pengaturan, serta
  layar WebView diperkaya visualnya: tile ikon berwarna khas layanan,
  dekorasi latar halus, header berkarakter, dan state kosong, memuat, dan
  galat yang berilustrasi.
- Kontras teks sekunder dan tab nonaktif di tema gelap diperbaiki.

### Catatan

- Fitur inti tidak berubah: tukar cookie satu WebView, export/import
  cookie, file sync, proxy HTTP milik pengguna dengan bawaan mati, dan
  unduhan ke `Downloads/CloneKu/` tetap sama seperti versi sebelumnya.
- Data akun, cookie tersimpan, layanan kustom, dan pilihan tema dari versi
  sebelumnya tetap dipakai. APK bisa dipasang menimpa versi lama.

## [1.3.0] - 2026-12-24

Tampilan dirapikan dari tema Modern Minimal Soft versi sebelumnya.

### Ditambahkan

- Tema terang, gelap, dan mengikuti sistem.
- Sortir dan filter daftar akun.
- Catatan akun yang terakhir dibuka.
- Edit layanan kustom sesudah dibuat.
- Navbar pill melayang dan kartu akun dengan tampilan baru.
- Pengaturan ditata ulang.

### Diperbaiki

- Tukar cookie menunggu penghapusan cookie lama selesai sebelum memasang
  cookie akun berikutnya, agar sesi tidak terhapus sesudah terpasang.
- Menutup akun sesudah minimize tidak lagi menyentuh WebView yang sudah
  dihancurkan.
- Status sesi di daftar akun disegarkan sesudah kembali dari WebView.
- File impor yang rusak ditolak dengan pesan, bukan membuat aplikasi berhenti.
- Tautan subframe dari host lain tidak lagi melempar ke browser eksternal.

### Catatan

- Fitur inti tidak berubah: tukar cookie satu WebView, export/import
  cookie, file sync, proxy HTTP milik pengguna (bawaan mati), dan unduhan
  ke `Downloads/CloneKu/` tetap sama seperti versi sebelumnya.

## [1.2.0] - 2026-12-06

- Tema Modern Minimal Soft: latar biru-abu pucat, kartu putih radius besar,
  satu aksen indigo.
- Optimasi: subset font ikon, debounce pencarian, cache status sesi, dan
  minify serta shrink resource pada build rilis.

## [1.1.0] - 2026-12-06

- Ikon Font Awesome di seluruh antarmuka.
- Tampilan Liquid Glass diperbagus.

## [1.0.1] - 2026-12-06

- Perbaikan tata letak kartu layanan, pencarian, dan inset status bar.

## [1.0.0] - 2026-12-06

Rilis pertama.

- Multi-akun WebView: Muse AI sampai 1.000 akun;
  Instagram, Facebook, TikTok, YouTube, X, dan Threads sampai 100 akun;
  layanan kustom bebas.
- Isolasi akun dengan tukar cookie di satu WebView bersama, minimize tanpa
  reload.
- Export/import cookie per akun dan semua akun (JSON CloneKu,
  EditThisCookie, Netscape cookies.txt) dengan merge, plus satu file sync
  antar perangkat. Password proxy tidak ikut file export/sync.
- Proxy HTTP milik pengguna lewat AndroidX WebKit ProxyController, bawaan
  mati, tanpa kredensial tertanam.
- Unduh video ke `Downloads/CloneKu/`.
- Upload file dan foto kamera; izin kamera/mikrofon hanya untuk host
  layanan yang diizinkan; host luar dibuka di browser; tanpa melewati
  error sertifikat SSL.
