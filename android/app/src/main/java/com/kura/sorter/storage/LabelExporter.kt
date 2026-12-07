package com.kura.sorter.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.kura.sorter.data.db.UserLabel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.roundToInt

@Serializable
data class ExportedLabelItem(
    val file_path: String,
    val source_folder: String,
    val predicted: String,
    val true_label: String,
    val created_at: Long,
    val training_copy_path: String? = null
)

object LabelExporter {

    private val json = Json { prettyPrint = true }

    fun exportsDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kura/exports").apply { mkdirs() }

    fun trainingDir(): File =
        File(exportsDir(), "training").apply {
            mkdirs()
            FileMover.ensureNoMedia(this, true)
        }

    fun modelsDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kura/models").apply { mkdirs() }

    fun sha1Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    fun sanitizeLabelDir(label: String): String =
        label.trim().lowercase().replace(Regex("[^a-z0-9._-]+"), "_").trim('_').ifEmpty { "unlabeled" }

    fun computeScaledDimensions(width: Int, height: Int, maxLongestSide: Int = 768): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return maxLongestSide to maxLongestSide
        val longest = maxOf(width, height)
        if (longest <= maxLongestSide) return width to height
        val scale = maxLongestSide.toFloat() / longest.toFloat()
        val outW = (width * scale).roundToInt().coerceAtLeast(1)
        val outH = (height * scale).roundToInt().coerceAtLeast(1)
        return outW to outH
    }

    fun trainingCopyFile(trainingRoot: File, label: String, pathKey: String): File =
        File(File(trainingRoot, sanitizeLabelDir(label)), "${sha1Hex(pathKey)}.jpg")

    fun saveTrainingCopy(sourceFile: File, label: String, pathKey: String, maxLongestSide: Int = 768): File? {
        if (!sourceFile.exists() || !sourceFile.isFile) return null
        return runCatching {
            val root = trainingDir()
            val outFile = trainingCopyFile(root, label, pathKey)
            outFile.parentFile?.mkdirs()
            val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(sourceFile)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (w, h) = computeScaledDimensions(info.size.width, info.size.height, maxLongestSide)
                decoder.setTargetSize(w, h)
            }
            try {
                outFile.outputStream().use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
            } finally {
                bmp.recycle()
            }
            outFile
        }.getOrNull()
    }

    fun serializeLabelsJson(
        labels: List<UserLabel>,
        trainingCopyPathFor: (UserLabel) -> String? = { null }
    ): String {
        val items = labels.map {
            ExportedLabelItem(
                file_path = it.filePath,
                source_folder = it.sourceFolder,
                predicted = it.predictedBucket,
                true_label = it.trueLabel,
                created_at = it.createdAt,
                training_copy_path = trainingCopyPathFor(it)
            )
        }
        return json.encodeToString(items)
    }

    fun exportTrainingPack(labels: List<UserLabel>): Pair<File, File> {
        val dir = exportsDir()
        val root = trainingDir()
        val jsonFile = File(dir, "labels_export.json")
        val jsonText = serializeLabelsJson(labels) { label ->
            val copy = trainingCopyFile(root, label.trueLabel, label.filePath)
            if (copy.exists()) copy.absolutePath else null
        }
        jsonFile.writeText(jsonText)

        val embFile = File(dir, "embeddings_export.bin")
        val withEmb = labels.filter { it.embeddingFp16 != null && it.embeddingFp16.isNotEmpty() }
        val dim = withEmb.firstOrNull()?.embeddingFp16?.size?.div(2) ?: 1152
        embFile.outputStream().use { out ->
            val hdr = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            hdr.put("KURA".toByteArray(Charsets.US_ASCII))
            hdr.putInt(1)
            hdr.putInt(withEmb.size)
            hdr.putInt(dim)
            out.write(hdr.array())
            for (item in withEmb) {
                val labelBytes = item.trueLabel.toByteArray(Charsets.UTF_8)
                val meta = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
                meta.putShort(labelBytes.size.toShort())
                out.write(meta.array())
                out.write(labelBytes)
                out.write(item.embeddingFp16!!)
            }
        }
        return jsonFile to embFile
    }

    fun importModelFile(context: Context, uri: Uri): String {
        val name = resolveFileName(context, uri) ?: "imported_${System.currentTimeMillis()}.onnx"
        val destName = when {
            name.endsWith(".json", ignoreCase = true) -> "model_manifest.json"
            name.contains("vision", ignoreCase = true) -> "vision_model.onnx"
            name.contains("head", ignoreCase = true) -> "sorter_head.onnx"
            name.endsWith(".bin", ignoreCase = true) -> "knn_seeds.bin"
            else -> name
        }
        val dest = File(modelsDir(), destName)
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Cannot read selected file")
        return dest.name
    }

    private fun resolveFileName(context: Context, uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
