# CloneKu

Pengelola multi-akun WebView untuk Android: Muse AI (maks 1.000 akun),
Instagram/Facebook/TikTok/YouTube/X/Threads (maks 100), plus layanan kustom bebas.

## Fitur

- Tambah, ganti nama, favorit, cari, dan hapus akun; tab AI / Media Sosial / Akun.
- Isolasi akun dengan tukar cookie di satu WebView bersama; minimize tanpa reload.
- Export/import cookie per akun dan semua akun (JSON CloneKu, EditThisCookie,
  Netscape cookies.txt) dengan merge; satu file sync antar perangkat.
- Proxy HTTP terapan milik user (AndroidX WebKit ProxyController), default OFF.
- Download video (tangkap blob, HttpURLConnection via proxy, DownloadManager)
  ke `Downloads/CloneKu/`.
- Upload file dan foto kamera di WebView; izin kamera/mikrofon hanya untuk
  host layanan yang diizinkan.

## Catatan keamanan

Cookie sesi tersimpan di perangkat dan ikut file export/sync — jangan bagikan
file tersebut ke orang lain. Password proxy tidak pernah ditulis ke file
export/sync. Aplikasi tidak membawa kredensial tertanam apa pun.

## Build

Build rilis dilakukan lewat GitHub Actions dengan keystore tetap (JKS) yang
di-pin sejak rilis pertama. Package `id.cloneku`, minSdk 24, targetSdk 35.
