package dev.bennouli.unblocked.sync

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE

/** Every change on the disk goes through here, so that the tests can end the app before any of them. */
internal open class Disk {
    /**
     * Replaces the file as one step: whenever the app is ended, either the old or the new content is there.
     * @param isOnlyHere waits until it is on the disk, for what would be lost for good with the power. That takes some ms.
     */
    @Throws(IOException::class)
    open fun write(file: Path, content: String, isOnlyHere: Boolean = true) {
        Files.createDirectories(file.parent)
        val new = file.resolveSibling("${file.fileName}.new")
        FileChannel.open(new, CREATE, TRUNCATE_EXISTING, WRITE).use { channel ->
            val bytes = ByteBuffer.wrap(content.encodeToByteArray())
            while (bytes.hasRemaining()) channel.write(bytes)
            if (isOnlyHere) channel.force(true)
        }
        Files.move(new, file, ATOMIC_MOVE)
    }

    @Throws(IOException::class)
    open fun delete(file: Path) {
        Files.deleteIfExists(file)
    }

    open fun deleteAll(directory: Path) {
        directory.toFile().deleteRecursively()
    }
}

/** null when it can't be read. */
internal fun readWhole(file: Path): String? = try {
    Files.readAllBytes(file).decodeToString()
} catch (_: IOException) {
    null
}

/** The files in a directory, none if there is no such directory. */
@Throws(IOException::class)
internal fun filesIn(directory: Path): List<Path> = try {
    Files.newDirectoryStream(directory).use { it.toList() }
} catch (_: NoSuchFileException) {
    emptyList()
} catch (error: DirectoryIteratorException) {
    throw error.cause ?: IOException(error)
}
