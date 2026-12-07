package com.kura.sorter.storage

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

object FileMover {

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif")

    fun kuraRoot(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kura")

    fun trashDir(): File = File(kuraRoot(), ".Trash").apply { mkdirs() }

    fun ensureNoMedia(folder: File, enabled: Boolean) {
        if (!folder.exists()) folder.mkdirs()
        val nomedia = File(folder, ".nomedia")
        if (enabled && !nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        } else if (!enabled && nomedia.exists()) {
            runCatching { nomedia.delete() }
        }
    }

    fun uniqueTargetFile(destDir: File, fileName: String): File {
        if (!destDir.exists()) destDir.mkdirs()
        var candidate = File(destDir, fileName)
        if (!candidate.exists()) return candidate
        val dot = fileName.lastIndexOf('.')
        val stem = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(destDir, "${stem}_$i$ext")
            i++
        }
        return candidate
    }

    fun moveFile(src: File, destDir: File, context: Context? = null, targetName: String = src.name): File {
        if (!src.exists()) throw IOException("Source missing: ${src.absolutePath}")
        val dst = uniqueTargetFile(destDir, targetName)
        val srcPath = src.toPath()
        val dstPath = dst.toPath()
        val moved = runCatching {
            Files.move(srcPath, dstPath, StandardCopyOption.ATOMIC_MOVE)
            true
        }.getOrElse {
            runCatching {
                Files.move(srcPath, dstPath)
                true
            }.getOrDefault(false)
        }
        if (!moved) {
            src.copyTo(dst, overwrite = false)
            if (!src.delete()) {
                dst.delete()
                throw IOException("Failed deleting original after copy: ${src.absolutePath}")
            }
        }
        if (context != null) {
            scanMediaBatch(context, listOf(src.absolutePath, dst.absolutePath))
        }
        return dst
    }

    fun scanMediaBatch(context: Context, paths: Collection<String>) {
        if (paths.isEmpty()) return
        MediaScannerConnection.scanFile(context, paths.distinct().toTypedArray(), null, null)
    }

    fun collectImages(root: File, includeSubfolders: Boolean, kuraRootCanonical: String): List<File> {
        if (!root.exists() || !root.isDirectory) return emptyList()
        val results = mutableListOf<File>()
        val maxDepth = if (includeSubfolders) Int.MAX_VALUE else 1
        runCatching {
            Files.walkFileTree(
                root.toPath(),
                emptySet<FileVisitOption>(),
                maxDepth,
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                        val f = dir.toFile()
                        if (dir != root.toPath() && f.name.startsWith(".")) {
                            return FileVisitResult.SKIP_SUBTREE
                        }
                        if (runCatching { val p = f.canonicalPath; p == kuraRootCanonical || p.startsWith(kuraRootCanonical + java.io.File.separator) }.getOrDefault(false)) {
                            return FileVisitResult.SKIP_SUBTREE
                        }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFile(path: Path, attrs: BasicFileAttributes): FileVisitResult {
                        if (attrs.isRegularFile) {
                            val f = path.toFile()
                            if (isImageFile(f)) results.add(f)
                        }
                        return FileVisitResult.CONTINUE
                    }
                }
            )
        }
        return results
    }

    fun moveToTrash(src: File, context: Context? = null): File =
        moveFile(src, trashDir(), context)

    fun isImageFile(file: File): Boolean {
        if (!file.isFile || file.name.startsWith(".")) return false
        val ext = file.extension.lowercase()
        return ext in IMAGE_EXTENSIONS
    }
}
