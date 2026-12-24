package id.cloneku

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.lang.ref.WeakReference
import java.util.ArrayDeque
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max
import kotlin.math.min

/** Jenis pesan toast; menentukan ikon, warna tile status, dan durasi bawaan. */
enum class ToastKind { SUKSES, INFO, PERINGATAN, ERROR }

/**
 * Antrean toast murni tanpa dependensi Android, terpisah agar bisa diuji
 * unit test JVM biasa.
 *
 * Aturan:
 * - FIFO, hanya satu item [current] pada satu waktu; sisanya menunggu di
 *   [pending] (maksimum [maxPending], bawaan 3, jadi total tampil+antre 4).
 * - Dedupe beruntun: pesan+jenis yang sama persis dengan [current] menghasilkan
 *   [OfferResult.DuplicateCurrent] (pemanggil memperpanjang timer tampil),
 *   dan yang sama dengan item terakhir di [pending] menghasilkan
 *   [OfferResult.DuplicatePending] (diabaikan). Pesan sama yang tidak
 *   beruntun tetap diantrekan.
 * - Antrean penuh: item baru dibuang ([OfferResult.Dropped]), kecuali item
 *   [ToastKind.ERROR] yang menggeser item non-error tertua di antrean
 *   (dikembalikan sebagai `evicted` agar pemanggil membersihkan sumber daya
 *   item itu). Error tidak pernah menggeser error lain.
 */
class PremiumToastQueue(private val maxPending: Int = DEFAULT_MAX_PENDING) {

    init {
        require(maxPending >= 1) { "maxPending minimal 1" }
    }

    /**
     * Satu pesan. [id] unik dari pemanggil (untuk memetakan aksi/target di
     * lapisan Android). [bottomOffsetDp] null berarti offset ditentukan saat
     * tampil dari Activity tuan rumah (lihat [PremiumToast.register]).
     */
    data class Item(
        val id: Long,
        val message: String,
        val kind: ToastKind,
        val durationMs: Long,
        val bottomOffsetDp: Int? = null,
        val actionLabel: String? = null
    )

    sealed interface OfferResult {
        /** Antrean kosong: tampilkan sekarang. */
        data class ShowNow(val item: Item) : OfferResult

        /** Masuk antrean; [evicted] terisi bila item lama tergeser error baru. */
        data class Queued(val item: Item, val evicted: Item?) : OfferResult

        /** Sama dengan yang sedang tampil: perpanjang timer, jangan antrekan. */
        data class DuplicateCurrent(val item: Item) : OfferResult

        /** Sama dengan ekor antrean: abaikan. */
        data class DuplicatePending(val item: Item) : OfferResult

        /** Antrean penuh: item baru dibuang. */
        data class Dropped(val item: Item) : OfferResult
    }

    var current: Item? = null
        private set

    private val pendingDeque = ArrayDeque<Item>()

    /** Salinan antrean menunggu (tidak termasuk [current]), urutan FIFO. */
    val pending: List<Item>
        get() = ArrayList(pendingDeque)

    val isEmpty: Boolean
        get() = current == null && pendingDeque.isEmpty()

    fun offer(item: Item): OfferResult {
        val cur = current
        if (cur == null) {
            current = item
            return OfferResult.ShowNow(item)
        }
        // Sama dengan yang tampil hanya dedupe bila tidak ada pesan lain di
        // antaranya (benar-benar beruntun); bila antrean sudah berisi pesan
        // lain, pesan ini adalah kejadian baru dan ikut antre di belakang.
        if (pendingDeque.isEmpty() && isSameMessage(cur, item)) {
            return OfferResult.DuplicateCurrent(item)
        }
        val tail = pendingDeque.peekLast()
        if (tail != null && isSameMessage(tail, item)) {
            return OfferResult.DuplicatePending(item)
        }
        if (pendingDeque.size < maxPending) {
            pendingDeque.addLast(item)
            return OfferResult.Queued(item, evicted = null)
        }
        if (item.kind == ToastKind.ERROR) {
            val victim = pendingDeque.firstOrNull { it.kind != ToastKind.ERROR }
            if (victim != null) {
                pendingDeque.remove(victim)
                pendingDeque.addLast(item)
                return OfferResult.Queued(item, evicted = victim)
            }
        }
        return OfferResult.Dropped(item)
    }

    /**
     * Selesaikan [current] dan promosikan item berikutnya menjadi [current].
     * Mengembalikan item yang kini menjadi [current], atau null bila antrean
     * habis / tidak ada yang sedang tampil.
     */
    fun finishCurrent(): Item? {
        if (current == null) return null
        current = pendingDeque.pollFirst()
        return current
    }

