package dev.jaysonguillen.opticbubbles.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The pictures were checked once with an independent decoder (OpenCV read three links back exactly); these keep the shape right. */
class QrMatrixTest {
    @Test
    fun theSignInFormStartsEmptyAndFillsOnlyWhatTheEnvironmentGives() {
        assertEquals(SignInPrefill(), SignInPrefill.from { null })
        val some = mapOf("OPTICBUBBLES_SERVER" to "http://localhost:8080", "OPTICBUBBLES_EMAIL" to "a@s.test")
        assertEquals(SignInPrefill(server = "http://localhost:8080", email = "a@s.test"), SignInPrefill.from { some[it] })
    }

    private val link = "http://localhost:8080/s/" + "ab12".repeat(16)

    @Test
    fun theGridIsSquareAndBiggerForLongerText() {
        val short = QrMatrix.of("https://x.test/s/a")
        val long = QrMatrix.of(link)
        assertTrue(short.all { it.size == short.size })
        assertTrue(long.all { it.size == long.size })
        assertTrue(long.size > short.size)
        assertEquals(0, (long.size - 17) % 4, "sizes are 21, 25, 29... modules")
    }

    @Test
    fun theThreeCornerMarkersAreThere() {
        val grid = QrMatrix.of(link)
        val last = grid.size - 1
        for ((top, left) in listOf(0 to 0, 0 to last - 6, last - 6 to 0)) {
            for (offset in 0..6) {
                assertTrue(grid[top][left + offset] && grid[top + 6][left + offset] && grid[top + offset][left] && grid[top + offset][left + 6], "outer ring of the marker at $top,$left")
            }
            assertTrue(grid[top + 3][left + 3], "the marker's centre")
            assertTrue(!grid[top + 1][left + 1] && !grid[top + 1][left + 5], "the light ring inside it")
        }
    }

    @Test
    fun theSameTextAlwaysMakesTheSameCode() {
        assertEquals(QrMatrix.of(link), QrMatrix.of(link))
        assertTrue(QrMatrix.of(link) != QrMatrix.of(link + "x"))
    }
}
