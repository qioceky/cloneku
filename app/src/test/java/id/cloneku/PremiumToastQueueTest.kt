package id.cloneku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Antrean pemberitahuan premium v1.4.0: FIFO, dedupe, batas, prioritas galat. */
class PremiumToastQueueTest {

    private var nextId = 0L
    private fun item(message: String, kind: ToastKind = ToastKind.INFO) =
        PremiumToastQueue.Item(++nextId, message, kind, 3000)

    @Test
    fun firstOfferShowsNow() {
        val queue = PremiumToastQueue()
        val result = queue.offer(item("Halo"))
        assertTrue(result is PremiumToastQueue.OfferResult.ShowNow)
        assertEquals("Halo", queue.current?.message)
    }

    @Test
    fun fifoOrderPreserved() {
        val queue = PremiumToastQueue()
        queue.offer(item("satu"))
        queue.offer(item("dua"))
        queue.offer(item("tiga"))
        assertEquals("dua", queue.finishCurrent()?.message)
        assertEquals("tiga", queue.finishCurrent()?.message)
        assertNull(queue.finishCurrent())
        assertTrue(queue.isEmpty)
    }

    @Test
    fun duplicateCurrentNotQueued() {
        val queue = PremiumToastQueue()
        queue.offer(item("Tautan disalin", ToastKind.SUKSES))
        val result = queue.offer(item("Tautan disalin", ToastKind.SUKSES))
        assertTrue(result is PremiumToastQueue.OfferResult.DuplicateCurrent)
        assertTrue(queue.pending.isEmpty())
    }

    @Test
    fun duplicateTailNotQueued() {
        val queue = PremiumToastQueue()
        queue.offer(item("satu"))
        queue.offer(item("dua"))
        val result = queue.offer(item("dua"))
        assertTrue(result is PremiumToastQueue.OfferResult.DuplicatePending)
        assertEquals(1, queue.pending.size)
    }

    @Test
    fun sameMessageAfterOtherIsNewOccurrence() {
        val queue = PremiumToastQueue()
        queue.offer(item("satu"))
        queue.offer(item("dua"))
        val result = queue.offer(item("satu"))
        assertTrue(result is PremiumToastQueue.OfferResult.Queued)
        assertEquals(2, queue.pending.size)
    }

    @Test
    fun fullQueueDropsNewNonError() {
        val queue = PremiumToastQueue(maxPending = 2)
        queue.offer(item("tampil"))
        queue.offer(item("a"))
        queue.offer(item("b"))
        val result = queue.offer(item("c"))
        assertTrue(result is PremiumToastQueue.OfferResult.Dropped)
        assertEquals(listOf("a", "b"), queue.pending.map { it.message })
    }

    @Test
    fun errorEvictsOldestNonError() {
        val queue = PremiumToastQueue(maxPending = 2)
        queue.offer(item("tampil"))
        queue.offer(item("a"))
        queue.offer(item("b"))
        val result = queue.offer(item("gagal", ToastKind.ERROR))
        assertTrue(result is PremiumToastQueue.OfferResult.Queued)
        assertEquals(
            "a",
            (result as PremiumToastQueue.OfferResult.Queued).evicted?.message
        )
        assertEquals(listOf("b", "gagal"), queue.pending.map { it.message })
    }

    @Test
    fun errorDoesNotEvictError() {
        val queue = PremiumToastQueue(maxPending = 1)
        queue.offer(item("tampil", ToastKind.ERROR))
        queue.offer(item("galat satu", ToastKind.ERROR))
        val result = queue.offer(item("galat dua", ToastKind.ERROR))
        assertTrue(result is PremiumToastQueue.OfferResult.Dropped)
    }

    @Test
    fun clearEmptiesQueue() {
        val queue = PremiumToastQueue()
        queue.offer(item("satu"))
        queue.offer(item("dua"))
        queue.clear()
        assertTrue(queue.isEmpty)
        assertNull(queue.current)
    }

    @Test
    fun inferKindFromRealMessages() {
        assertEquals(
            ToastKind.SUKSES,
            PremiumToastQueue.inferKind("Akun 1 Muse AI ditambahkan")
        )
        assertEquals(
            ToastKind.ERROR,
            PremiumToastQueue.inferKind("Gagal menyimpan file: izin ditolak")
        )
        assertEquals(
            ToastKind.PERINGATAN,
            PremiumToastQueue.inferKind("Belum ada cookie tersimpan untuk akun ini")
        )
        assertEquals(
            ToastKind.INFO,
            PremiumToastQueue.inferKind("Diminimalkan — buka akun yang sama")
        )
    }

    @Test
    fun errorDurationLongerThanSuccess() {
        val success = PremiumToastQueue.defaultDurationMs(ToastKind.SUKSES, "Berhasil")
        val error = PremiumToastQueue.defaultDurationMs(ToastKind.ERROR, "Gagal")
        assertTrue(error > success)
    }

    @Test
    fun longMessageGetsMoreTimeButCapped() {
        val short = PremiumToastQueue.defaultDurationMs(ToastKind.INFO, "Halo")
        val long = PremiumToastQueue.defaultDurationMs(
            ToastKind.INFO, "x".repeat(400)
        )
        assertTrue(long > short)
        assertTrue(long <= short + 2000)
    }
}
