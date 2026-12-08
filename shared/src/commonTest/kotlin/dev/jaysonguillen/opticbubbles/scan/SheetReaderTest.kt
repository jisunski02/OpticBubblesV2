package dev.jaysonguillen.opticbubbles.scan

import dev.jaysonguillen.opticbubbles.scan.SyntheticSheets.Shot
import dev.jaysonguillen.opticbubbles.sheet.PageLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetLayout
import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class SheetReaderTest {
    private fun check(
        spec: SheetSpec,
        shot: Shot,
        name: String,
        level: Int = 0,
        marks: ((PageLayout) -> Map<Int, Set<Int>>)? = null,
    ) {
        val layout = SheetLayout.build(spec)
        val page = layout.pages[0]
        val answers = marks?.invoke(page) ?: SyntheticSheets.randomMarks(page, spec.choices, seed = spec.questions)
        val frame = SyntheticSheets.photograph(SyntheticSheets.render(layout, page, answers, level), shot)

        val result = SheetReader.read(frame, layout, page)
        if (result !is SheetReading.Success) fail("$name: sheet not read ($result)")
        val want = SyntheticSheets.expected(page, answers)
        val wrong = want.indices.filter { want[it] != result.answers[it] }.map { "${page.firstQuestion + it}: want ${want[it]} got ${result.answers[it]}" }
        assertTrue(wrong.isEmpty(), "$name: ${wrong.size}/${want.length} wrong -> ${wrong.take(8)}")
    }

    @Test fun solvingAPerspectiveMapRoundTrips() {
        val a = listOf(Pt(0.0, 0.0), Pt(100.0, 0.0), Pt(100.0, 150.0), Pt(0.0, 150.0))
        val b = listOf(Pt(12.0, 30.0), Pt(190.0, 8.0), Pt(205.0, 260.0), Pt(-4.0, 240.0))
        val h = Homography.fromPoints(a, b)!!
        for (i in 0 until 4) {
            val p = Homography.map(h, a[i].x, a[i].y)
            assertTrue(kotlin.math.abs(p.x - b[i].x) < 1e-6 && kotlin.math.abs(p.y - b[i].y) < 1e-6, "corner $i landed at (${p.x}, ${p.y})")
        }
        val back = Homography.fromPoints(b, a)!!
        val mid = Homography.map(back, Homography.map(h, 37.0, 91.0).x, Homography.map(h, 37.0, 91.0).y)
        assertTrue(kotlin.math.abs(mid.x - 37.0) < 1e-6 && kotlin.math.abs(mid.y - 91.0) < 1e-6)
    }

    @Test fun cleanUpright() = check(SheetSpec(20, 4), Shot(), "clean")
    @Test fun threeChoices() = check(SheetSpec(20, 3), Shot(rotate = 4.0), "A-C")
    @Test fun fiveChoices() = check(SheetSpec(40, 5), Shot(rotate = -6.0), "A-E")
    @Test fun slightRotationAndTilt() = check(SheetSpec(20, 4), Shot(rotate = 8.0, tilt = 0.08), "rot8 tilt")
    @Test fun strongRotationAndTilt() = check(SheetSpec(20, 4), Shot(rotate = 25.0, tilt = 0.15), "rot25 tilt15")
    @Test fun upsideDown() = check(SheetSpec(20, 4), Shot(rotate = 180.0), "180")
    @Test fun sideways90() = check(SheetSpec(20, 4), Shot(rotate = 90.0), "90")
    @Test fun sideways270() = check(SheetSpec(20, 4), Shot(rotate = -90.0), "270")
    @Test fun lightGradientBlurAndNoise() = check(SheetSpec(20, 4), Shot(rotate = 5.0, tilt = 0.06, gradient = 0.5, blur = 5, noise = 6.0), "light+blur+noise")
    @Test fun pencilIsLighterThanPen() = check(SheetSpec(20, 4), Shot(rotate = 3.0, gradient = 0.4, blur = 5), "pencil", level = 110)
    @Test fun brightDesk() = check(SheetSpec(20, 4), Shot(desk = 235, rotate = 6.0), "bright desk")
    @Test fun dense150x5() = check(SheetSpec(150, 5), Shot(rotate = 4.0, tilt = 0.05, blur = 5), "150x5")
    @Test fun dense150x3() = check(SheetSpec(150, 3), Shot(rotate = -3.0, tilt = 0.04, blur = 5), "150x3")
    @Test fun dense101x4() = check(SheetSpec(101, 4), Shot(rotate = 6.0, tilt = 0.06, blur = 5), "101x4")
    @Test fun dense150x5LightAndNoise() = check(SheetSpec(150, 5), Shot(rotate = 2.0, tilt = 0.05, gradient = 0.4, blur = 5, noise = 5.0), "150x5 light+noise")
    @Test fun dense150x5Pencil() = check(SheetSpec(150, 5), Shot(rotate = 3.0, gradient = 0.3, blur = 5), "150x5 pencil", level = 110)

    @Test fun blankAndDoubleShadedItemsAreReportedAsSuch() = check(
        SheetSpec(20, 4), Shot(rotate = 5.0, blur = 5), "blank/double",
        marks = { p -> (p.firstQuestion..p.lastQuestion).associateWith { q -> when (q % 4) { 0 -> emptySet(); 1 -> setOf(0, 2); else -> setOf(q % 4) } } },
    )

    @Test fun aSheetOfAnotherSizeIsRejectedAsTheWrongTemplate() {
        val sheet = SheetSpec(20, 4)
        val real = SheetLayout.build(sheet)
        val frame = SyntheticSheets.photograph(
            SyntheticSheets.render(real, real.pages[0], SyntheticSheets.randomMarks(real.pages[0], 4, 1)),
            Shot(rotate = 3.0, blur = 5, noise = 6.0),
        )
        for ((q, c) in listOf(40 to 4, 30 to 5, 20 to 3, 25 to 4, 100 to 4)) {
            val layout = SheetLayout.build(SheetSpec(q, c))
            val r = SheetReader.read(frame, layout, layout.pages[0])
            assertTrue(r is SheetReading.WrongSheet, "a ${q}x$c template should not accept a 20x4 sheet, got $r")
        }
        assertTrue(SheetReader.read(frame, real, real.pages[0]) is SheetReading.Success, "the right template must still be accepted")
    }

    @Test fun noSheetInThePictureIsNotFound() {
        val layout = SheetLayout.build(SheetSpec(20, 4))
        val empty = GrayImage(1440, 1920, ByteArray(1440 * 1920) { 90 })
        assertTrue(SheetReader.read(empty, layout, layout.pages[0]) is SheetReading.NotFound)
    }

    @Test fun theMapBackToThePictureLandsOnShadedBubbles() {
        val spec = SheetSpec(20, 4)
        val layout = SheetLayout.build(spec)
        val page = layout.pages[0]
        val marks = SyntheticSheets.randomMarks(page, 4, 9)
        val frame = SyntheticSheets.photograph(SyntheticSheets.render(layout, page, marks), Shot(rotate = 25.0, tilt = 0.15, blur = 5))
        val r = SheetReader.read(frame, layout, page) as SheetReading.Success
        var checked = 0
        for (b in page.bubbles) {
            val p = SheetReader.toFrame(r.toFrame, b.cx, b.cy)
            val v = frame[p[0].toInt(), p[1].toInt()]
            if (b.choiceIndex in marks.getValue(b.question)) { assertEquals(true, v < 90, "shaded bubble ${b.question}/${b.choiceIndex} at (${p[0]}, ${p[1]}) read $v"); checked++ }
            else assertEquals(true, v > 150, "empty bubble ${b.question}/${b.choiceIndex} at (${p[0]}, ${p[1]}) read $v")
        }
        assertEquals(20, checked)
    }

    @Test fun aSheetThatDoesNotMatchTheKeyNamesWhatItIsFromItsOwnCode() {
        val sheet = SheetSpec(50, 4)
        val real = SheetLayout.build(sheet)
        val frame = SyntheticSheets.photograph(
            SyntheticSheets.render(real, real.pages[0], SyntheticSheets.randomMarks(real.pages[0], 4, 1)),
            Shot(rotate = 7.0, tilt = 0.06, blur = 5, noise = 6.0),
        )
        // Whatever key was chosen, the sheet says it is 50 items A-D.
        for ((q, c) in listOf(20 to 4, 20 to 3, 50 to 3, 50 to 5, 100 to 4, 150 to 5)) {
            val layout = SheetLayout.build(SheetSpec(q, c))
            val r = SheetReader.read(frame, layout, layout.pages[0])
            assertTrue(r is SheetReading.WrongSheet, "a ${q}x$c key should not accept a 50x4 sheet, got $r")
            assertEquals(sheet, r.found, "a ${q}x$c key: the sheet should say what it is")
        }
        assertTrue(SheetReader.read(frame, real, real.pages[0]) is SheetReading.Success, "the matching key must still be accepted")
    }

    @Test fun aSheetPrintedBeforeCodesExistedIsStillRejectedButCannotBeNamed() {
        val real = SheetLayout.build(SheetSpec(50, 4))
        val old = SyntheticSheets.photograph(
            SyntheticSheets.render(real, real.pages[0], SyntheticSheets.randomMarks(real.pages[0], 4, 1), withCode = false),
            Shot(rotate = 4.0, blur = 5),
        )
        val other = SheetLayout.build(SheetSpec(20, 4))
        val r = SheetReader.read(old, other, other.pages[0])
        assertTrue(r is SheetReading.WrongSheet && r.found == null, "an old sheet is a wrong sheet with no name, got $r")
        assertTrue(SheetReader.read(old, real, real.pages[0]) is SheetReading.Success, "an old sheet still scans with its own key")
    }
}
