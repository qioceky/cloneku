package id.cloneku

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import androidx.core.view.WindowCompat

/** Mode tema pilihan pengguna. */
enum class ThemeMode { TERANG, GELAP, SISTEM }

/**
 * Pengelola tema Terang/Gelap/Sistem (v1.3.0).
 *
 * Cara pakai (wajib urut):
 * 1. Di awal `onCreate` setiap Activity, SEBELUM UI dibangun:
 *    `ThemeManager.apply(this)` — token [GlassUi] diisi palet yang sesuai,
 *    latar window + ikon status/navigation bar disesuaikan.
 * 2. Saat pengguna mengganti tema di pemilih:
 *    `ThemeManager.setMode(this, mode)` lalu `recreate()` — view yang sudah
 *    terlanjur dibangun membawa warna lama, jadi Activity harus dibangun ulang.
 * 3. Dialog memakai PremiumDialog yang membaca token GlassUi runtime.
 *
 * Default: instal baru = [ThemeMode.SISTEM] (mengikuti mode malam perangkat).
 * Pengguna lama (sudah punya data di `cloneku_data` sebelum fitur ini ada)
 * default-nya [ThemeMode.TERANG] supaya tampilan tidak berubah mengejutkan
 * sesudah update. Default itu ditulis permanen pada [apply] pertama, jadi
 * tidak bergeser lagi sesudahnya; pilihan pengguna selalu menang.
 */
object ThemeManager {

    private const val PREFS = "cloneku_theme"
    private const val KEY_MODE = "theme_mode"

    /** Mode tersimpan; bila belum pernah dipilih, default aman (lihat KDoc kelas). */
    fun mode(context: Context): ThemeMode {
        val saved = prefs(context).getString(KEY_MODE, null)
        return saved?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: defaultMode(context)
    }

    /** Simpan pilihan pengguna dan langsung terapkan tokennya. Pemanggil wajib `recreate()`. */
    fun setMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_MODE, mode.name).apply()
        apply(context)
    }

    /** True bila tampilan efektif gelap (mode GELAP, atau SISTEM + perangkat mode malam). */
    fun isDark(context: Context): Boolean = when (mode(context)) {
        ThemeMode.TERANG -> false
        ThemeMode.GELAP -> true
        // uiMode mencerminkan mode malam sistem walau tema aplikasi bukan
        // DayNight (tidak ada AppCompatDelegate yang menimpanya). Aman minSdk 24.
        ThemeMode.SISTEM ->
            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * Terapkan tema aktif: isi token [GlassUi], dan bila [context] Activity,
     * sesuaikan latar window (mengalahkan windowBackground terang di
     * themes.xml) serta ikon status/navigation bar (gelap di tema terang,
     * terang di tema gelap). Panggil sebelum UI dibangun.
     */
    fun apply(context: Context) {
        // Kunci default pada pemakaian pertama agar tidak bergeser (mis.
        // instal baru yang menambah akun sebelum sempat membuka pemilih tema).
        if (!prefs(context).contains(KEY_MODE)) {
            prefs(context).edit().putString(KEY_MODE, defaultMode(context).name).apply()
        }
        val dark = isDark(context)
        GlassUi.applyPalette(dark)
        (context as? Activity)?.window?.let { window ->
            window.setBackgroundDrawable(ColorDrawable(GlassUi.BG))
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    /** Label Indonesia untuk pemilih tema. */
    fun label(mode: ThemeMode): String = when (mode) {
        ThemeMode.TERANG -> "Terang"
        ThemeMode.GELAP -> "Gelap"
        ThemeMode.SISTEM -> "Sistem"
    }

    /** Label mode yang sedang aktif, mis. untuk teks baris pengaturan. */
    fun label(context: Context): String = label(mode(context))

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun defaultMode(context: Context): ThemeMode {
        val hasLegacyData = context
            .getSharedPreferences("cloneku_data", Context.MODE_PRIVATE)
            .all.isNotEmpty()
        return if (hasLegacyData) ThemeMode.TERANG else ThemeMode.SISTEM
    }
}
