# CloneKu — Spesifikasi Gabungan (disetujui user 2026-12-06 "Gas, buat sesuai daftar ini")

Nama: **CloneKu** · Package: `id.cloneku` · Bahasa UI: Indonesia
Basis: clean-room dari perilaku teramati Muse Multi Akun 1.4, Ngewed Clone 0.3.11, Ngewed Clone SG 0.3.16-sg (laporan bedah di `~/workspace/muse-multi-akun-bedah/`, `~/workspace/ngewed-clone-bedah/`, `~/workspace/ngewed-clone-sg-bedah/`). Tanpa menyalin kode/aset mereka.

## Fitur v1

1. Layanan: Muse AI (maks 1.000 akun) + Instagram/Facebook/TikTok/YouTube/X/Threads (maks 100) + layanan kustom bebas (nama + URL, maks 100, host allowlist otomatis dari URL).
2. Akun: tambah, ganti nama (kosong = default "<nomor> <layanan>"), favorit, cari, hapus dengan konfirmasi. Tab AI / Media Sosial / Akun. Minimize panel tanpa reload (cache 1 WebView).
3. Isolasi: tukar cookie di satu WebView bersama (ganti akun instan, mendukung export cookie). Bukan setDataDirectorySuffix.
4. Cookie & sinkronisasi: export/import per-akun + semua (JSON sendiri, EditThisCookie, Netscape cookies.txt, merge), 1 file sync antar perangkat (daftar akun + favorit + cookie). Password proxy TIDAK ikut file sync/export.
5. Proxy: terapan via AndroidX WebKit ProxyController, milik user sendiri, default OFF, toggle + dialog manual (host/port/username/password + tampilkan password + pakai default kosong). Tanpa kredensial tertanam.
6. Download video: DownloadListener + tangkap blob sejak dibuat + bridge, fallback HttpURLConnection via proxy, terakhir DownloadManager. Simpan ke Downloads/CloneKu/.
7. WebView: JavaScript + DOM storage, upload file + foto kamera, izin web kamera/mikrofon hanya untuk host allowlist + izin runtime, host di luar allowlist ke browser eksternal, state save/restore, tanpa override SSL.

## Perbaikan dari temuan bedah

- Hapus akun ikut menghapus cookie tersimpan akun itu (di aplikasi asal tertinggal yatim).
- Password proxy tidak ditulis ke file export/sync.
- Tidak ada kredensial bersama tertanam; tidak ada logo sisa layanan yang sudah dihapus.

## Build

- Hanya via GitHub Actions (Gradle tidak bisa jalan di VM ini). Keystore JKS pin dibuat sebelum rilis pertama, master di `~/workspace/cloneku-signing/` (password tidak dicatat), secret di repo. Verifikasi rilis: conclusion run + artefak terunduh + apksigner resmi cocok pin.
- Mockup tampilan dipilih user sebelum kode UI ditulis.
- GAYA DIKUNCI user 2026-12-06: **C — Modern Minimal Soft** (latar biru-abu pucat #F3F6FB, kartu putih radius 20 + border tipis #E2E8F0 + elevasi lembut, satu aksen indigo #4F46E5, tile ikon #EEF2FF, teks gelap #1F2430). Menggantikan D — Liquid Glass (v1.0.0–v1.1.0) atas permintaan user "Ganti tema ke modern style minimalis". Mockup: `mockup/C-minimal-soft.png`.
