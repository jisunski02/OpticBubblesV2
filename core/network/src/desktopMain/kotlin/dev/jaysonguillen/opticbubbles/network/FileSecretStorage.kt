package dev.jaysonguillen.opticbubbles.network

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Properties

/**
 * Keeps secrets in a file in the app's own folder that only this user can read (permission 600 on macOS and Linux; on Windows the file lives in the
 * user's private application-data folder). There is no operating-system keychain behind it yet.
 */
class FileSecretStorage(private val file: File) : SecretStorage {
    @Synchronized
    override fun get(key: String): String? = read().getProperty(key)

    @Synchronized
    override fun put(key: String, value: String) {
        val all = read().apply { setProperty(key, value) }
        write(all)
    }

    @Synchronized
    override fun remove(key: String) {
        val all = read()
        if (all.remove(key) != null) write(all)
    }

    private fun read(): Properties = Properties().apply {
        if (file.exists()) file.inputStream().use { load(it) }
    }

    private fun write(all: Properties) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, file.name + ".tmp")
        // Created private from the start, so the secret is never briefly readable by others.
        runCatching { Files.deleteIfExists(temporary.toPath()) }
        runCatching {
            Files.createFile(temporary.toPath(), PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        }.onFailure { temporary.createNewFile() }
        temporary.outputStream().use { all.store(it, null) }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    companion object {
        /** The folder the desktop app keeps its things in: `%APPDATA%\OpticBubbles` on Windows, `~/.opticbubbles` elsewhere. */
        fun defaultFile(): File {
            val home = System.getenv("OPTICBUBBLES_HOME")?.takeIf { it.isNotBlank() }
            val appData = System.getenv("APPDATA")
            val folder = when {
                home != null -> File(home)
                appData != null -> File(appData, "OpticBubbles")
                else -> File(System.getProperty("user.home"), ".opticbubbles")
            }
            return File(folder, "secrets.properties")
        }
    }
}