    /** Kosongkan semuanya; mengembalikan semua item yang dibuang. */
    fun clear(): List<Item> {
        val removed = ArrayList<Item>()
        current?.let { removed.add(it) }
        removed.addAll(pendingDeque)
        current = null
        pendingDeque.clear()
        return removed
    }

    private fun isSameMessage(a: Item, b: Item): Boolean =
        a.kind == b.kind && a.message == b.message

    companion object {
        const val DEFAULT_MAX_PENDING: Int = 3

        /**
         * Durasi tampil bawaan per jenis (error paling lama), ditambah waktu
         * baca untuk pesan panjang: +30 ms per karakter di atas 48, tambahan
         * maksimum 2.000 ms, total maksimum 7.000 ms.
         */
        fun defaultDurationMs(kind: ToastKind, message: String): Long {
            val base = when (kind) {
                ToastKind.SUKSES -> 2_600L
                ToastKind.INFO -> 3_000L
                ToastKind.PERINGATAN -> 3_800L
                ToastKind.ERROR -> 4_500L
            }
            val extra = ((message.length - 48).coerceAtLeast(0) * 30L)
                .coerceAtMost(2_000L)
            return (base + extra).coerceAtMost(7_000L)
        }

        /**
         * Tebak jenis dari teks pesan Bahasa Indonesia yang dipakai aplikasi
         * ini. Urutan cek: error, lalu peringatan, lalu sukses, sisanya info.
         * Hanya tebakan untuk pemanggil lama yang belum menyebut jenis;
         * pemanggil baru sebaiknya menyebut [ToastKind] eksplisit.
         */
        fun inferKind(message: String): ToastKind {
            val text = message.lowercase(Locale.ROOT)
            val errorWords = listOf(
                "gagal", "tidak bisa", "tidak mendukung", "tidak didukung",
                "tidak dikenali", "bukan ", "error", "kesalahan"
            )
            if (errorWords.any { text.contains(it) }) return ToastKind.ERROR
            val warningWords = listOf(
                "belum", "batas", "wajib", "tidak valid", "tidak ada",
                "peringatan", "hati-hati", "tercapai", "kosong", "periksa"
            )
            if (warningWords.any { text.contains(it) }) return ToastKind.PERINGATAN
            val successWords = listOf(
                "berhasil", "selesai", "ditambahkan", "dihapus", "diperbarui",
                "diimpor", "tersimpan", "disimpan", "disalin", "dinyalakan",
                "dikosongkan", "terhubung"
            )
            if (successWords.any { text.contains(it) }) return ToastKind.SUKSES
            return ToastKind.INFO
        }
    }
}

