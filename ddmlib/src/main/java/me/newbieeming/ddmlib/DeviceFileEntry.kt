package me.newbieeming.ddmlib

import com.android.ddmlib.FileListingService
import java.io.IOException

enum class DevicePathType { Directory, File, Missing, PermissionDenied }

data class DeviceFileEntry(
    val name: String,
    val absolutePath: String,
    val permissions: String,
    val size: String,
    val date: String,
    val time: String,
    val type: Int
) {
    val isDirectory: Boolean
        get() = type == FileListingService.TYPE_DIRECTORY || type == FileListingService.TYPE_DIRECTORY_LINK
}

data class DeviceFileMetadata(
    val mode: String,
    val size: Long,
    val owner: String,
    val group: String,
    val accessedAt: String,
    val modifiedAt: String,
    val changedAt: String,
    val inode: String,
    val links: String
)

internal fun parseFileMetadata(output: String): DeviceFileMetadata? {
    val fields = output.trimEnd().split('|')
    if (fields.size != 11) return null
    fun identity(name: String, id: String) = if (name.isBlank() || name == "UNKNOWN") id else "$name ($id)"
    return DeviceFileMetadata(
        mode = fields[0],
        size = fields[1].toLongOrNull() ?: return null,
        owner = identity(fields[4], fields[2]),
        group = identity(fields[5], fields[3]),
        accessedAt = fields[6].substringBefore('.'),
        modifiedAt = fields[7].substringBefore('.'),
        changedAt = fields[8].substringBefore('.'),
        inode = fields[9],
        links = fields[10]
    )
}

internal object DirectoryListing {
    // Emit all names, compact directory-link flags, and stat lines in bulk so Android mksh
    // (where printf is an external binary) does not fork per directory entry.
    private val readBatch = """
        printf '%s\0' "${'$'}#" "${'$'}@"
        flags=""
        for entry do
            if [ -L "${'$'}entry" ] && [ -d "${'$'}entry" ]; then
                flags="${'$'}{flags}d"
            else
                flags="${'$'}{flags}o"
            fi
        done
        printf '%s\0' "${'$'}flags"
        stat -c '%A %s %y' -- "${'$'}@" || exit ${'$'}?
        printf '\0'
    """.trimIndent()

    fun command(quotedDirectory: String): String =
        "cd $quotedDirectory && find . -mindepth 1 -maxdepth 1 ! -name '.*' " +
            "-exec sh -c ${quoteShellArgument(readBatch)} sh {} +"

    fun parse(parentPath: String, listing: String): List<DeviceFileEntry> {
        if (listing.isNotEmpty() && !listing.endsWith('\u0000')) invalidListing()
        val fields = listing.splitToSequence('\u0000').iterator()
        val entries = mutableListOf<DeviceFileEntry>()
        while (fields.hasNext()) {
            val batchSize = fields.next()
            if (batchSize.isEmpty() && !fields.hasNext()) break
            val size = batchSize.toIntOrNull() ?: invalidListing()
            if (size <= 0) invalidListing()
            val names = List(size) {
                val name = fields.nextOrInvalid().removePrefix("./")
                if (name.isEmpty() || name == "." || name == ".." || '/' in name) invalidListing()
                name
            }
            val flags = fields.nextOrInvalid()
            if (flags.length != size) invalidListing()
            val files = names.mapIndexed { index, name ->
                val directoryLink = when (flags[index]) {
                    'd' -> true
                    'o' -> false
                    else -> invalidListing()
                }
                name to directoryLink
            }
            val metadata = fields.nextOrInvalid().trimEnd('\r', '\n').lines()
            if (metadata.size != files.size) invalidListing()
            for ((index, file) in files.withIndex()) {
                val (name, directoryLink) = file
                val parts = metadata[index].split(' ', limit = 4)
                if (parts.size != 4 || parts[0].length != 10 || parts[1].toLongOrNull() == null) invalidListing()
                entries.add(
                    DeviceFileEntry(
                        name = name,
                        absolutePath = "${parentPath.trimEnd('/')}/$name",
                        permissions = parts[0],
                        size = parts[1],
                        date = parts[2],
                        time = parts[3].take(5),
                        type = fileType(parts[0].first(), directoryLink)
                    )
                )
            }
        }
        return entries.sortedBy { it.name }
    }

    private fun Iterator<String>.nextOrInvalid() = if (hasNext()) next() else invalidListing()

    private fun invalidListing(): Nothing = throw IOException("ADB returned an incomplete directory listing")

    private fun fileType(mode: Char, directoryLink: Boolean): Int = when (mode) {
        '-' -> FileListingService.TYPE_FILE
        'd' -> FileListingService.TYPE_DIRECTORY
        'l' -> if (directoryLink) FileListingService.TYPE_DIRECTORY_LINK else FileListingService.TYPE_LINK
        'b' -> FileListingService.TYPE_BLOCK
        'c' -> FileListingService.TYPE_CHARACTER
        'p' -> FileListingService.TYPE_FIFO
        's' -> FileListingService.TYPE_SOCKET
        else -> FileListingService.TYPE_OTHER
    }
}
