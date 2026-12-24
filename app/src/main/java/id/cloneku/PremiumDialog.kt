package id.cloneku

import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat

/**
 * Sistem dialog premium CloneKu: satu permukaan untuk semua dialog aplikasi
 * (konfirmasi, destruktif, input, pilihan, konten kustom, lembar bawah),
 * menggantikan pola AlertDialog bawaan + penintingan manual.
 *
 * Prinsip visual (evolusi Modern Minimal Soft, bukan Liquid Glass):
 * permukaan kartu radius 28, padding lega 24dp, satu aksi utama terisi
 * (indigo, atau merah untuk destruktif), aksi sekunder outline, target
 * sentuh >= 48dp (tombol 52dp, baris menu/pilihan >= 56dp), tile ikon
 * bernada konteks, animasi masuk scale+fade ~200ms ease-out.
 *
 * Warna dibaca dari token runtime [GlassUi] saat dialog dibangun, jadi tema
 * Terang/Gelap/Sistem otomatis ikut. Warna nada semantik (sukses/peringatan/
 * bahaya) dipilih per kecerahan kartu dan semuanya >= 4.5:1 untuk teks/ikon
 * di atas tile maupun kartu, di kedua tema.
 *
 * Ikon nada digambar vektor (centang, seru, info) karena subset font Font
 * Awesome yang dibundel hanya berisi 19 glif lama — tidak ada glif
 * check/peringatan/info/trash di dalamnya. Pemanggil tetap bisa memberi
 * [glyph] Font Awesome yang ada untuk menggantikan ikon nada.
 *
 * Semua fungsi mengembalikan [Dialog] yang sudah tampil; pemanggil boleh
 * menyimpannya dan memanggil `dismiss()` (mis. panel pengaturan).
 * Ketuk di luar / tombol back = batal seperti sebelumnya.
 */
object PremiumDialog {

    /** Konteks dialog: menentukan warna tile ikon + simbol bawaannya. */
    enum class Tone { INFO, SUKSES, PERINGATAN, BAHAYA, NETRAL }

