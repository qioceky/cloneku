# CloneKu

![Versi](https://img.shields.io/badge/versi-1.4.1-4F46E5)
![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84)
![Package](https://img.shields.io/badge/package-id.cloneku-64748B)

CloneKu itu pengelola multi-akun berbasis WebView buat Android. Saya bikin
karena akun Muse saya banyak, dan keluar-masuk akun di browser itu capek.
Di CloneKu tiap akun punya tempatnya sendiri: tinggal ketuk, langsung masuk
ke sesi akun itu tanpa login ulang.

Layanan bawaannya Muse AI (sampai 1.000 akun), Instagram, Facebook,
TikTok, YouTube, X, dan Threads (masing-masing sampai 100 akun). Situs lain
bisa ditambah sendiri sebagai layanan kustom, cukup isi nama dan alamatnya.

![Pratinjau tampilan CloneKu tema terang dan gelap](docs/assets/pratinjau-tampilan.png)

Gambar di atas pratinjau tampilan, bukan tangkapan layar dari HP.

## Isinya

- Tambah akun sebanyak yang dibutuhkan, beri nama sendiri, tandai favorit,
  cari, urutkan, dan saring daftar akun. Akun yang terakhir dibuka juga
  tercatat, jadi gampang balik ke yang barusan dipakai.
- Ganti akun terasa instan. CloneKu memakai satu WebView bersama dan menukar
  cookie sesi tiap kali pindah akun, jadi tidak perlu memuat ulang dari nol.
  Panel bisa diminimalkan dan dibuka lagi tanpa reload.
- Tema terang, gelap, atau mengikuti sistem. Navigasinya pill melayang di
  bawah, kartu akunnya lega, dan pengaturannya ditata ulang biar tidak
  berdesakan.
- Dialog dan pemberitahuan hasil aksi mengikuti tema aplikasi, dengan ikon
  konteks, label form, dan pesan validasi yang jelas. Aksi hapus dibedakan
  tegas dari aksi simpan, dan pemberitahuan beruntun diantrekan rapi.
- Layanan kustom bisa diedit sesudah dibuat, bukan cuma dihapus lalu dibuat
  ulang.
- Export dan import cookie per akun maupun semua akun sekaligus. Formatnya
  JSON CloneKu, EditThisCookie, dan Netscape cookies.txt, dan import-nya
  merge, bukan menimpa membabi buta. Ada juga satu file sync untuk memindah
  daftar akun beserta sesinya ke perangkat lain.
- Proxy HTTP milikmu sendiri bisa dipasang dari pengaturan. Bawaannya mati,
  dan tidak ada proxy atau kredensial apa pun yang tertanam di aplikasi.
- Video yang diunduh dari halaman web tersimpan ke `Downloads/CloneKu/`.
- Upload file dan foto dari kamera jalan di dalam WebView. Izin kamera dan
  mikrofon hanya diberikan ke host layanan yang memang diizinkan, tautan ke
  host luar dibuka di browser, dan error sertifikat SSL tidak pernah
  dilewati diam-diam.

Rincian tiap fitur, termasuk batas-batasnya, ada di
[docs/fitur.md](docs/fitur.md).

## Cara pakai

Unduh APK dari halaman
[Releases](https://github.com/qioceky/cloneku/releases), pasang, lalu tambah
akun pertamamu dari tab layanan yang kamu mau. Login seperti biasa di
halaman webnya. Sesudah itu akun tersebut tersimpan dan bisa dibuka lagi
kapan pun tanpa login ulang, selama sesinya belum kedaluwarsa dari sisi
layanan.

Butuh Android 7.0 (API 24) atau lebih baru. Package-nya `id.cloneku`.

Panduan yang lebih pelan, termasuk pindah perangkat pakai file sync, ada di
[docs/mulai-cepat.md](docs/mulai-cepat.md).

## Batas yang perlu kamu tahu

Ini bagian penting, jadi saya tulis apa adanya.

Isolasi antar akun di CloneKu bekerja lewat tukar cookie di satu WebView
bersama. Cookie tiap akun terpisah dan ditukar saat pindah akun, itu yang
membuat ganti akun cepat dan export cookie mungkin. Tapi penyimpanan web
lainnya, yaitu localStorage dan IndexedDB, dipakai bersama antar akun dalam
layanan yang sama. Untuk kebanyakan layanan itu tidak terasa. Kalau sebuah
situs menyimpan data akun di localStorage, data itu bisa terbaca akun lain
di layanan yang sama. CloneKu bukan pemisah profil sekelas aplikasi clone
berbasis virtualisasi, dan memang tidak saya klaim begitu.

Cookie sesi tersimpan apa adanya (plaintext) di perangkat, dan ikut terbawa
di file export maupun sync. Siapa pun yang memegang file itu bisa memakai
sesi akunmu. Simpan file export seperti kamu menyimpan kata sandi, dan
jangan kirim ke orang lain. Password proxy tidak pernah ikut ditulis ke
file export atau sync.

Penjelasan lengkapnya ada di [docs/keamanan.md](docs/keamanan.md).

## Status

CloneKu aplikasi pribadi yang saya pakai sendiri dan saya buka untuk umum.
Versi 1.4.1 memperbaiki panel header Beranda yang memanjang memenuhi
layar pada 1.4.0. Versi 1.4.0 mengganti dialog dan pemberitahuan bawaan
dengan tampilan
sendiri yang mengikuti tema terang/gelap, lalu memperkaya visual beranda,
kartu akun, pengaturan, dan layar WebView agar tidak terasa polos. Fitur
intinya sama seperti versi sebelumnya, dan data dari versi lama tetap
dipakai.

Riwayat tiap versi ada di [CHANGELOG.md](CHANGELOG.md).

## Dokumentasi

- [Fitur dan batasnya](docs/fitur.md)
- [Mulai cepat](docs/mulai-cepat.md)
- [Keamanan dan privasi](docs/keamanan.md)
- [Changelog](CHANGELOG.md)

## Build

Build rilis dilakukan lewat GitHub Actions dengan keystore tetap yang sama
sejak rilis pertama, jadi APK versi baru bisa dipasang menimpa versi lama.
minSdk 24, targetSdk 35.

## Lisensi

Belum ada berkas lisensi di repo ini. Kode bisa dibaca dan dipelajari,
tapi anggap saja belum ada izin pakai ulang sampai berkas lisensinya ada.
