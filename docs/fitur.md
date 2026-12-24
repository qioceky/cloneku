# Fitur CloneKu

Balik ke [README](../README.md).

## Layanan dan akun

Layanan bawaan: Muse AI (maksimal 1.000 akun), Instagram, Facebook,
TikTok, YouTube, X, dan Threads (masing-masing maksimal 100 akun). Situs
lain bisa ditambah sebagai layanan kustom dengan nama dan alamat sendiri,
dan sejak 1.3.0 layanan kustom itu bisa diedit lagi sesudah dibuat.

Tiap akun bisa diberi nama sendiri, ditandai favorit, dicari, diurutkan,
dan disaring. Akun yang terakhir dibuka tercatat, jadi daftar bisa
diurutkan dari yang paling baru dipakai. Menghapus akun ikut menghapus
cookie tersimpan akun itu.

## Ganti akun

CloneKu memakai satu WebView bersama. Saat pindah akun, cookie sesi akun
sebelumnya disimpan lalu cookie akun tujuan dipasang, jadi halamannya
langsung masuk sebagai akun itu. Panel bisa diminimalkan dan dibuka lagi
tanpa reload.

Batasnya: localStorage dan IndexedDB dipakai bersama antar akun dalam
layanan yang sama. Penjelasan dan akibatnya ada di
[keamanan.md](keamanan.md).

## Tema dan tampilan

Tema terang, gelap, atau mengikuti sistem. Navigasi utama berupa pill
melayang di bawah dengan tab AI, Media Sosial, dan Akun. Kartu akun dan
halaman pengaturan ditata ulang supaya daftar yang panjang tetap enak
dipindai. Dialog dan pemberitahuan hasil aksi mengikuti tema yang aktif,
dengan ikon konteks dan pesan validasi di dekat kolom isian.

## Export, import, dan sync

Cookie bisa di-export dan di-import per akun maupun semua akun sekaligus.
Format yang didukung: JSON CloneKu, EditThisCookie, dan Netscape
cookies.txt. Import bersifat merge, jadi cookie yang sudah ada tidak
langsung tertimpa semua.

Untuk pindah perangkat ada satu file sync yang membawa daftar akun,
favorit, dan cookie. Password proxy tidak pernah ikut ditulis ke file
export maupun sync.

File-file ini berisi cookie sesi apa adanya. Perlakukan seperti kata
sandi. Lihat [keamanan.md](keamanan.md).

## Proxy

Proxy HTTP milikmu sendiri bisa dipasang dari pengaturan, lengkap dengan
host, port, dan username/password bila proxy-mu membutuhkannya. Bawaannya
mati. CloneKu tidak membawa proxy bawaan dan tidak ada kredensial apa pun
yang tertanam di aplikasi.

## Unduhan, upload, dan izin

Video yang diunduh dari halaman web tersimpan ke `Downloads/CloneKu/`.
Upload file dan mengambil foto dari kamera didukung di dalam WebView.

Izin kamera dan mikrofon dari halaman web hanya diberikan untuk host
layanan yang diizinkan. Tautan ke host di luar daftar itu dibuka di
browser bawaan. Error sertifikat SSL tidak dilewati: halaman yang
sertifikatnya bermasalah tidak akan dimuat diam-diam.