    /**
     * Satu kolom pada dialog input.
     *
     * @param label label selalu terlihat di atas kolom.
     * @param hint contoh isian (placeholder).
     * @param initial nilai awal.
     * @param inputType tipe Android (mis. TYPE_CLASS_TEXT or
     *   TYPE_TEXT_VARIATION_URI, TYPE_CLASS_NUMBER). Untuk password cukup
     *   set [password] = true, tipe variasinya ditambahkan otomatis.
     * @param password tampil tersamar + tombol Lihat/Sembunyi bawaan
     *   (kecuali [showPasswordToggle] dimatikan). Nilai password tidak
     *   pernah di-trim.
     * @param helperText keterangan kecil di bawah kolom.
     * @param multiline kolom banyak baris (Enter = baris baru, bukan kirim).
     * @param selectAllOnFocus pilih seluruh teks saat kolom pertama difokus
     *   (cocok ganti nama); default kursor di akhir teks.
     * @param trim buang spasi tepi pada nilai yang diserahkan ke callback.
     * @param autofillHints petunjuk autofill Android (API 26+, diabaikan
     *   di bawahnya).
     */
    data class Field(
        val label: String,
        val hint: String = "",
        val initial: String = "",
        val inputType: Int = InputType.TYPE_CLASS_TEXT,
        val password: Boolean = false,
        val showPasswordToggle: Boolean = true,
        val helperText: String? = null,
        val multiline: Boolean = false,
        val selectAllOnFocus: Boolean = false,
        val trim: Boolean = true,
        val autofillHints: Array<String>? = null
    ) {
        // Array di data class: equals/hashCode manual agar perbandingan benar.
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Field) return false
            return label == other.label && hint == other.hint &&
                initial == other.initial && inputType == other.inputType &&
                password == other.password &&
                showPasswordToggle == other.showPasswordToggle &&
                helperText == other.helperText && multiline == other.multiline &&
                selectAllOnFocus == other.selectAllOnFocus && trim == other.trim &&
                autofillHints.contentEquals(other.autofillHints)
        }

        override fun hashCode(): Int {
            var result = label.hashCode()
            result = 31 * result + hint.hashCode()
            result = 31 * result + initial.hashCode()
            result = 31 * result + inputType
            result = 31 * result + password.hashCode()
            result = 31 * result + showPasswordToggle.hashCode()
            result = 31 * result + (helperText?.hashCode() ?: 0)
            result = 31 * result + multiline.hashCode()
            result = 31 * result + selectAllOnFocus.hashCode()
            result = 31 * result + trim.hashCode()
            result = 31 * result + (autofillHints?.contentHashCode() ?: 0)
            return result
        }
    }

    /** Satu opsi pada dialog pilihan radio/check. */
    data class Option<T>(
        val value: T,
        val label: String,
        val description: String? = null,
        val glyph: String? = null,
        val brandsFont: Boolean = false,
        val enabled: Boolean = true,
        val destructive: Boolean = false
    )

    /**
     * Satu baris aksi pada lembar bawah.
     *
     * @param glyph glif Font Awesome yang ada di subset font, atau
     * @param iconView pabrik view ikon kustom (mis. ikon stroke milik
     *   pemanggil) — salah satu saja; [iconView] menang bila keduanya diisi.
     *   View yang dikembalikan akan diberi warna? Tidak: pemanggil yang
     *   menentukan warnanya, idealnya [GlassUi.TILE_INK] atau merah bahaya
     *   bila [destructive].
     * @param dividerBefore garis pemisah di atas baris (mis. sebelum aksi
     *   menutup/menghapus).
     */
    data class SheetAction(
        val label: String,
        val description: String? = null,
        val glyph: String? = null,
        val brandsFont: Boolean = false,
        val iconView: ((Context) -> View)? = null,
        val destructive: Boolean = false,
        val enabled: Boolean = true,
        val dividerBefore: Boolean = false,
        val onClick: () -> Unit
    )

    // =====================================================================
    // Konfirmasi & pesan
    // =====================================================================

    /**
     * Dialog konfirmasi: judul, pesan, tombol utama terisi + sekunder
     * outline. [destructive] = tombol utama merah terisi dan tile bahaya
     * (kecuali [tone] diisi selain NETRAL). [neutralLabel] tampil sebagai
     * tombol ghost selebar dialog di bawah baris utama/sekunder.
     *
     * Batal (tombol sekunder tanpa [onSecondary], ketuk luar, back)
     * memanggil [onCancel] bila diisi.
     */
    fun confirm(
        context: Context,
        title: String,
        message: String? = null,
        tone: Tone = Tone.NETRAL,
        glyph: String? = null,
        showIcon: Boolean = true,
        primaryLabel: String,
        onPrimary: () -> Unit,
        secondaryLabel: String? = "Batal",
        onSecondary: (() -> Unit)? = null,
        neutralLabel: String? = null,
        onNeutral: (() -> Unit)? = null,
        destructive: Boolean = false,
        cancelable: Boolean = true,
        onCancel: (() -> Unit)? = null
    ): Dialog {
        val effectiveTone = if (destructive && tone == Tone.NETRAL) Tone.BAHAYA else tone
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (!message.isNullOrBlank()) body.addView(bodyText(context, message))
        return showCentered(
            context = context,
            title = title,
            description = null,
            tone = effectiveTone,
            glyph = glyph,
            showIcon = showIcon,
            body = body,
            buttons = Buttons(
                primaryLabel = primaryLabel,
                onPrimary = { onPrimary(); true },
                primaryDestructive = destructive,
                secondaryLabel = secondaryLabel,
                onSecondary = onSecondary,
                neutralLabel = neutralLabel,
                onNeutral = onNeutral
            ),
            cancelable = cancelable,
            onCancel = onCancel
        )
    }

    /** Jalan pintas konfirmasi destruktif (hapus akun/layanan, dsb). */
    fun danger(
        context: Context,
        title: String,
        message: String? = null,
        primaryLabel: String = "Hapus",
        onPrimary: () -> Unit,
        secondaryLabel: String? = "Batal",
        onCancel: (() -> Unit)? = null
    ): Dialog = confirm(
        context = context,
        title = title,
        message = message,
        tone = Tone.BAHAYA,
        primaryLabel = primaryLabel,
        onPrimary = onPrimary,
        secondaryLabel = secondaryLabel,
        destructive = true,
        onCancel = onCancel
    )

    /**
     * Dialog pesan satu arah (info/sukses/error/tentang singkat):
     * tombol utama saja, atau tambah [secondaryLabel] untuk pilihan
     * kedua (mis. error: utama "Coba lagi", sekunder "Tutup" — dalam
     * hal itu jadikan "Coba lagi" sebagai [primaryLabel]).
     */
    fun info(
        context: Context,
        title: String,
        message: String? = null,
        tone: Tone = Tone.INFO,
        glyph: String? = null,
        showIcon: Boolean = true,
        primaryLabel: String = "Tutup",
        onPrimary: (() -> Unit)? = null,
        secondaryLabel: String? = null,
        onSecondary: (() -> Unit)? = null,
        cancelable: Boolean = true,
        onCancel: (() -> Unit)? = null
    ): Dialog {
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        if (!message.isNullOrBlank()) body.addView(bodyText(context, message))
        return showCentered(
            context = context,
            title = title,
            description = null,
            tone = tone,
            glyph = glyph,
            showIcon = showIcon,
            body = body,
            buttons = Buttons(
                primaryLabel = primaryLabel,
                onPrimary = { onPrimary?.invoke(); true },
                secondaryLabel = secondaryLabel,
                onSecondary = onSecondary
            ),
            cancelable = cancelable,
            onCancel = onCancel
        )
    }

    // =====================================================================
    // Input
    // =====================================================================

    /**
     * Dialog input 1..n kolom berlabel dengan error inline per kolom.
     *
     * Alur kirim: tombol utama / Enter di kolom terakhir ->
     * [validate] (bila diisi) menerima nilai saat ini dan mengembalikan
     * peta indeks kolom -> pesan error; peta tidak kosong = dialog tetap
     * terbuka, error tampil di bawah kolomnya, fokus pindah ke kolom
     * error pertama. Lolos validasi -> [onSubmit]; kembalikan false dari
     * [onSubmit] untuk menahan dialog tetap terbuka (mis. penyimpanan
     * gagal), true untuk menutup.
     *
     * Nilai diserahkan sesuai urutan [fields], sudah di-trim kecuali
     * password / [Field.trim] = false. [onValuesChanged] dipanggil tiap
     * ketikan (mis. untuk peringatan dinamis di [extraContent]).
     * [extraContent] adalah view bebas di bawah kolom terakhir.
     *
     * Keyboard tidak menutupi tombol: window adjustResize, isi kolom
     * bisa di-scroll, tombol aksi selalu terlihat di bawah.
     */
    fun input(
        context: Context,
        title: String,
        description: String? = null,
        tone: Tone = Tone.NETRAL,
        glyph: String? = null,
        showIcon: Boolean = true,
        fields: List<Field>,
        extraContent: View? = null,
        primaryLabel: String = "Simpan",
        secondaryLabel: String? = "Batal",
        onSecondary: (() -> Unit)? = null,
        neutralLabel: String? = null,
        onNeutral: (() -> Unit)? = null,
        destructive: Boolean = false,
        focusIndex: Int? = null,
        validate: ((List<String>) -> Map<Int, String>)? = null,
        onValuesChanged: ((List<String>) -> Unit)? = null,
        onSubmit: (List<String>) -> Boolean,
        cancelable: Boolean = true,
        onCancel: (() -> Unit)? = null
    ): Dialog {
        require(fields.isNotEmpty()) { "Dialog input butuh minimal satu kolom" }
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val editors = ArrayList<FieldEditor>(fields.size)

        fun currentValues(): List<String> = editors.map { it.value() }

        lateinit var submit: () -> Boolean
        var localDialog: Dialog? = null
        fields.forEachIndexed { index, field ->
            val editor = FieldEditor(context, field) {
                onValuesChanged?.invoke(currentValues())
            }
            editors += editor
            if (index > 0) body.addView(spacer(context, PremiumUi.Space.LG))
            body.addView(editor.view)
        }
        if (extraContent != null) {
            body.addView(spacer(context, PremiumUi.Space.MD))
            body.addView(extraContent)
        }

        submit = {
            val values = currentValues()
            val errors = validate?.invoke(values).orEmpty()
                .filterValues { it.isNotBlank() }
            if (errors.isEmpty()) {
                editors.forEach { it.setError(null) }
                onSubmit(values)
            } else {
                editors.forEachIndexed { i, editor -> editor.setError(errors[i]) }
                val first = errors.keys.minOrNull() ?: 0
                editors.getOrNull(first)?.let { editor ->
                    editor.requestFocusAndSelect()
                    editor.announceError(errors[first])
                }
                false
            }
        }

        // Enter: kolom bukan terakhir pindah fokus, terakhir mengirim.
        editors.forEachIndexed { index, editor ->
            val isLast = index == editors.lastIndex
            editor.setImeAction(
                when {
                    fields[index].multiline -> EditorInfo.IME_ACTION_NONE
                    isLast -> EditorInfo.IME_ACTION_DONE
                    else -> EditorInfo.IME_ACTION_NEXT
                }
            ) {
                if (isLast) {
                    if (submit()) localDialog?.dismiss()
                } else {
                    editors[index + 1].requestFocusAndSelect()
                }
            }
            if (index < editors.lastIndex) {
                editor.editText.nextFocusDownId = editors[index + 1].editText.id
            }
        }

        val dialog = showCentered(
            context = context,
            title = title,
            description = description,
            tone = tone,
            glyph = glyph,
            showIcon = showIcon,
            body = body,
            buttons = Buttons(
                primaryLabel = primaryLabel,
                onPrimary = { submit() },
                primaryDestructive = destructive,
                secondaryLabel = secondaryLabel,
                onSecondary = onSecondary,
                neutralLabel = neutralLabel,
                onNeutral = onNeutral
            ),
            cancelable = cancelable,
            onCancel = onCancel,
            softInput = true
        )
        localDialog = dialog

        val target = (focusIndex ?: fields.indexOfFirst { it.initial.isBlank() }
            .takeIf { it >= 0 } ?: 0).coerceIn(0, editors.lastIndex)
        editors[target].view.post {
            editors[target].requestFocusAndSelect()
            showKeyboard(context, editors[target].editText)
        }
        return dialog
    }

    /**
     * Jalan pintas input satu kolom (ganti nama akun, dsb).
     * [validate] mengembalikan pesan error atau null bila valid;
     * [onSubmit] kembalikan false untuk menahan dialog tetap terbuka.
     */
    fun inputText(
        context: Context,
        title: String,
        description: String? = null,
        tone: Tone = Tone.NETRAL,
        glyph: String? = null,
        label: String,
        hint: String = "",
        initial: String = "",
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        helperText: String? = null,
        selectAllOnFocus: Boolean = false,
        primaryLabel: String = "Simpan",
        secondaryLabel: String? = "Batal",
        validate: ((String) -> String?)? = null,
        onSubmit: (String) -> Boolean,
        onCancel: (() -> Unit)? = null
    ): Dialog = input(
        context = context,
        title = title,
        description = description,
        tone = tone,
        glyph = glyph,
        fields = listOf(
            Field(
                label = label,
                hint = hint,
                initial = initial,
                inputType = inputType,
                helperText = helperText,
                selectAllOnFocus = selectAllOnFocus
            )
        ),
        primaryLabel = primaryLabel,
        secondaryLabel = secondaryLabel,
        validate = validate?.let { v ->
            { values: List<String> ->
                v(values.firstOrNull().orEmpty())?.let { mapOf(0 to it) } ?: emptyMap()
            }
        },
        onSubmit = { values -> onSubmit(values.firstOrNull().orEmpty()) },
        onCancel = onCancel
    )

    // =====================================================================
    // Pilihan
    // =====================================================================

    /**
     * Dialog pilihan tunggal (radio): ketuk opsi = pilih, dialog tutup,
     * lalu [onPick]. Opsi aktif berlatar tile + radio terisi + label
     * tebal. [notifyOnlyWhenChanged] = true meniru pola sortir/filter
     * lama: memilih opsi yang sudah aktif tidak memanggil [onPick].
     * [cancelLabel] null = tanpa tombol batal (ketuk luar/back tetap bisa).
     */
    fun <T> choice(
        context: Context,
        title: String,
        description: String? = null,
        tone: Tone = Tone.NETRAL,
        glyph: String? = null,
        showIcon: Boolean = true,
        options: List<Option<T>>,
        selected: T? = null,
        notifyOnlyWhenChanged: Boolean = false,
        cancelLabel: String? = "Batal",
        onCancel: (() -> Unit)? = null,
        onPick: (T) -> Unit
    ): Dialog {
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        var dialog: Dialog? = null
        options.forEachIndexed { index, option ->
            if (index > 0) body.addView(spacer(context, PremiumUi.Space.XS))
            val isSelected = selected != null && option.value == selected
            body.addView(
                optionRow(context, option, isSelected, checkStyle = false) {
                    dialog?.dismiss()
                    if (!notifyOnlyWhenChanged || !isSelected) onPick(option.value)
                }
            )
        }
        dialog = showCentered(
            context = context,
            title = title,
            description = description,
            tone = tone,
            glyph = glyph,
            showIcon = showIcon,
            body = body,
            buttons = if (cancelLabel != null) {
                Buttons(primaryLabel = null, secondaryLabel = cancelLabel)
            } else {
                null
            },
            cancelable = true,
            onCancel = onCancel
        )
        return dialog
    }

    /**
     * Dialog pilihan banyak (check): ketuk baris = centang/lepas,
     * tombol utama menyerahkan himpunan terpilih ke [onConfirm].
     */
    fun <T> multiChoice(
        context: Context,
        title: String,
        description: String? = null,
        tone: Tone = Tone.NETRAL,
        glyph: String? = null,
        showIcon: Boolean = true,
        options: List<Option<T>>,
        checked: Set<T> = emptySet(),
        primaryLabel: String = "Simpan",
        secondaryLabel: String? = "Batal",
        onCancel: (() -> Unit)? = null,
        onConfirm: (Set<T>) -> Unit
    ): Dialog {
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val state = LinkedHashSet(checked)
        options.forEachIndexed { index, option ->
            if (index > 0) body.addView(spacer(context, PremiumUi.Space.XS))
            lateinit var row: LinearLayout
            row = optionRow(context, option, option.value in state, checkStyle = true) {
                if (option.value in state) state.remove(option.value)
                else state.add(option.value)
                restyleOptionRow(row, option.value in state)
            }
            body.addView(row)
        }
        return showCentered(
            context = context,
            title = title,
            description = description,
            tone = tone,
            glyph = glyph,
            showIcon = showIcon,
            body = body,
            buttons = Buttons(
                primaryLabel = primaryLabel,
                onPrimary = { onConfirm(LinkedHashSet(state)); true },
                secondaryLabel = secondaryLabel
            ),
            cancelable = true,
            onCancel = onCancel
        )
    }

    // =====================================================================
    // Konten kustom
    // =====================================================================

    /**
     * Dialog berisi [content] bebas (panel pengaturan, tentang, dsb).
     *
     * [scrollable] = true membungkus konten dengan scroll berbatas tinggi
     * (aman layar pendek); matikan bila konten sudah scroll sendiri
     * (mis. panel pengaturan). [contentPaddingDp] 0 untuk konten yang
     * sudah berpadding sendiri. [surfaceColor] mengganti warna permukaan
     * (panel pengaturan memakai [GlassUi.BG]). [wide] + [heightFraction]
     * untuk permukaan besar seperti pengaturan.
     *
     * [onPrimary] kembalikan false untuk menahan dialog tetap terbuka.
     * Tanpa label tombol apa pun = tanpa baris tombol.
     */
    fun content(
        context: Context,
        title: String? = null,
        description: String? = null,
        tone: Tone = Tone.NETRAL,
        glyph: String? = null,
        showIcon: Boolean = true,
        content: View,
        scrollable: Boolean = true,
        contentPaddingDp: Int = PremiumUi.Space.XL,
        surfaceColor: Int? = null,
        wide: Boolean = false,
        heightFraction: Float? = null,
        primaryLabel: String? = null,
        onPrimary: (() -> Boolean)? = null,
        primaryDestructive: Boolean = false,
        secondaryLabel: String? = null,
        onSecondary: (() -> Unit)? = null,
        neutralLabel: String? = null,
        onNeutral: (() -> Unit)? = null,
        cancelable: Boolean = true,
        onCancel: (() -> Unit)? = null
    ): Dialog {
        val hasButtons = primaryLabel != null || secondaryLabel != null || neutralLabel != null
        return showCentered(
            context = context,
            title = title,
            description = description,
            tone = tone,
            glyph = glyph,
            showIcon = showIcon && title != null,
            body = content,
            bodyScrollable = scrollable,
            bodyPaddingDp = contentPaddingDp,
            surfaceColor = surfaceColor,
            wide = wide,
            heightFraction = heightFraction,
            buttons = if (hasButtons) {
                Buttons(
                    primaryLabel = primaryLabel,
                    onPrimary = onPrimary,
                    primaryDestructive = primaryDestructive,
                    secondaryLabel = secondaryLabel,
                    onSecondary = onSecondary,
                    neutralLabel = neutralLabel,
                    onNeutral = onNeutral
                )
            } else {
                null
            },
            cancelable = cancelable,
            onCancel = onCancel
        )
    }

    // =====================================================================
    // Lembar bawah
    // =====================================================================

    /**
     * Menu lembar bawah premium (menu WebView/akun): kartu melayang
     * radius 28 dengan pegangan, kepala judul/subjudul atau [headerView]
     * bebas, baris ikon+label >= 56dp, baris destruktif merah, aman
     * inset bawah (listener insets + [bottomInsetPx] dari pemanggil
     * sebagai cadangan, mis. inset root Activity).
     *
     * Ketuk baris = dialog tutup lalu [SheetAction.onClick] jalan
     * (pola menu WebView lama). [cancelLabel] menambah baris batal
     * terpisah di bawah daftar.
     */
    fun bottomSheet(
        context: Context,
        title: String? = null,
        subtitle: String? = null,
        headerView: View? = null,
        actions: List<SheetAction>,
        cancelLabel: String? = null,
        bottomInsetPx: Int = 0,
        cancelable: Boolean = true,
        onCancel: (() -> Unit)? = null
    ): Dialog {
        val dialog = Dialog(context)
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(context, radiusDp = 28)
            elevation = PremiumUi.dp(context, PremiumUi.Elevation.DIALOG).toFloat()
            setPadding(0, PremiumUi.dp(context, 10), 0, PremiumUi.dp(context, PremiumUi.Space.SM))
        }
        // Pegangan lembar.
        sheet.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                PremiumUi.dp(context, 40), PremiumUi.dp(context, 4)
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 0, 0, PremiumUi.dp(context, PremiumUi.Space.SM))
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = PremiumUi.dp(context, 2).toFloat()
                setColor(PremiumUi.withAlpha(GlassUi.SUB, 110))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                PremiumUi.dp(context, PremiumUi.Space.SM), 0,
                PremiumUi.dp(context, PremiumUi.Space.SM), 0
            )
        }
        when {
            headerView != null -> body.addView(headerView)
            title != null -> {
                val header = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        PremiumUi.dp(context, PremiumUi.Space.MD),
                        PremiumUi.dp(context, 2),
                        PremiumUi.dp(context, PremiumUi.Space.MD),
                        PremiumUi.dp(context, PremiumUi.Space.SM)
                    )
                }
                header.addView(PremiumUi.text(context, title, PremiumUi.Type.HEADLINE, bold = true).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    ViewCompat.setAccessibilityHeading(this, true)
                })
                if (!subtitle.isNullOrBlank()) {
                    header.addView(
                        PremiumUi.text(context, subtitle, PremiumUi.Type.CAPTION, color = GlassUi.SUB)
                            .apply {
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                            }
                    )
                }
                body.addView(header)
            }
        }
        actions.forEach { action ->
            if (action.dividerBefore) body.addView(sheetDivider(context))
            body.addView(sheetRow(context, action) {
                dialog.dismiss()
                action.onClick()
            })
        }
        if (cancelLabel != null) {
            body.addView(sheetDivider(context))
            body.addView(
                sheetRow(
                    context,
                    SheetAction(label = cancelLabel, glyph = Fa.XMARK) {}
                ) {
                    dialog.cancel()
                }
            )
        }

        val scroll = MaxHeightScrollView(context).apply {
            maxHeightPx = (context.resources.displayMetrics.heightPixels * 0.72f).toInt()
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(body)
        }
        sheet.addView(scroll)

        val wrap = FrameLayout(context).apply {
            val side = PremiumUi.dp(context, PremiumUi.Space.MD)
            setPadding(side, 0, side, side + bottomInsetPx)
            addView(sheet)
        }
        // Inset bawah sungguhan bila window dialog menyampaikannya;
        // bottomInsetPx pemanggil tetap jadi lantai minimum.
        ViewCompat.setOnApplyWindowInsetsListener(wrap) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val side = PremiumUi.dp(context, PremiumUi.Space.MD)
            view.setPadding(side, 0, side, side + maxOf(bottomInsetPx, bars.bottom))
            insets
        }

        dialog.setContentView(wrap)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(cancelable)
        if (onCancel != null) dialog.setOnCancelListener { onCancel() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            attributes = attributes.apply {
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                dimAmount = DIM_AMOUNT
            }
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
        animateSheetIn(context, sheet)
        return dialog
    }

    // =====================================================================
    // Mesin dialog tengah
    // =====================================================================

    private const val DIM_AMOUNT = 0.45f
    private const val DIALOG_RADIUS_DP = 28

    private class Buttons(
        val primaryLabel: String?,
        val onPrimary: (() -> Boolean)? = null,
        val primaryDestructive: Boolean = false,
        val secondaryLabel: String? = null,
        val onSecondary: (() -> Unit)? = null,
        val neutralLabel: String? = null,
        val onNeutral: (() -> Unit)? = null
    )

    private fun showCentered(
        context: Context,
        title: String?,
        description: String?,
        tone: Tone,
        glyph: String?,
        showIcon: Boolean,
        body: View,
        bodyScrollable: Boolean = true,
        bodyPaddingDp: Int = PremiumUi.Space.XL,
        surfaceColor: Int? = null,
        wide: Boolean = false,
        heightFraction: Float? = null,
        buttons: Buttons?,
        cancelable: Boolean,
        onCancel: (() -> Unit)?,
        softInput: Boolean = false
    ): Dialog {
        val dialog = Dialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(context, DIALOG_RADIUS_DP, surfaceColor)
            elevation = PremiumUi.dp(context, PremiumUi.Elevation.DIALOG).toFloat()
            // Potong isi (mis. panel ber-ScrollView) mengikuti sudut kartu.
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(
                        0, 0, view.width, view.height,
                        PremiumUi.dp(context, DIALOG_RADIUS_DP).toFloat()
                    )
                }
            }
        }

        if (title != null) {
            root.addView(header(context, title, description, tone, glyph, showIcon))
        }

        val screenHeight = context.resources.displayMetrics.heightPixels
        val bodyHost: View = if (bodyScrollable) {
            MaxHeightScrollView(context).apply {
                maxHeightPx = (screenHeight * 0.66f).toInt()
                isVerticalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                // Konten pendek tidak perlu meregang; konten panjang scroll.
                isFillViewport = false
                if (bodyPaddingDp > 0) {
                    val pad = PremiumUi.dp(context, bodyPaddingDp)
                    val topPad = if (title != null) {
                        PremiumUi.dp(context, PremiumUi.Space.MD)
                    } else {
                        PremiumUi.dp(context, PremiumUi.Space.XL)
                    }
                    val bottomPad = if (buttons != null) {
                        PremiumUi.dp(context, PremiumUi.Space.LG)
                    } else {
                        PremiumUi.dp(context, PremiumUi.Space.XL)
                    }
                    setPadding(pad, topPad, pad, bottomPad)
                    clipToPadding = false
                }
                addView(body)
                if (softInput) {
                    // Keyboard naik -> batas scroll menyusut agar tombol
                    // aksi tetap terlihat di atas keyboard.
                    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
                        val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
                        val reserved = PremiumUi.dp(context, 248) + maxOf(ime, bars)
                        (view as MaxHeightScrollView).maxHeightPx =
                            (screenHeight - reserved)
                                .coerceIn(
                                    PremiumUi.dp(context, 140),
                                    (screenHeight * 0.66f).toInt()
                                )
                        view.requestLayout()
                        insets
                    }
                }
            }
        } else {
            if (heightFraction != null) {
                body.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            body
        }
        root.addView(bodyHost)

        if (buttons != null) {
            root.addView(buttonBar(context, dialog, buttons, onCancel))
        }

        dialog.setContentView(root)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(cancelable)
        if (onCancel != null) dialog.setOnCancelListener { onCancel() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            val metrics = context.resources.displayMetrics
            val widthFraction = if (wide) 0.96f else 0.92f
            val maxWidthDp = if (wide) 720 else 560
            attributes = attributes.apply {
                width = minOf(
                    (metrics.widthPixels * widthFraction).toInt(),
                    PremiumUi.dp(context, maxWidthDp)
                )
                height = if (heightFraction != null) {
                    (metrics.heightPixels * heightFraction.coerceIn(0.3f, 0.96f)).toInt()
                } else {
                    WindowManager.LayoutParams.WRAP_CONTENT
                }
                dimAmount = DIM_AMOUNT
                if (softInput) {
                    softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                }
            }
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
        animateDialogIn(root)
        return dialog
    }

    private fun header(
        context: Context,
        title: String,
        description: String?,
        tone: Tone,
        glyph: String?,
        showIcon: Boolean
    ): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                PremiumUi.dp(context, PremiumUi.Space.XL),
                PremiumUi.dp(context, PremiumUi.Space.XL),
                PremiumUi.dp(context, PremiumUi.Space.XL),
                0
            )
        }
        if (showIcon) {
            row.addView(toneTile(context, tone, glyph))
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (showIcon) setPadding(PremiumUi.dp(context, PremiumUi.Space.LG), 0, 0, 0)
        }
        texts.addView(PremiumUi.text(context, title, PremiumUi.Type.TITLE, bold = true).apply {
            ViewCompat.setAccessibilityHeading(this, true)
        })
        if (!description.isNullOrBlank()) {
            texts.addView(
                PremiumUi.text(context, description, PremiumUi.Type.BODY_SMALL, color = GlassUi.SUB)
                    .apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { setMargins(0, PremiumUi.dp(context, 2), 0, 0) }
                    }
            )
        }
        row.addView(texts)
        return row
    }

    private fun bodyText(context: Context, message: String): TextView =
        PremiumUi.text(context, message, PremiumUi.Type.BODY, color = GlassUi.SUB)

    private fun spacer(context: Context, heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, PremiumUi.dp(context, heightDp)
        )
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    // ---------- Tombol ----------

    private fun buttonBar(
        context: Context,
        dialog: Dialog,
        buttons: Buttons,
        onCancel: (() -> Unit)?
    ): View {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                PremiumUi.dp(context, PremiumUi.Space.XL), 0,
                PremiumUi.dp(context, PremiumUi.Space.XL),
                PremiumUi.dp(context, PremiumUi.Space.XL)
            )
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        fun weighted(view: View, first: Boolean): View = view.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { if (!first) setMargins(PremiumUi.dp(context, PremiumUi.Space.MD), 0, 0, 0) }
        }

        var firstInRow = true
        if (buttons.secondaryLabel != null) {
            row.addView(weighted(dialogButton(context, buttons.secondaryLabel, Style.SECONDARY) {
                dialog.dismiss()
                // Tanpa aksi sekunder khusus, tombol batal = pembatalan.
                if (buttons.onSecondary != null) buttons.onSecondary.invoke()
                else onCancel?.invoke()
            }, firstInRow))
            firstInRow = false
        }
        if (buttons.primaryLabel != null) {
            val style = if (buttons.primaryDestructive) Style.DESTRUCTIVE else Style.PRIMARY
            row.addView(weighted(dialogButton(context, buttons.primaryLabel, style) {
                val close = buttons.onPrimary?.invoke() ?: true
                if (close) dialog.dismiss()
            }, firstInRow))
            firstInRow = false
        }
        if (row.childCount > 0) column.addView(row)

        if (buttons.neutralLabel != null) {
            column.addView(
                dialogButton(context, buttons.neutralLabel, Style.GHOST) {
                    dialog.dismiss()
                    buttons.onNeutral?.invoke()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(0, PremiumUi.dp(context, PremiumUi.Space.SM), 0, 0)
                    }
                }
            )
        }
        return column
    }

    private enum class Style { PRIMARY, DESTRUCTIVE, SECONDARY, GHOST }

    private fun dialogButton(
        context: Context,
        label: String,
        style: Style,
        onClick: () -> Unit
    ): TextView {
        val (fill, stroke, fg) = when (style) {
            Style.PRIMARY -> Triple(GlassUi.ACCENT, null, GlassUi.ACCENT_INK)
            Style.DESTRUCTIVE -> Triple(dangerFilled(), null, Color.WHITE)
            Style.SECONDARY -> Triple(GlassUi.CARD, GlassUi.BORDER, GlassUi.INK)
            Style.GHOST -> Triple(Color.TRANSPARENT, null, GlassUi.SUB)
        }
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = PremiumUi.dp(context, PremiumUi.Radius.BUTTON).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(PremiumUi.dp(context, 1), stroke)
        }
        return PremiumUi.text(context, label, PremiumUi.Type.BODY, bold = true, color = fg).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            minimumHeight = PremiumUi.dp(
                context,
                if (style == Style.GHOST) PremiumUi.TOUCH_MIN_DP
                else PremiumUi.BUTTON_MIN_HEIGHT_DP
            )
            setPadding(
                PremiumUi.dp(context, PremiumUi.Space.LG), PremiumUi.dp(context, PremiumUi.Space.MD),
                PremiumUi.dp(context, PremiumUi.Space.LG), PremiumUi.dp(context, PremiumUi.Space.MD)
            )
            PremiumUi.makePressable(
                this, base, PremiumUi.Radius.BUTTON,
                rippleColor = when (style) {
                    Style.PRIMARY, Style.DESTRUCTIVE -> PremiumUi.withAlpha(Color.WHITE, 56)
                    Style.SECONDARY, Style.GHOST -> PremiumUi.withAlpha(GlassUi.ACCENT, 36)
                }
            )
            PremiumUi.attachPressScale(this, pressedScale = 0.98f)
            markAsButton(this)
            setOnClickListener { onClick() }
        }
    }

    /** Beri peran tombol ke pembaca layar untuk view klik kustom. */
    private fun markAsButton(view: View) {
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfoCompat
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
            }
        })
    }

    // ---------- Baris pilihan ----------

    private fun <T> optionRow(
        context: Context,
        option: Option<T>,
        selected: Boolean,
        checkStyle: Boolean,
        onTap: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = PremiumUi.dp(context, 56)
            setPadding(
                PremiumUi.dp(context, PremiumUi.Space.LG), PremiumUi.dp(context, PremiumUi.Space.MD),
                PremiumUi.dp(context, PremiumUi.Space.LG), PremiumUi.dp(context, PremiumUi.Space.MD)
            )
            isClickable = option.enabled
            isFocusable = option.enabled
            if (!option.enabled) alpha = 0.45f
            contentDescription = buildString {
                append(option.label)
                if (!option.description.isNullOrBlank()) append(", ").append(option.description)
                if (selected) append(", terpilih")
            }
            tag = option.label
            if (option.enabled) setOnClickListener { onTap() }
        }
        // Penanda radio/check di kiri agar sejajar antarbaris.
        row.addView(marker(context, selected, checkStyle))
        if (option.glyph != null) {
            row.addView(FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    PremiumUi.dp(context, 40), PremiumUi.dp(context, 40)
                ).apply { setMargins(PremiumUi.dp(context, PremiumUi.Space.MD), 0, 0, 0) }
                background = GlassUi.tile(context, 12)
                addView(
                    faIcon(
                        context, option.glyph, 16f,
                        if (option.destructive) dangerText() else GlassUi.TILE_INK,
                        option.brandsFont
                    ).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER
                        )
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                )
            })
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(PremiumUi.dp(context, PremiumUi.Space.MD), 0, 0, 0)
        }
        texts.addView(
            PremiumUi.text(
                context, option.label, PremiumUi.Type.BODY, bold = selected,
                color = if (option.destructive) dangerText() else GlassUi.INK
            )
        )
        if (!option.description.isNullOrBlank()) {
            texts.addView(
                PremiumUi.text(
                    context, option.description, PremiumUi.Type.LABEL, color = GlassUi.SUB
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, PremiumUi.dp(context, 1), 0, 0) }
                }
            )
        }
        row.addView(texts)
        restyleOptionRow(row, selected)
        markAsCheckable(row, selected)
        return row
    }

    /** Latar + ketebalan label baris pilihan mengikuti keadaan terpilih. */
    private fun restyleOptionRow(row: LinearLayout, selected: Boolean) {
        val context = row.context
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = PremiumUi.dp(context, PremiumUi.Radius.INPUT).toFloat()
            if (selected) {
                setColor(GlassUi.TILE_BG)
                setStroke(
                    PremiumUi.dp(context, 1),
                    PremiumUi.withAlpha(GlassUi.ACCENT, 110)
                )
            } else {
                setColor(Color.TRANSPARENT)
            }
        }
        row.background = PremiumUi.pressableBackground(context, base, PremiumUi.Radius.INPUT)
        // Perbarui penanda + label tebal + deskripsi aksesibilitas.
        (row.getChildAt(0) as? FrameLayout)?.let { markerHost ->
            val checkStyle = markerHost.tag == "check"
            row.removeViewAt(0)
            row.addView(marker(context, selected, checkStyle), 0)
        }
        val texts = row.getChildAt(row.childCount - 1) as? LinearLayout
        (texts?.getChildAt(0) as? TextView)?.setTypeface(
            null, if (selected) Typeface.BOLD else Typeface.NORMAL
        )
        val label = row.tag as? String
        if (label != null) {
            val desc = (texts?.getChildAt(1) as? TextView)?.text?.toString()
            row.contentDescription = buildString {
                append(label)
                if (!desc.isNullOrBlank()) append(", ").append(desc)
                if (selected) append(", terpilih")
            }
        }
        markAsCheckable(row, selected)
    }

    private fun markAsCheckable(view: View, checked: Boolean) {
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfoCompat
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Button"
                info.isCheckable = true
                info.isChecked = checked
            }
        })
    }

    /** Cincin radio / kotak check 22dp; terpilih = aksen terisi. */
    private fun marker(context: Context, selected: Boolean, checkStyle: Boolean): FrameLayout =
        FrameLayout(context).apply {
            tag = if (checkStyle) "check" else "radio"
            layoutParams = LinearLayout.LayoutParams(
                PremiumUi.dp(context, 22), PremiumUi.dp(context, 22)
            )
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply {
                shape = if (checkStyle) GradientDrawable.RECTANGLE else GradientDrawable.OVAL
                if (checkStyle) cornerRadius = PremiumUi.dp(context, 6).toFloat()
                if (selected && checkStyle) {
                    setColor(GlassUi.ACCENT)
                } else {
                    setColor(Color.TRANSPARENT)
                    setStroke(
                        PremiumUi.dp(context, 2),
                        if (selected) GlassUi.ACCENT else GlassUi.SUB
                    )
                }
            }
            if (selected) {
                if (checkStyle) {
                    addView(SymbolView(context, Symbol.CHECK, Color.WHITE).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            PremiumUi.dp(context, 14), PremiumUi.dp(context, 14),
                            Gravity.CENTER
                        )
                    })
                } else {
                    addView(View(context).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            PremiumUi.dp(context, 10), PremiumUi.dp(context, 10),
                            Gravity.CENTER
                        )
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(GlassUi.ACCENT)
                        }
                    })
                }
            }
        }

    // ---------- Baris lembar bawah ----------

    private fun sheetRow(
        context: Context,
        action: SheetAction,
        onTap: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = PremiumUi.dp(context, 56)
            setPadding(
                PremiumUi.dp(context, PremiumUi.Space.MD), PremiumUi.dp(context, PremiumUi.Space.SM),
                PremiumUi.dp(context, PremiumUi.Space.MD), PremiumUi.dp(context, PremiumUi.Space.SM)
            )
            isClickable = action.enabled
            isFocusable = action.enabled
            if (!action.enabled) alpha = 0.45f
            contentDescription = buildString {
                append(action.label)
                if (!action.description.isNullOrBlank()) {
                    append(", ").append(action.description)
                }
            }
            background = PremiumUi.pressableBackground(
                context, null, PremiumUi.Radius.INPUT,
                rippleColor = if (action.destructive) {
                    PremiumUi.withAlpha(dangerText(), 36)
                } else {
                    PremiumUi.withAlpha(GlassUi.ACCENT, 36)
                }
            )
            if (action.enabled) setOnClickListener { onTap() }
        }
        val hasIcon = action.iconView != null || action.glyph != null
        if (hasIcon) {
            val tileColors = if (action.destructive) {
                toneColors(Tone.BAHAYA)
            } else {
                GlassUi.TILE_BG to GlassUi.TILE_INK
            }
            row.addView(FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    PremiumUi.dp(context, 40), PremiumUi.dp(context, 40)
                )
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = PremiumUi.dp(context, 12).toFloat()
                    setColor(tileColors.first)
                    setStroke(PremiumUi.dp(context, 1), GlassUi.BORDER)
                }
                val icon: View = action.iconView?.invoke(context)
                    ?: faIcon(context, action.glyph!!, 16f, tileColors.second, action.brandsFont)
                addView(icon.apply {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            })
        }
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (hasIcon) setPadding(PremiumUi.dp(context, PremiumUi.Space.MD), 0, 0, 0)
            else setPadding(PremiumUi.dp(context, PremiumUi.Space.XS), 0, 0, 0)
        }
        texts.addView(
            PremiumUi.text(
                context, action.label, PremiumUi.Type.BODY, bold = true,
                color = if (action.destructive) dangerText() else GlassUi.INK
            ).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        )
        if (!action.description.isNullOrBlank()) {
            texts.addView(
                PremiumUi.text(
                    context, action.description, PremiumUi.Type.CAPTION, color = GlassUi.SUB
                ).apply {
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            )
        }
        row.addView(texts)
        markAsButton(row)
        return row
    }

    private fun sheetDivider(context: Context): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, PremiumUi.dp(context, 1)
        ).apply {
            setMargins(
                PremiumUi.dp(context, PremiumUi.Space.MD),
                PremiumUi.dp(context, PremiumUi.Space.SM),
                PremiumUi.dp(context, PremiumUi.Space.MD),
                PremiumUi.dp(context, PremiumUi.Space.SM)
            )
        }
        setBackgroundColor(GlassUi.BORDER)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    // ---------- Tile nada & warna semantik ----------

    private fun toneTile(context: Context, tone: Tone, glyph: String?): FrameLayout {
        val (bg, fg) = toneColors(tone)
        return FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                PremiumUi.dp(context, PremiumUi.TOUCH_MIN_DP),
                PremiumUi.dp(context, PremiumUi.TOUCH_MIN_DP)
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = PremiumUi.dp(context, PremiumUi.Radius.TILE).toFloat()
                setColor(bg)
                setStroke(PremiumUi.dp(context, 1), GlassUi.BORDER)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            val icon: View = if (glyph != null) {
                faIcon(context, glyph, 20f, fg)
            } else {
                SymbolView(context, symbolFor(tone), fg).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        PremiumUi.dp(context, 24), PremiumUi.dp(context, 24),
                        Gravity.CENTER
                    )
                }
            }
            addView(icon.apply {
                if (layoutParams == null) {
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            })
        }
    }

    private fun symbolFor(tone: Tone): Symbol = when (tone) {
        Tone.INFO -> Symbol.INFO
        Tone.SUKSES -> Symbol.CHECK_CIRCLE
        Tone.PERINGATAN -> Symbol.WARNING
        Tone.BAHAYA -> Symbol.ALERT_CIRCLE
        Tone.NETRAL -> Symbol.CLONE
    }

    /**
     * Pasangan (latar tile, ikon/teks) per nada. Nilai dipilih agar
     * kontras ikon di atas tile dan teks nada di atas kartu >= 4.5:1
     * di tema terang maupun gelap (dihitung dari luminansi relatif).
     */
    private fun toneColors(tone: Tone): Pair<Int, Int> {
        val dark = isDarkSurface()
        return when (tone) {
            Tone.INFO, Tone.NETRAL -> GlassUi.TILE_BG to GlassUi.TILE_INK
            Tone.SUKSES ->
                if (dark) Color.parseColor("#14301F") to Color.parseColor("#86EFAC")
                else Color.parseColor("#DCFCE7") to Color.parseColor("#166534")
            Tone.PERINGATAN ->
                if (dark) Color.parseColor("#3A2A10") to Color.parseColor("#FCD34D")
                else Color.parseColor("#FEF3C7") to Color.parseColor("#92400E")
            Tone.BAHAYA ->
                if (dark) Color.parseColor("#3B1D24") to Color.parseColor("#FCA5A5")
                else Color.parseColor("#FEE2E2") to Color.parseColor("#B91C1C")
        }
    }

    /** Merah teks destruktif/error yang terbaca di kartu kedua tema. */
    private fun dangerText(): Int = toneColors(Tone.BAHAYA).second

    /** Merah terisi tombol destruktif; teks putih >= 4.5:1 di atasnya. */
    private fun dangerFilled(): Int =
        if (isDarkSurface()) Color.parseColor("#DC2626") else Color.parseColor("#B91C1C")

    private fun isDarkSurface(): Boolean {
        val card = GlassUi.CARD
        val luminance = (0.299 * Color.red(card) +
            0.587 * Color.green(card) +
            0.114 * Color.blue(card)) / 255.0
        return luminance < 0.5
    }

    private fun surface(
        context: Context,
        radiusDp: Int,
        color: Int? = null
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = PremiumUi.dp(context, radiusDp).toFloat()
        setColor(color ?: GlassUi.CARD)
        setStroke(PremiumUi.dp(context, 1), GlassUi.BORDER)
    }

    // ---------- Animasi masuk ----------

    /**
     * Animasi dimatikan pengguna (skala durasi animator 0) dihormati:
     * tanpa gerak sama sekali. areAnimatorsEnabled butuh API 26;
     * di bawahnya anggap animasi menyala.
     */
    private fun animatorsEnabled(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            ValueAnimator.areAnimatorsEnabled()

    private fun animateDialogIn(root: View) {
        if (!animatorsEnabled()) return
        root.alpha = 0f
        root.scaleX = 0.96f
        root.scaleY = 0.96f
        root.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200)
            .setInterpolator(PathInterpolator(0.23f, 1f, 0.32f, 1f))
            .start()
    }

    private fun animateSheetIn(context: Context, sheet: View) {
        if (!animatorsEnabled()) return
        sheet.alpha = 0f
        sheet.translationY = PremiumUi.dp(context, PremiumUi.Space.XXL).toFloat()
        sheet.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun showKeyboard(context: Context, target: View) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE)
            as? InputMethodManager ?: return
        imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT)
    }

    // =====================================================================
    // Kolom input
    // =====================================================================

    private class FieldEditor(
        private val context: Context,
        private val field: Field,
        private val onChanged: () -> Unit
    ) {
        val view: LinearLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val editText: EditText = EditText(context).apply { id = View.generateViewId() }
        private val errorView: TextView
        private var hasError = false
        private var passwordVisible = false

        init {
            view.addView(
                PremiumUi.text(context, field.label, PremiumUi.Type.LABEL, bold = true).apply {
                    labelFor = editText.id
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        setMargins(
                            PremiumUi.dp(context, 2), 0, 0,
                            PremiumUi.dp(context, 6)
                        )
                    }
                }
            )

            editText.apply {
                hint = field.hint
                setText(field.initial)
                textSize = PremiumUi.Type.BODY
                setTextColor(GlassUi.INK)
                setHintTextColor(GlassUi.SUB)
                minimumHeight = PremiumUi.dp(context, PremiumUi.BUTTON_MIN_HEIGHT_DP)
                isSingleLine = !field.multiline
                if (field.multiline) {
                    minLines = 3
                    gravity = Gravity.TOP or Gravity.START
                }
                inputType = effectiveInputType()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    field.autofillHints != null
                ) {
                    setAutofillHints(*field.autofillHints)
                }
                setPadding(
                    PremiumUi.dp(context, PremiumUi.Space.LG),
                    PremiumUi.dp(context, PremiumUi.Space.MD),
                    PremiumUi.dp(
                        context,
                        if (field.password && field.showPasswordToggle) 84
                        else PremiumUi.Space.LG
                    ),
                    PremiumUi.dp(context, PremiumUi.Space.MD)
                )
                background = inputSurface(isFocused)
                setOnFocusChangeListener { _, hasFocus ->
                    background = inputSurface(hasFocus)
                }
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) {
                        if (hasError) setError(null)
                        onChanged()
                    }

                    override fun beforeTextChanged(
                        s: CharSequence?, start: Int, count: Int, after: Int
                    ) = Unit

                    override fun onTextChanged(
                        s: CharSequence?, start: Int, before: Int, count: Int
                    ) = Unit
                })
            }

            if (field.password && field.showPasswordToggle) {
                val host = FrameLayout(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                editText.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                host.addView(editText)
                host.addView(passwordToggle())
                view.addView(host)
            } else {
                editText.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                view.addView(editText)
            }

            errorView = PremiumUi.text(
                context, "", PremiumUi.Type.LABEL, bold = true, color = dangerText()
            ).apply {
                visibility = View.GONE
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(
                        PremiumUi.dp(context, 2), PremiumUi.dp(context, 6),
                        PremiumUi.dp(context, 2), 0
                    )
                }
            }
            view.addView(errorView)

            if (!field.helperText.isNullOrBlank()) {
                view.addView(
                    PremiumUi.text(
                        context, field.helperText, PremiumUi.Type.CAPTION, color = GlassUi.SUB
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            setMargins(
                                PremiumUi.dp(context, 2), PremiumUi.dp(context, 6),
                                PremiumUi.dp(context, 2), 0
                            )
                        }
                    }
                )
            }
        }

        private fun effectiveInputType(): Int {
            var type = field.inputType
            if (field.multiline) {
                type = type or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            }
            if (field.password) {
                // Pastikan kelas teks agar variasi password berlaku.
                if (type and InputType.TYPE_MASK_CLASS == 0) {
                    type = type or InputType.TYPE_CLASS_TEXT
                }
                type = (type and InputType.TYPE_MASK_VARIATION.inv()) or
                    if (passwordVisible) {
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    } else {
                        InputType.TYPE_TEXT_VARIATION_PASSWORD
                    }
            }
            return type
        }

        private fun passwordToggle(): TextView =
            PremiumUi.text(
                context, "Lihat", PremiumUi.Type.LABEL, bold = true, color = GlassUi.TILE_INK
            ).apply {
                gravity = Gravity.CENTER
                minimumWidth = PremiumUi.dp(context, 72)
                minimumHeight = PremiumUi.dp(context, PremiumUi.TOUCH_MIN_DP)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END or Gravity.CENTER_VERTICAL
                )
                contentDescription = "Tampilkan password ${field.label}"
                PremiumUi.makePressable(this, null, PremiumUi.Radius.PILL)
                setOnClickListener {
                    passwordVisible = !passwordVisible
                    val selection = editText.selectionEnd
                    editText.inputType = effectiveInputType()
                    // Ganti variasi password mengubah font; kembalikan default.
                    editText.typeface = Typeface.DEFAULT
                    if (selection >= 0) {
                        editText.setSelection(selection.coerceAtMost(editText.text.length))
                    }
                    text = if (passwordVisible) "Sembunyi" else "Lihat"
                    contentDescription = if (passwordVisible) {
                        "Sembunyikan password ${field.label}"
                    } else {
                        "Tampilkan password ${field.label}"
                    }
                }
            }

        private fun inputSurface(focused: Boolean): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = PremiumUi.dp(context, PremiumUi.Radius.INPUT).toFloat()
                setColor(GlassUi.BG)
                when {
                    hasError -> setStroke(PremiumUi.dp(context, 2), dangerText())
                    focused -> setStroke(PremiumUi.dp(context, 2), GlassUi.ACCENT)
                    else -> setStroke(PremiumUi.dp(context, 1), GlassUi.BORDER)
                }
            }

        fun value(): String {
            val raw = editText.text?.toString().orEmpty()
            return if (field.trim && !field.password) raw.trim() else raw
        }

        fun setError(message: String?) {
            hasError = !message.isNullOrBlank()
            errorView.text = message.orEmpty()
            errorView.visibility = if (hasError) View.VISIBLE else View.GONE
            editText.background = inputSurface(editText.isFocused)
        }

        fun announceError(message: String?) {
            if (!message.isNullOrBlank()) {
                editText.announceForAccessibility("${field.label}: $message")
            }
        }

        fun requestFocusAndSelect() {
            editText.requestFocus()
            val length = editText.text?.length ?: 0
            if (field.selectAllOnFocus && length > 0) {
                editText.setSelection(0, length)
            } else {
                editText.setSelection(length)
            }
        }

        fun setImeAction(action: Int, onAction: () -> Unit) {
            editText.imeOptions = action
            if (action == EditorInfo.IME_ACTION_NONE) return
            editText.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == action) {
                    onAction()
                    true
                } else {
                    false
                }
            }
        }
    }

    // =====================================================================
    // View pendukung
    // =====================================================================

    /** ScrollView dengan batas tinggi maksimum (isi dialog/lembar). */
    private class MaxHeightScrollView(context: Context) : ScrollView(context) {
        var maxHeightPx: Int = Int.MAX_VALUE

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val capped = MeasureSpec.makeMeasureSpec(
                minOf(MeasureSpec.getSize(heightMeasureSpec).takeIf { it > 0 }
                    ?: maxHeightPx, maxHeightPx),
                MeasureSpec.AT_MOST
            )
            super.onMeasure(widthMeasureSpec, capped)
        }
    }

    private enum class Symbol { INFO, CHECK_CIRCLE, WARNING, ALERT_CIRCLE, CHECK, CLONE }

    /**
     * Simbol nada digambar vektor stroke 2dp: subset font ikon yang
     * dibundel tidak memuat glif check/info/peringatan.
     */
    private class SymbolView(
        context: Context,
        private val symbol: Symbol,
        color: Int
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f // satuan kanvas 24: efektif ~2dp sesudah skala
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.color = color
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = minOf(width, height) / 24f
            canvas.save()
            canvas.translate((width - 24f * scale) / 2f, (height - 24f * scale) / 2f)
            canvas.scale(scale, scale)
            when (symbol) {
                Symbol.INFO -> {
                    canvas.drawCircle(12f, 12f, 9f, paint)
                    canvas.drawLine(12f, 11f, 12f, 16.5f, paint)
                    canvas.drawCircle(12f, 7.8f, 1.15f, fillPaint)
                }
                Symbol.CHECK_CIRCLE -> {
                    canvas.drawCircle(12f, 12f, 9f, paint)
                    canvas.drawPath(Path().apply {
                        moveTo(8f, 12.5f)
                        lineTo(11f, 15.5f)
                        lineTo(16.5f, 9f)
                    }, paint)
                }
                Symbol.WARNING -> {
                    canvas.drawPath(Path().apply {
                        moveTo(12f, 3.5f)
                        lineTo(21.5f, 20f)
                        lineTo(2.5f, 20f)
                        close()
                    }, paint)
                    canvas.drawLine(12f, 10f, 12f, 14.5f, paint)
                    canvas.drawCircle(12f, 17.3f, 1.15f, fillPaint)
                }
                Symbol.ALERT_CIRCLE -> {
                    canvas.drawCircle(12f, 12f, 9f, paint)
                    canvas.drawLine(12f, 7.5f, 12f, 13f, paint)
                    canvas.drawCircle(12f, 16.2f, 1.15f, fillPaint)
                }
                Symbol.CHECK -> {
                    canvas.drawPath(Path().apply {
                        moveTo(5f, 13f)
                        lineTo(10f, 18f)
                        lineTo(19f, 6.5f)
                    }, paint)
                }
                Symbol.CLONE -> {
                    canvas.drawRoundRect(RectF(8f, 8f, 20f, 20f), 2.5f, 2.5f, paint)
                    canvas.drawPath(Path().apply {
                        moveTo(16f, 8f)
                        lineTo(16f, 6.5f)
                        arcTo(RectF(13.5f, 4f, 18.5f, 9f), 0f, -90f)
                        lineTo(6.5f, 4f)
                        arcTo(RectF(4f, 4f, 9f, 9f), -90f, -90f)
                        lineTo(4f, 16f)
                    }, paint)
                }
            }
            canvas.restore()
        }
    }
}
