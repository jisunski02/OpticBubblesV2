package dev.jaysonguillen.opticbubbles.data

import dev.jaysonguillen.opticbubbles.sheet.SheetSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/** Screens are fed by database flows, so a change made on one thread has to reach a collector running on another. */
class DesktopLiveUpdatesTest {
    private val folder: File = Files.createTempDirectory("opticbubbles-live").toFile().also { folder ->
        Runtime.getRuntime().addShutdownHook(Thread { folder.deleteRecursively() })
    }

    @Test
    fun aCollectorOnABackgroundThreadSeesWhatIsAddedLater() = runBlocking {
        val database = DesktopLocalDatabase(File(folder, "live.db"))
        val subject = database.repository.addSubject("Math")
        val seen = mutableListOf<List<String>>()
        val first = CompletableDeferred<Unit>()
        val withKey = CompletableDeferred<Unit>()

        val collector = launch(Dispatchers.Default) {
            database.repository.keys(subject).collect { keys ->
                seen += keys.map { it.name }
                if (!first.isCompleted) first.complete(Unit)
                if (keys.isNotEmpty()) withKey.complete(Unit)
            }
        }
        withTimeout(10_000) { first.await() }

        database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4))
        withTimeout(10_000) { withKey.await() }
        collector.cancel()

        assertEquals(listOf(emptyList(), listOf("Quiz 1")), seen)
    }

    @Test
    fun aKeyThatAlreadyExistsIsInTheFirstThingACollectorReceives() = runBlocking {
        val database = DesktopLocalDatabase(File(folder, "existing.db"))
        val subject = database.repository.addSubject("Math")
        database.repository.addKey(subject, "Quiz 1", SheetSpec(20, 4))
        val first = CompletableDeferred<List<String>>()

        val collector = launch(Dispatchers.Default) {
            database.repository.keys(subject).collect { keys -> if (!first.isCompleted) first.complete(keys.map { it.name }) }
        }
        val received = withTimeout(10_000) { first.await() }
        collector.cancel()

        assertEquals(listOf("Quiz 1"), received)
    }
}
