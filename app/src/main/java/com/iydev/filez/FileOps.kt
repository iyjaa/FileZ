package com.iydev.filez

import com.github.junrar.Archive
import com.github.junrar.exception.UnsupportedRarV5Exception
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile

private fun isLink(file: File) = Files.isSymbolicLink(file.toPath())

// Never overwrite: name, name (1), name (2), ...
fun freeFile(dir: File, name: String): File {
    var file = File(dir, name)
    var n = 1
    val ext =
        name.substringAfterLast('.', "").let { if (it.isEmpty() || name == ".$it") "" else ".$it" }
    while (file.exists()) file = File(dir, "${name.removeSuffix(ext)} (${n++})$ext")
    return file
}

fun validName(name: String) = name.isNotBlank() && '/' !in name && name != "." && name != ".."

// Deletes a link itself, never the content it points to
fun delete(file: File) {
    if (file.isDirectory && !isLink(file)) file.listFiles()?.forEach { delete(it) }
    if (!file.delete()) error("Cannot delete ${file.name}")
}

private fun copyTree(source: File, target: File) {
    if (isLink(source)) error("Symbolic links are not supported: ${source.name}")
    if (source.isDirectory) {
        if (!target.mkdir()) error("Cannot create ${target.name}")
        val children = source.listFiles() ?: error("Cannot read ${source.name}")
        children.forEach { copyTree(it, File(target, it.name)) }
    } else {
        source.copyTo(target)
    }
}

fun paste(source: File, dir: File, move: Boolean) {
    if (!source.exists()) error("${source.name} no longer exists")
    if (move && source.parentFile == dir) return
    if (
        dir.canonicalPath == source.canonicalPath ||
            dir.canonicalPath.startsWith(source.canonicalPath + "/")
    ) {
        error("Cannot put a folder inside itself")
    }
    val target = freeFile(dir, source.name)
    if (move && source.renameTo(target)) return
    try {
        copyTree(source, target)
    } catch (e: Exception) {
        if (target.exists()) delete(target)
        throw e
    }
    // Only reached when the whole copy succeeded
    if (move) delete(source)
}

val ARCHIVE_TYPES = setOf("zip", "7z", "rar")

fun isArchive(file: File) = file.extension.lowercase() in ARCHIVE_TYPES

// Visits every file and folder with its path inside the archive
private fun walk(file: File, path: String, add: (File, String) -> Unit) {
    if (isLink(file)) error("Symbolic links are not supported: ${file.name}")
    add(file, path)
    if (file.isDirectory) {
        val children = file.listFiles() ?: error("Cannot read ${file.name}")
        children.forEach { walk(it, "$path/${it.name}", add) }
    }
}

// The format follows the target extension: .7z or .zip
fun compress(sources: List<File>, target: File) {
    try {
        if (target.extension.lowercase() == "7z") {
            SevenZOutputFile(target).use { out ->
                val buffer = ByteArray(64 * 1024)
                sources.forEach { source ->
                    walk(source, source.name) { file, path ->
                        out.putArchiveEntry(out.createArchiveEntry(file, path))
                        if (file.isFile) {
                            file.inputStream().use { input ->
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    out.write(buffer, 0, count)
                                }
                            }
                        }
                        out.closeArchiveEntry()
                    }
                }
            }
        } else {
            ZipOutputStream(target.outputStream().buffered()).use { out ->
                sources.forEach { source ->
                    walk(source, source.name) { file, path ->
                        out.putNextEntry(ZipEntry(if (file.isDirectory) "$path/" else path))
                        if (file.isFile) file.inputStream().use { it.copyTo(out) }
                        out.closeEntry()
                    }
                }
            }
        }
    } catch (e: Throwable) {
        target.delete()
        throw e
    }
}

// Creates one archive entry below the target folder
private fun writeEntry(
    target: File,
    name: String,
    isDir: Boolean,
    content: (OutputStream) -> Unit,
) {
    val out = File(target, name)
    // Block entries such as ../../x that escape the target folder
    if (!out.canonicalPath.startsWith(target.canonicalPath + "/"))
        error("Unsafe path in archive: $name")
    if (isDir) {
        out.mkdirs()
    } else {
        out.parentFile?.mkdirs()
        out.outputStream().use(content)
    }
}

private fun unzip(archive: File, target: File) {
    ZipFile(archive).use { zip ->
        for (entry in zip.entries()) {
            writeEntry(target, entry.name, entry.isDirectory) { out ->
                zip.getInputStream(entry).use { it.copyTo(out) }
            }
        }
    }
}

private fun un7z(archive: File, target: File) {
    SevenZFile.builder().setFile(archive).get().use { sevenZ ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val entry = sevenZ.nextEntry ?: break
            writeEntry(target, entry.name ?: archive.nameWithoutExtension, entry.isDirectory) { out
                ->
                while (true) {
                    val count = sevenZ.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                }
            }
        }
    }
}

private fun unrar(archive: File, target: File) {
    Archive(archive).use { rar ->
        for (header in rar.fileHeaders) {
            if (header.isEncrypted) error("Password protected archives are not supported")
            writeEntry(target, header.fileName.replace('\\', '/'), header.isDirectory) { out ->
                rar.extractFile(header, out)
            }
        }
    }
}

// Extracts into a new folder next to the archive
fun extract(archive: File): File {
    val parent = archive.parentFile ?: error("No parent folder")
    val target = freeFile(parent, archive.nameWithoutExtension.ifBlank { "extracted" })
    if (!target.mkdir()) error("Cannot create ${target.name}")
    try {
        when (archive.extension.lowercase()) {
            "7z" -> un7z(archive, target)
            "rar" -> unrar(archive, target)
            else -> unzip(archive, target)
        }
    } catch (e: UnsupportedRarV5Exception) {
        delete(target)
        error("RAR5 is not supported, only RAR4")
    } catch (e: Throwable) {
        delete(target)
        throw e
    }
    return target
}
