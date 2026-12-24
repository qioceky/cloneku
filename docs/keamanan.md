# Keamanan dan privasi

Balik ke [README](../README.md).

Bagian ini ditulis apa adanya, termasuk batasnya. CloneKu alat bantu
pribadi, bukan brankas.

## Cara isolasi akun bekerja

CloneKu memakai satu WebView bersama untuk semua akun. Yang dipisah per
akun adalah cookie: saat pindah akun, cookie akun sebelumnya disimpan dan
cookie akun tujuan dipasang sebelum halaman dimuat. Itu yang membuat ganti
akun cepat dan export cookie per akun mungkin.

Yang tidak terpisah: localStorage dan IndexedDB. Keduanya dipakai bersama
antar akun dalam layanan yang sama, karena memang hanya ada satu WebView.
Kalau sebuah situs menyimpan data yang terikat akun di localStorage atau
IndexedDB, data itu bisa terbaca saat akun lain di layanan yang sama
dibuka. Untuk layanan bawaan CloneKu, sesi loginnya bertumpu pada cookie,
jadi pemisahan akunnya berjalan. Tapi jangan anggap CloneKu setara aplikasi
clone berbasis virtualisasi yang memisah seluruh data aplikasi.

## Cookie tersimpan apa adanya

Cookie sesi tiap akun tersimpan plaintext di penyimpanan aplikasi di
perangkatmu, dan ikut terbawa apa adanya di file export dan file sync.
Tidak ada enkripsi tambahan di atasnya.

Artinya:

- Siapa pun yang bisa membaca penyimpanan aplikasi CloneKu di perangkatmu
  bisa mengambil cookie itu. Di HP yang tidak di-root, penyimpanan
  aplikasi tertutup dari aplikasi lain, tapi tetap jaga perangkatmu.
- Siapa pun yang memegang file export atau sync bisa memakai sesi akunmu
  tanpa tahu kata sandinya. Simpan file itu seperti kata sandi, jangan
  bagikan, dan hapus salinan yang tidak perlu.

## Yang tidak ikut file export

Password proxy tidak pernah ditulis ke file export maupun sync. Pengaturan
proxy lain pun tidak dibawa file sync; pasang ulang sendiri di perangkat
baru.

## Proxy dan kredensial

Proxy bersifat opsional dan bawaannya mati. Kalau kamu memasangnya, yang
dipakai proxy milikmu sendiri yang kamu isi manual. CloneKu tidak membawa
proxy bawaan, akun bawaan, atau kredensial tertanam apa pun.

## Izin web dan tautan luar

Halaman web yang meminta kamera atau mikrofon hanya dilayani bila host-nya
termasuk layanan yang diizinkan, dan tetap lewat izin runtime Android.
Tautan ke host di luar daftar layanan dibuka di browser bawaan, bukan di
dalam WebView akun. Error sertifikat SSL tidak dilewati: CloneKu tidak
memuat halaman yang sertifikatnya gagal diverifikasi.

## Menghapus akun

Menghapus akun ikut menghapus cookie tersimpan akun itu dari perangkat.
Cookie yang sudah terlanjur ada di file export lama tentu tetap ada di
file itu sampai kamu menghapus filenya sendiri.