/**
 * Toast premium CloneKu: pill melayang di atas konten Activity (bukan window
 * sistem), mengikuti token runtime [GlassUi] tema Terang/Gelap, ikon status
 * Font Awesome dalam tile lingkaran berwarna, antrean FIFO anti-tumpang
 * tindih, animasi slide+fade ease-out, dan hormat reduced motion.
 *
 * Cara pakai:
 * ```
 * // Sekali per Activity, idealnya di onResume (offset = jarak dari tepi
 * // bawah window sebelum inset sistem/keyboard ditambahkan):
 * PremiumToast.register(this, NavUi.NAV_CONTENT_CLEARANCE_DP) // MainActivity
 * PremiumToast.register(this, 24)                             // WebViewActivity
 *
 * PremiumToast.show(this, "Akun ditambahkan", ToastKind.SUKSES)
 * PremiumToast.show(this, pesanLama) // jenis ditebak dari teks
 * PremiumToast.show(
 *     this, "Unduhan selesai: video.mp4", ToastKind.SUKSES,
 *     actionLabel = "Buka", onAction = { /* ... */ }
 * )
 * ```
 *
 * Posisi: pill menempel di bawah-tengah decorView Activity tuan rumah,
 * selebar isi (maksimum 420dp dan tidak melebihi lebar layar dikurangi
 * margin 16dp per sisi, aman di layar 320dp). Margin bawah = offset Activity
 * + inset terbesar antara navigation bar dan keyboard (IME), jadi pill naik
 * di atas navbar floating maupun keyboard. Overlay hanya sebesar pill yang
 * bisa disentuh (ketuk = tutup, atau ketuk label aksi); area lain tembus
 * sentuhan ke konten di bawahnya.
 *
 * Siklus hidup: semua referensi Activity lemah (WeakReference/WeakHashMap),
 * overlay dilepas saat toast selesai atau Activity tuan rumah hancur. Bila
 * tuan rumah hancur saat pill tampil (mis. minimize dari WebViewActivity,
 * recreate ganti tema), pill bermigrasi ke Activity foreground berikutnya
 * dengan sisa durasi (minimum 1,2 detik agar sempat terbaca) dan offset
 * Activity baru; aksi opsional dibuang saat migrasi karena lambda-nya bisa
 * menangkap Activity lama. Rotasi tidak meng-recreate Activity (configChanges
 * di manifest), lebar maksimum teks dihitung ulang saat overlay berubah
 * ukuran.
 *
 * Konteks tanpa Activity hidup (unduhan latar selesai sesudah Activity
 * ditutup, konteks aplikasi): pesan ditampilkan sebagai pill premium di
 * Activity foreground terdaftar bila ada. Bila tidak ada, ditunggu sebentar
 * (700 ms, memberi kesempatan Activity berikutnya resume, mis. sesudah
 * minimize), lalu jatuh ke Toast teks sistem agar pesan tidak hilang saat
 * aplikasi di latar. Konsekuensi jujurnya: jalur jatuh itu tampil polos
 * bawaan sistem dan label aksi tidak ikut; itu hanya terjadi bila tidak ada
 * Activity foreground sama sekali. Agar jalur premium selalu tersedia,
 * panggil [register] di MainActivity dan WebViewActivity.
 *
 * Semua API publik aman dipanggil dari thread mana pun; pekerjaan UI
 * dialihkan ke main thread. Token [GlassUi] dibaca saat pill dibangun, jadi
 * tema harus sudah diterapkan (ThemeManager.apply) seperti UI lain.
 */
object PremiumToast {

    private const val DEFAULT_BOTTOM_OFFSET_DP = 24
    private const val DIALOG_BOTTOM_OFFSET_DP = 16
    private const val SIDE_MARGIN_DP = 16
    private const val MAX_PILL_WIDTH_DP = 420
    private const val PILL_RADIUS_DP = 26
    private const val ENTER_MS = 260L
    private const val EXIT_MS = 180L
    private const val HOST_GRACE_MS = 700L
    private const val MIGRATION_GRACE_MS = 900L
    private const val MIGRATION_MIN_REMAINING_MS = 1_200L

    // Ease-out kuat yang sama dengan navbar: masuk cepat, mendarat lembut.
    private val EASE_OUT = PathInterpolator(0.23f, 1f, 0.32f, 1f)

    private val handler = Handler(Looper.getMainLooper())
    private val queue = PremiumToastQueue()
    private val nextId = AtomicLong(1L)

    // Semua state di bawah hanya disentuh main thread.
    private val actions = HashMap<Long, () -> Unit>()
    private val targets = HashMap<Long, WeakReference<Activity>>()
    private val windows = HashMap<Long, WeakReference<Window>>()
    private val registeredOffsets = WeakHashMap<Activity, Int>()
    private var appContext: Context? = null
    private var trackingInstalled = false
    private var foregroundRef: WeakReference<Activity>? = null
    private var foregroundResumed = false

    private var overlay: FrameLayout? = null
    private var pill: LinearLayout? = null
    private var pillText: TextView? = null
    private var hostRef: WeakReference<Activity>? = null
    private var exiting = false
    private var deadlineElapsedMs = 0L
    private var remainingAfterMigrationMs: Long? = null
    private var suppressDetachMigration = false

    private val dismissRunnable = Runnable { dismissCurrentInternal(animate = true) }
    private val fallbackRunnable = Runnable { fallbackToSystemToast() }

    // ------------------------------------------------------------------ API

    /**
     * Tampilkan [message]. [context] boleh Activity, ContextWrapper yang
     * membungkus Activity, atau konteks latar/aplikasi (lihat KDoc kelas
     * untuk jalur jatuhnya). [kind] bawaan ditebak dari teks. [durationMs]
     * null memakai durasi bawaan per jenis + panjang pesan.
     * [bottomOffsetDp] null memakai offset terdaftar Activity tuan rumah,
     * lalu bawaan per Activity (di atas navbar untuk MainActivity, 24dp
     * untuk lainnya), sebelum inset sistem/keyboard ditambahkan.
     * [onAction] hanya dipanggil bila [actionLabel] tampil dan diketuk;
     * ketuk pill di luar label menutup toast tanpa menjalankan aksi.
     * [window] opsional: window dialog yang sedang tampil di atas Activity
     * (mis. dialog Pengaturan). Pill dipasang di decor window itu agar
     * tidak tertutup dialog; offset bawahnya menjadi 16dp dari tepi bawah
     * dialog kecuali [bottomOffsetDp] diisi. Bila dialog ditutup saat pill
     * tampil, pill bermigrasi ke decor Activity dengan sisa durasinya.
     */
    fun show(
        context: Context,
        message: String,
        kind: ToastKind = PremiumToastQueue.inferKind(message),
        durationMs: Long? = null,
        bottomOffsetDp: Int? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        window: Window? = null
    ) {
        val text = message.trim()
        if (text.isEmpty()) return
        runOnMain {
            ensureTracking(context.applicationContext)
            val item = PremiumToastQueue.Item(
                id = nextId.getAndIncrement(),
                message = text,
                kind = kind,
                durationMs = (durationMs
                    ?: PremiumToastQueue.defaultDurationMs(kind, text))
                    .coerceAtLeast(800L),
                bottomOffsetDp = bottomOffsetDp,
                actionLabel = actionLabel?.trim()?.ifEmpty { null }
            )
            unwrapActivity(context)?.takeIf { isAlive(it) }?.let { activity ->
                targets[item.id] = WeakReference(activity)
                notePossibleForeground(activity)
            }
            if (onAction != null && item.actionLabel != null) {
                actions[item.id] = onAction
            }
            if (window != null) windows[item.id] = WeakReference(window)
            when (val result = queue.offer(item)) {
                is PremiumToastQueue.OfferResult.ShowNow ->
                    displayCurrent(HOST_GRACE_MS)
                is PremiumToastQueue.OfferResult.Queued ->
                    result.evicted?.let { forget(it.id) }
                is PremiumToastQueue.OfferResult.DuplicateCurrent -> {
                    forget(item.id)
                    extendCurrent(item.durationMs)
                }
                is PremiumToastQueue.OfferResult.DuplicatePending -> forget(item.id)
                is PremiumToastQueue.OfferResult.Dropped -> forget(item.id)
            }
        }
    }

    /**
     * Daftarkan Activity sebagai calon tuan rumah pill dan (bila
     * [bottomOffsetDp] diisi) offset bawahnya. Panggil di onResume
     * MainActivity (offset [NavUi.NAV_CONTENT_CLEARANCE_DP], di atas navbar
     * floating) dan WebViewActivity (offset 24). Pemanggilan pertama juga
     * memasang pelacak siklus hidup untuk migrasi/jalur jatuh latar.
     * Tidak wajib unregister: referensi lemah dan dibersihkan saat destroy,
     * tetapi [unregister] tersedia bila Activity ingin berhenti jadi tuan
     * rumah lebih awal.
     */
    fun register(activity: Activity, bottomOffsetDp: Int? = null) {
        runOnMain {
            ensureTracking(activity.applicationContext)
            if (bottomOffsetDp != null) registeredOffsets[activity] = bottomOffsetDp
            notePossibleForeground(activity)
            if (queue.current != null && pill == null && !exiting) {
                handler.removeCallbacks(fallbackRunnable)
                displayCurrent(HOST_GRACE_MS)
            }
        }
    }

    /** Berhenti menjadikan [activity] tuan rumah; pill yang tampil di sana ditutup. */
    fun unregister(activity: Activity) {
        runOnMain {
            registeredOffsets.remove(activity)
            if (foregroundRef?.get() === activity) {
                foregroundRef = null
                foregroundResumed = false
            }
            if (hostRef?.get() === activity && pill != null) {
                dismissCurrentInternal(animate = false)
            }
        }
    }

    /** Tutup toast yang sedang tampil (beranimasi), lalu tampilkan antrean berikutnya. */
    fun dismissCurrent() {
        runOnMain { dismissCurrentInternal(animate = true) }
    }

    /** Buang toast tampil + seluruh antrean tanpa animasi. */
    fun cancelAll() {
        runOnMain {
            handler.removeCallbacks(dismissRunnable)
            handler.removeCallbacks(fallbackRunnable)
            queue.clear()
            actions.clear()
            targets.clear()
            windows.clear()
            remainingAfterMigrationMs = null
            exiting = false
            teardownView()
        }
    }

    /** True bila pill sedang terlihat di layar. */
    fun isShowing(): Boolean = pill != null

    /** Jumlah pesan tampil + menunggu antrean. */
    fun activeCount(): Int =
        (if (queue.current != null) 1 else 0) + queue.pending.size

    // ------------------------------------------------------------- internal

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else handler.post(block)
    }

    private fun forget(id: Long) {
        actions.remove(id)
        targets.remove(id)
        windows.remove(id)
    }

    private fun isAlive(activity: Activity): Boolean =
        !activity.isFinishing && !activity.isDestroyed

    private fun unwrapActivity(context: Context): Activity? {
        var current: Context? = context
        var depth = 0
        while (current != null && depth < 8) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext
            depth++
        }
        return null
    }

    /**
     * Activity yang baru saja dipakai/di-register dan decor-nya sudah
     * terpasang hampir pasti sedang foreground; catat agar pesan latar bisa
     * langsung tampil premium walau pelacak siklus hidup baru terpasang
     * sesudah onResume Activity itu lewat.
     */
    private fun notePossibleForeground(activity: Activity) {
        if (isAlive(activity) && activity.window?.decorView?.isAttachedToWindow == true) {
            foregroundRef = WeakReference(activity)
            foregroundResumed = true
        }
    }

    private fun ensureTracking(applicationContext: Context?) {
        if (applicationContext != null) appContext = applicationContext
        if (trackingInstalled) return
        val app = applicationContext as? Application ?: return
        trackingInstalled = true
        app.registerActivityLifecycleCallbacks(object :
            Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit

            override fun onActivityResumed(activity: Activity) {
                foregroundRef = WeakReference(activity)
                foregroundResumed = true
                if (queue.current != null && pill == null && !exiting) {
                    handler.removeCallbacks(fallbackRunnable)
                    displayCurrent(HOST_GRACE_MS)
                }
            }

            override fun onActivityPaused(activity: Activity) {
                if (foregroundRef?.get() === activity) foregroundResumed = false
            }

            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

            override fun onActivityDestroyed(activity: Activity) {
                onHostDestroyed(activity)
            }
        })
    }

    private fun onHostDestroyed(activity: Activity) {
        registeredOffsets.remove(activity)
        if (foregroundRef?.get() === activity) {
            foregroundRef = null
            foregroundResumed = false
        }
        // Aksi/target yang menunjuk Activity mati tidak boleh dijalankan lagi.
        val staleIds = targets.entries
            .filter { it.value.get() === activity }
            .map { it.key }
        staleIds.forEach { forget(it) }

        if (hostRef?.get() !== activity || pill == null) return
        if (exiting) {
            // Sudah ditutup pengguna/aksi, animasi keluar belum selesai:
            // jangan migrasi, langsung selesaikan dan promosikan antrean.
            handler.removeCallbacks(dismissRunnable)
            exiting = false
            teardownView()
            finishAndPromote()
            return
        }
        // Tuan rumah hancur di tengah tampil (minimize/recreate): simpan sisa
        // durasi, lepas view dari window lama, migrasi ke foreground berikut.
        val item = queue.current
        handler.removeCallbacks(dismissRunnable)
        exiting = false
        teardownView()
        if (item == null) return
        actions.remove(item.id)
        val remaining = deadlineElapsedMs - SystemClock.elapsedRealtime()
        remainingAfterMigrationMs = remaining
            .coerceAtLeast(MIGRATION_MIN_REMAINING_MS)
            .coerceAtMost(item.durationMs)
        val foreground = foregroundRef?.get()
        if (foregroundResumed && foreground != null && isAlive(foreground)) {
            displayCurrent(0L)
        } else {
            handler.removeCallbacks(fallbackRunnable)
            handler.postDelayed(fallbackRunnable, MIGRATION_GRACE_MS)
        }
    }

    private fun resolveHost(item: PremiumToastQueue.Item): Activity? {
        val foreground = foregroundRef?.get()
            ?.takeIf { foregroundResumed && isAlive(it) }
        val target = targets[item.id]?.get()?.takeIf { isAlive(it) }
        return when {
            target != null && (foreground == null || foreground === target) -> target
            foreground != null -> foreground
            else -> target
        }
    }

    private fun displayCurrent(graceMs: Long) {
        val item = queue.current ?: return
        if (pill != null || exiting) return
        val host = resolveHost(item)
        if (host == null) {
            if (graceMs > 0L) {
                handler.removeCallbacks(fallbackRunnable)
                handler.postDelayed(fallbackRunnable, graceMs)
            } else {
                fallbackToSystemToast()
            }
            return
        }
        handler.removeCallbacks(fallbackRunnable)
        val windowDecor = windows[item.id]?.get()?.decorView as? ViewGroup
        val inDialogWindow = windowDecor != null && windowDecor.isAttachedToWindow
        val decor = if (inDialogWindow) {
            windowDecor
        } else {
            host.window?.decorView as? ViewGroup
        }
        if (decor == null) {
            fallbackToSystemToast()
            return
        }
        val built = buildPill(host, item, inDialogWindow)
        overlay = built.first
        pill = built.second
        hostRef = WeakReference(host)
        decor.addView(built.first)
        ViewCompat.requestApplyInsets(built.first)

        val showMs = remainingAfterMigrationMs ?: item.durationMs
        remainingAfterMigrationMs = null
        deadlineElapsedMs = SystemClock.elapsedRealtime() + showMs
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, showMs)

        val pillView = built.second
        pillView.post {
            if (pillView.isAttachedToWindow) {
                pillView.announceForAccessibility(item.message)
            }
        }
        if (animatorsEnabled(host)) {
            pillView.alpha = 0f
            pillView.translationY = GlassUi.dp(host, 16).toFloat()
            pillView.scaleX = 0.97f
            pillView.scaleY = 0.97f
            pillView.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(ENTER_MS)
                .setInterpolator(EASE_OUT)
                .start()
        }
    }

    private fun extendCurrent(durationMs: Long) {
        if (pill == null || exiting) return
        val newDeadline = SystemClock.elapsedRealtime() + durationMs
        if (newDeadline <= deadlineElapsedMs) return
        deadlineElapsedMs = newDeadline
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(
            dismissRunnable,
            newDeadline - SystemClock.elapsedRealtime()
        )
    }

    private fun dismissCurrentInternal(animate: Boolean) {
        queue.current ?: return
        handler.removeCallbacks(fallbackRunnable)
        val pillView = pill
        if (pillView == null) {
            finishAndPromote()
            return
        }
        if (exiting) return
        handler.removeCallbacks(dismissRunnable)
        val host = hostRef?.get()
        if (!animate || host == null || !animatorsEnabled(host)) {
            teardownView()
            finishAndPromote()
            return
        }
        exiting = true
        // Keluar ke arah yang sama dengan masuk (ke bawah), dari nilai
        // tampilan saat ini, jadi ketuk di tengah animasi masuk tidak melompat.
        pillView.animate().cancel()
        pillView.animate()
            .alpha(0f)
            .translationY(GlassUi.dp(host, 10).toFloat())
            .scaleX(0.98f)
            .scaleY(0.98f)
            .setDuration(EXIT_MS)
            .setInterpolator(EASE_OUT)
            .withEndAction {
                exiting = false
                teardownView()
                finishAndPromote()
            }
            .start()
    }

    private fun finishAndPromote() {
        val finished = queue.current
        if (finished != null) forget(finished.id)
        remainingAfterMigrationMs = null
        val next = queue.finishCurrent()
        if (next != null) displayCurrent(HOST_GRACE_MS)
    }

    private fun fallbackToSystemToast() {
        if (pill != null || exiting) return
        val item = queue.current ?: return
        val context = appContext
        if (context != null) {
            val length = if (item.durationMs > 3_000L) {
                Toast.LENGTH_LONG
            } else {
                Toast.LENGTH_SHORT
            }
            // Toast teks sistem: satu-satunya jalur yang tetap terlihat saat
            // tidak ada Activity foreground (aplikasi di latar).
            Toast.makeText(context, item.message, length).show()
        }
        finishAndPromote()
    }

    private fun teardownView() {
        suppressDetachMigration = true
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        suppressDetachMigration = false
        overlay = null
        pill = null
        pillText = null
        hostRef = null
    }

    private fun animatorsEnabled(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            // areAnimatorsEnabled baru ada API 26; di bawahnya baca skala
            // durasi animator langsung (0 = animasi dimatikan pengguna).
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) != 0f
        }

    // ------------------------------------------------------------------ UI

    private data class StatusStyle(
        val tileBg: Int,
        val tileInk: Int,
        val glyph: String,
        val iconSp: Float
    )

    /**
     * Warna tile status mengikuti pasangan tint yang sudah dipakai badge
     * sesi/avatar di aplikasi (kontras teks-ikon di atas tint-nya terjaga di
     * kedua tema); INFO memakai token tile aksen. Glif hanya memakai yang
     * terbukti ada di cmap font Font Awesome subset yang dibundel (19 glif
     * solid; glif centang/info/segitiga peringatan klasik tidak termasuk),
     * jadi status dibedakan terutama oleh warna tile + teks pesan, ikon
     * bersifat dekoratif untuk pembaca layar.
     */
    private fun statusStyle(kind: ToastKind): StatusStyle {
        val dark = isDarkPalette()
        return when (kind) {
            ToastKind.SUKSES -> StatusStyle(
                tileBg = Color.parseColor(if (dark) "#173B26" else "#E7F6EC"),
                tileInk = Color.parseColor(if (dark) "#86EFAC" else "#166534"),
                glyph = Fa.CIRCLE_PLUS,
                iconSp = 17f
            )
            ToastKind.INFO -> StatusStyle(
                tileBg = GlassUi.TILE_BG,
                tileInk = GlassUi.TILE_INK,
                glyph = Fa.CLONE,
                iconSp = 15f
            )
            ToastKind.PERINGATAN -> StatusStyle(
                tileBg = Color.parseColor(if (dark) "#3D2E12" else "#FEF3C7"),
                tileInk = Color.parseColor(if (dark) "#FCD34D" else "#92400E"),
                glyph = Fa.SHIELD,
                iconSp = 14f
            )
            ToastKind.ERROR -> StatusStyle(
                tileBg = Color.parseColor(if (dark) "#3F1D2B" else "#FDECEF"),
                tileInk = Color.parseColor(if (dark) "#FDA4AF" else "#9F1239"),
                glyph = Fa.XMARK,
                iconSp = 13f
            )
        }
    }

    /** Tema efektif dari token runtime, sama seperti badge sesi AccountUi. */
    private fun isDarkPalette(): Boolean {
        val bg = GlassUi.BG
        val luminance = 0.299 * Color.red(bg) +
            0.587 * Color.green(bg) + 0.114 * Color.blue(bg)
        return luminance < 128.0
    }

    private fun resolveBottomOffsetDp(host: Activity, item: PremiumToastQueue.Item): Int =
        item.bottomOffsetDp
            ?: registeredOffsets[host]
            ?: if (host.javaClass.simpleName == "MainActivity") {
                // Jaring pengaman bila register() terlewat: tetap di atas
                // navbar floating. Jalur utama tetap register() eksplisit.
                NavUi.NAV_CONTENT_CLEARANCE_DP
            } else {
                DEFAULT_BOTTOM_OFFSET_DP
            }

    private fun buildPill(
        host: Activity,
        item: PremiumToastQueue.Item,
        inDialogWindow: Boolean
    ): Pair<FrameLayout, LinearLayout> {
        val style = statusStyle(item.kind)
        val offsetDp = if (inDialogWindow) {
            item.bottomOffsetDp ?: DIALOG_BOTTOM_OFFSET_DP
        } else {
            resolveBottomOffsetDp(host, item)
        }
        val action = actions[item.id]
        val showAction = item.actionLabel != null && action != null

        val text = TextView(host).apply {
            this.text = item.message
            textSize = 14f
            setTextColor(GlassUi.INK)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.15f)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        pillText = text

        val iconTile = FrameLayout(host).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(style.tileBg)
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(
                GlassUi.dp(host, 32), GlassUi.dp(host, 32)
            )
            addView(
                faIcon(host, style.glyph, style.iconSp, style.tileInk).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                }
            )
        }

        val pillView = LinearLayout(host).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = GlassUi.dp(host, 52)
            // Radius luar = radius tile lingkaran (16) + padding sisi ikon
            // (10), jadi lengkung pill dan tile konsentris.
            background = RippleDrawable(
                ColorStateList.valueOf(
                    (GlassUi.ACCENT and 0x00FFFFFF) or (0x33 shl 24)
                ),
                pillDrawable(fill = GlassUi.CARD, stroke = GlassUi.BORDER, host),
                pillDrawable(fill = Color.WHITE, stroke = null, host)
            )
            elevation = GlassUi.dp(host, 10).toFloat()
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(
                        0, 0, view.width, view.height,
                        GlassUi.dp(host, PILL_RADIUS_DP).toFloat()
                    )
                }
            }
            clipToOutline = true
            // Padding sisi ikon lebih kecil dari sisi teks (optik): tile
            // lingkaran sudah membawa ruang napasnya sendiri.
            setPadding(
                GlassUi.dp(host, 10), GlassUi.dp(host, 10),
                GlassUi.dp(host, if (showAction) 8 else 16), GlassUi.dp(host, 10)
            )
            isClickable = true
            isFocusable = false
            contentDescription = item.message
            setOnClickListener { dismissCurrentInternal(animate = true) }
            setOnTouchListener { view, event ->
                if (animatorsEnabled(host) && !exiting) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> view.animate()
                            .scaleX(0.98f).scaleY(0.98f).setDuration(90L)
                            .setInterpolator(EASE_OUT).start()
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                            view.animate()
                                .scaleX(1f).scaleY(1f).setDuration(120L)
                                .setInterpolator(EASE_OUT).start()
                    }
                }
                false
            }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            )
        }
        pillView.addView(iconTile)
        text.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = GlassUi.dp(host, 10) }
        pillView.addView(text)

        if (showAction) {
            val actionView = TextView(host).apply {
                this.text = item.actionLabel
                textSize = 14f
                setTextColor(GlassUi.TILE_INK)
                setTypeface(typeface, Typeface.BOLD)
                gravity = Gravity.CENTER
                minWidth = GlassUi.dp(host, 48)
                minimumHeight = GlassUi.dp(host, 48)
                setPadding(
                    GlassUi.dp(host, 12), 0, GlassUi.dp(host, 12), 0
                )
                background = RippleDrawable(
                    ColorStateList.valueOf(GlassUi.TILE_BG),
                    null,
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = GlassUi.dp(host, 999).toFloat()
                        setColor(Color.WHITE)
                    }
                )
                isClickable = true
                isFocusable = true
                contentDescription = item.actionLabel
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    GlassUi.dp(host, 48)
                ).apply { marginStart = GlassUi.dp(host, 4) }
                setOnClickListener {
                    dismissCurrentInternal(animate = true)
                    action.invoke()
                }
            }
            pillView.addView(actionView)
        }

        // Overlay setinggi layar tetapi tidak clickable/focusable: sentuhan
        // di luar pill tembus ke konten di bawahnya, hanya pill yang
        // menangkap sentuhan. Padding overlay = margin aman pill.
        val overlayView = FrameLayout(host).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(
                GlassUi.dp(host, SIDE_MARGIN_DP), 0,
                GlassUi.dp(host, SIDE_MARGIN_DP),
                GlassUi.dp(host, offsetDp + DEFAULT_BOTTOM_OFFSET_DP)
            )
            addView(pillView)
        }
        ViewCompat.setOnApplyWindowInsetsListener(overlayView) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                GlassUi.dp(host, SIDE_MARGIN_DP) + bars.left,
                bars.top,
                GlassUi.dp(host, SIDE_MARGIN_DP) + bars.right,
                GlassUi.dp(host, offsetDp) + max(bars.bottom, ime.bottom)
            )
            updateTextMaxWidth(host, overlayView, showAction)
            insets
        }
        overlayView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateTextMaxWidth(host, overlayView, showAction)
        }
        updateTextMaxWidth(host, overlayView, showAction)
        // Window dialog ditutup saat pill tampil: decor-nya lepas dari
        // window, pill bermigrasi ke decor Activity (bukan hilang diam-diam
        // sampai timer habis). Pelepasan disengaja ditekan teardownView().
        pillView.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) = Unit

                override fun onViewDetachedFromWindow(view: View) {
                    if (suppressDetachMigration || exiting || pill !== view) return
                    val currentHost = hostRef?.get() ?: return
                    if (!isAlive(currentHost)) return
                    handler.removeCallbacks(dismissRunnable)
                    val remaining = deadlineElapsedMs -
                        SystemClock.elapsedRealtime()
                    remainingAfterMigrationMs = remaining
                        .coerceAtLeast(MIGRATION_MIN_REMAINING_MS)
                        .coerceAtMost(item.durationMs)
                    windows.remove(item.id)
                    teardownView()
                    displayCurrent(0L)
                }
            }
        )
        return overlayView to pillView
    }

    private fun pillDrawable(fill: Int, stroke: Int?, host: Context): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = GlassUi.dp(host, PILL_RADIUS_DP).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(GlassUi.dp(host, 1), stroke)
        }

    /**
     * Lebar teks maksimum agar pill tidak melebihi lebar layar dikurangi
     * margin sisi (dan inset potongan layar di padding overlay), dengan
     * plafon 420dp di layar lebar. Dihitung ulang tiap overlay berubah
     * ukuran, jadi rotasi di tengah tampil tetap rapi.
     */
    private fun updateTextMaxWidth(
        host: Context,
        overlayView: FrameLayout,
        showAction: Boolean
    ) {
        val text = pillText ?: return
        val available = if (overlayView.width > 0) {
            overlayView.width - overlayView.paddingLeft - overlayView.paddingRight
        } else {
            host.resources.displayMetrics.widthPixels -
                GlassUi.dp(host, SIDE_MARGIN_DP * 2)
        }
        val pillMax = min(available, GlassUi.dp(host, MAX_PILL_WIDTH_DP))
        // Padding pill (10+16) + tile ikon 32 + jarak ikon-teks 10,
        // plus ruang label aksi bila ada.
        val reserved = GlassUi.dp(host, 68) +
            if (showAction) GlassUi.dp(host, 76) else 0
        val textMax = max(GlassUi.dp(host, 120), pillMax - reserved)
        if (text.maxWidth != textMax) text.maxWidth = textMax
    }
}
