package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.scan.SyntheticSheets.Shot
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScanSessionTest {
    private val spec = SheetSpec(20, 4)
    private val layout = SheetLayout.build(spec)
    private val page = layout.pages[0]
    private fun frame(marks: Map<Int, Set<Int>>, rotate: Double = 3.0) =
        SyntheticSheets.photograph(SyntheticSheets.render(layout, page, marks), Shot(rotate = rotate, blur = 5))

    private val marksA = SyntheticSheets.randomMarks(page, 4, seed = 1)
    private val marksB = SyntheticSheets.randomMarks(page, 4, seed = 2)
    private val sheetA by lazy { frame(marksA) }
    private val sheetB by lazy { frame(marksB) }
    private val empty by lazy { GrayImage(1440, 1920, ByteArray(1440 * 1920) { 70 }) }

    private class Harness(layout: SheetLayout, keepScanning: Boolean, key: String = "A".repeat(20)) {
        var clock = 0L
        val taken = ArrayList<String>()
        val statuses = ArrayList<ScanStatus>()
        var overlays = 0
        val session = ScanSession(
            layout, key, keepScanning,
            onStatus = { statuses += it },
            onOverlay = { if (it != null) overlays++ },
            onCapture = { taken += it.answers },
            clock = { clock },
        )
        fun see(f: GrayImage, times: Int = 1) = repeat(times) { clock += 100; session.process(f) }
        fun tap(f: GrayImage, times: Int = 1) = repeat(times) { session.capture(); see(f) }
    }

    @Test fun nothingIsTakenUntilTheTeacherAsks() {
        val h = Harness(layout, keepScanning = false)
        h.see(sheetA, 12)
        assertEquals(0, h.taken.size, "must not capture by itself")
        assertTrue(h.overlays >= 8, "live marks should have been published (${h.overlays})")
        h.tap(sheetA)
        assertEquals(listOf(SyntheticSheets.expected(page, marksA)), h.taken)
        h.see(sheetA, 3)
        h.tap(sheetA, 3)
        assertEquals(1, h.taken.size, "a single-sheet session stops after one")
    }

    @Test fun aTapWhileTheSheetIsOutOfViewIsDroppedRatherThanFiringLater() {
        val h = Harness(layout, keepScanning = false)
        h.session.capture()
        h.see(empty)
        h.see(sheetA, 8)
        assertEquals(0, h.taken.size)
    }

    @Test fun oneSheetCannotBeSavedAgainWhileItIsStillInFront() {
        val flicker = marksA.toMutableMap().also { m -> for (q in listOf(3, 9, 14)) m[q] = setOf((m.getValue(q).first() + 1) % 4) }
        val sheetAWobbly = frame(flicker)
        val h = Harness(layout, keepScanning = true)
        h.see(sheetA, 6)
        h.tap(sheetA)
        assertEquals(1, h.taken.size)

        // The camera's reading flickers between two versions of the same sheet: taps are ignored.
        repeat(5) { h.see(sheetA); h.see(sheetAWobbly) }
        h.tap(sheetA, 3); h.tap(sheetAWobbly, 3)
        assertEquals(1, h.taken.size, "one sheet, one score, however many taps")

        // A brief gap isn't the sheet being taken away.
        h.see(empty, 2); h.see(sheetA, 6); h.tap(sheetA, 3)
        assertEquals(1, h.taken.size)

        // Taken away for a moment and put back: a new scan, and then one per tap.
        h.see(empty, 6); h.see(sheetA, 6); h.tap(sheetA, 3)
        assertEquals(2, h.taken.size)

        // A clearly different sheet can be saved straight away, without a gap.
        h.see(sheetB, 6); h.tap(sheetB, 3)
        assertEquals(3, h.taken.size)
        assertEquals(SyntheticSheets.expected(page, marksB), h.taken[2])
    }

    @Test fun afterASaveTheCameraKeepsScanning() {
        val h = Harness(layout, keepScanning = true)
        h.see(sheetA, 6); h.tap(sheetA)
        assertEquals(1, h.taken.size)
        val before = h.overlays
        h.statuses.clear()
        h.see(sheetA, 5)
        assertTrue(h.overlays > before, "marks must keep updating after a save")
        assertTrue(h.statuses.all { it is ScanStatus.NextSheet }, "the status should ask for the next sheet")
        h.see(empty)
        assertTrue(h.statuses.last() is ScanStatus.Searching)
        h.statuses.clear()
        h.see(sheetB, 6)
        assertTrue((h.statuses.last() as? ScanStatus.Reading)?.let { it.frames >= it.needed } == true, "the next sheet should be ready to save")
        h.tap(sheetB)
        assertEquals(2, h.taken.size)
    }

    @Test fun aDiscardedSheetCanBeTakenAgainAtOnce() {
        val h = Harness(layout, keepScanning = true)
        h.see(sheetA, 6); h.tap(sheetA)
        h.tap(sheetA, 3)
        assertEquals(1, h.taken.size, "a sheet that was kept can't be taken twice")
        h.session.discardLast()
        h.see(sheetA, 6); h.tap(sheetA)
        assertEquals(2, h.taken.size)
    }

    @Test fun theLiveTallyCountsRightAndWrongAgainstTheKey() {
        val key = SyntheticSheets.expected(page, marksA)       // the student matches the key everywhere...
        var tally = 0 to 0
        val s = ScanSession(layout, key, false, {}, { if (it != null) tally = it.right to it.wrong }, {}, { 0L })
        repeat(5) { s.process(sheetA) }
        assertEquals(20 to 0, tally)
        val other = CharArray(20) { i -> if (i < 5) 'A' + ((key[i] - 'A' + 1) % 4) else key[i] }.concatToString()   // ...and a key that differs on five items
        var tally2 = 0 to 0
        val s2 = ScanSession(layout, other, false, {}, { if (it != null) tally2 = it.right to it.wrong }, {}, { 0L })
        repeat(5) { s2.process(sheetA) }
        assertEquals(15 to 5, tally2)
    }

    @Test fun theLiveMarksLandOnTheBubblesInTheCameraPicture() {
        val photo = frame(marksA, rotate = 25.0).let { SyntheticSheets.photograph(SyntheticSheets.render(layout, page, marksA), Shot(rotate = 25.0, tilt = 0.15, blur = 5)) }
        val r = SheetReader.read(photo, layout, page) as SheetReading.Success
        // A key that agrees with the student on even items and differs on odd ones.
        val key = CharArray(20) { i -> if (i % 2 == 0) r.answers[i] else 'A' + ((r.answers[i] - 'A' + 1) % 4) }.concatToString()
        val (marks, counts) = OverlayBuilder.build(layout, page, key, r.answers, r.toFrame)
        assertEquals(listOf(10, 10), counts.toList())
        assertEquals(10 + 20, marks.size)   // right: one dot; wrong: one dot and one ring
        for (m in marks) {
            val v = photo[m.x.toInt(), m.y.toInt()]
            when (m.kind) {
                MarkKind.RightDot, MarkKind.WrongDot -> assertTrue(v < 90, "${m.kind} at (${m.x}, ${m.y}) should be on ink, was $v")
                MarkKind.RightRing, MarkKind.MissedRing, MarkKind.PartialRing -> assertTrue(v > 150, "${m.kind} at (${m.x}, ${m.y}) should be on paper, was $v")
            }
            assertTrue(m.radius in 6f..40f, "radius ${m.radius}")
        }
    }
}
