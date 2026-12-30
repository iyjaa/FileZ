package com.iydev.filez

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private fun isLink(file: File) = Files.isSymbolicLink(file.toPath())

// Never overwrite: name, name (1), name (2), ...
fun freeFile(dir: File, name: String): File {
    var file = File(dir, name)
    var n = 1
    val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || name == ".$it") "" else ".$it" }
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
    if (dir.canonicalPath == source.canonicalPath || dir.canonicalPath.startsWith(source.canonicalPath + "/")) {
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

fun zip(sources: List<File>, target: File) {
    try {
        ZipOutputStream(target.outputStream().buffered()).use { out ->
            fun add(file: File, path: String) {
                if (isLink(file)) error("Symbolic links are not supported: ${file.name}")
                if (file.isDirectory) {
                    out.putNextEntry(ZipEntry("$path/"))
                    out.closeEntry()
                    val children = file.listFiles() ?: error("Cannot read ${file.name}")
                    children.forEach { add(it, "$path/${it.name}") }
                } else {
                    out.putNextEntry(ZipEntry(path))
                    file.inputStream().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            sources.forEach { add(it, it.name) }
        }
    } catch (e: Exception) {
        target.delete()
        throw e
    }
}

// Extracts into a new folder next to the archive
fun unzip(archive: File): File {
    val parent = archive.parentFile ?: error("No parent folder")
    val target = freeFile(parent, archive.nameWithoutExtension.ifBlank { "extracted" })
    ZipFile(archive).use { zipFile ->
        if (!target.mkdir()) error("Cannot create ${target.name}")
        try {
            val root = target.canonicalPath + "/"
            for (entry in zipFile.entries()) {
                val out = File(target, entry.name)
                // Block entries such as ../../x that escape the target folder
                if (!out.canonicalPath.startsWith(root)) error("Unsafe path in archive: ${entry.name}")
                if (entry.isDirectory) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    zipFile.getInputStream(entry).use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                }
            }
        } catch (e: Exception) {
            delete(target)
            throw e
        }
    }
    return target
}
