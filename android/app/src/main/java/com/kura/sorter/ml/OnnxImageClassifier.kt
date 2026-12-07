package com.kura.sorter.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.TensorInfo
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.os.Environment
import android.system.Os
import android.util.Log
import com.kura.sorter.data.db.UserLabel
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

data class ClassificationResult(
    val decision: RoutingDecision,
    val embeddingFp16: ByteArray,
    val width: Int,
    val height: Int
)

data class PreprocessedImage(
    val file: File,
    val origW: Int,
    val origH: Int,
    val tensorInput: FloatArray,
    val decodeMs: Long
)

/**
 * Hot-swappable on-demand ONNX Runtime Mobile classifier.
 * Checks /sdcard/Pictures/Kura/models/ first so users can swap models from Drive without rebuilding.
 */
class OnnxImageClassifier(private val context: Context) : Closeable {

    private var env: OrtEnvironment? = null
    private var visionSession: OrtSession? = null
    private var headSession: OrtSession? = null
    private var embeddingOutput: String? = null
    var manifest: ModelManifest = ModelManifest.default()
        private set
    var activeBackend: String = "CPU (XNNPACK)"
        private set

    fun modelsDir(): File {
        val pics = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        return File(pics, "Kura/models").apply { mkdirs() }
    }

    fun isVisionModelReady(): Boolean {
        val m = loadManifestOnly()
        val dir = modelsDir()
        val f1 = File(dir, m.visionModel)
        val f2 = File(context.getExternalFilesDir(null), "models/${m.visionModel}")
        return (f1.exists() && f1.length() > 1_000_000L) || (f2.exists() && f2.length() > 1_000_000L)
    }

    fun isHeadModelReady(): Boolean {
        val m = loadManifestOnly()
        val dir = modelsDir()
        if (File(dir, m.headModel).exists()) return true
        return runCatching { context.assets.open("sorter_head.onnx").use { true } }.getOrDefault(false)
    }

    fun loadManifestOnly(): ModelManifest {
        val f = File(modelsDir(), "model_manifest.json")
        if (f.exists()) {
            runCatching { return ModelManifest.parse(f.readText()) }
        }
        return ModelManifest.default()
    }

    fun open(backendOverride: String? = null) {
        val t0 = System.currentTimeMillis()
        manifest = loadManifestOnly()
        val nativeDir = context.applicationInfo.nativeLibraryDir
        runCatching {
            Os.setenv(
                "ADSP_LIBRARY_PATH",
                "$nativeDir;/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/system/vendor/lib/rfsa/adsp;/dsp",
                true
            )
        }
        val e = OrtEnvironment.getEnvironment()
        env = e
        val visionFile = resolveModelFile(manifest.visionModel)
            ?: error("Missing ${manifest.visionModel} in ${modelsDir().absolutePath}")

        val mode = (backendOverride ?: manifest.backend).lowercase()
        val session = when (mode) {
            "htp" -> openHtpOrCpu(e, visionFile)
            "gpu" -> openGpuOrCpu(e, visionFile)
            else -> openCpu(e, visionFile)
        }
        visionSession = session
        embeddingOutput = session.outputInfo.entries
            .firstOrNull { (it.value.info as? TensorInfo)?.shape?.size == 2 }?.key
            ?: session.outputNames.last()

        val headFile = resolveModelFile(manifest.headModel)
        headSession = if (headFile != null) {
            e.createSession(headFile.absolutePath, OrtSession.SessionOptions())
        } else {
            val bytes = context.assets.open("sorter_head.onnx").use { it.readBytes() }
            e.createSession(bytes, OrtSession.SessionOptions())
        }
        Log.i("KuraML", "Opened sessions on [$activeBackend] in ${System.currentTimeMillis() - t0}ms")
    }

    fun modelSignature(): String {
        val m = loadManifestOnly()
        val apk = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val files = buildList {
            add(m.visionModel)
            if (m.backend.equals("htp", ignoreCase = true)) add(m.htpContextModel)
            add(m.headModel)
            add(m.knnSeeds)
        }
        return files.joinToString("|", prefix = "${m.backend.lowercase()}|") { name ->
            resolveModelFile(name)?.let { "$name:${it.length()}:${it.lastModified()}" } ?: "$name:apk:$apk"
        }
    }

    private fun cpuSessionOptions(): OrtSession.SessionOptions = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(6)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
    }

    private fun openCpu(e: OrtEnvironment, visionFile: File): OrtSession {
        activeBackend = "CPU"
        return e.createSession(visionFile.absolutePath, cpuSessionOptions())
    }

    private fun openHtpOrCpu(e: OrtEnvironment, visionFile: File): OrtSession {
        val ctxFile = resolveModelFile(manifest.htpContextModel)
        if (ctxFile == null) {
            Log.w("KuraML", "No precompiled HTP context ${manifest.htpContextModel}; using CPU")
            return openCpu(e, visionFile)
        }
        val htpRes = runCatching {
            val opts = cpuSessionOptions().apply {
                addQnn(
                    mapOf(
                        "backend_path" to "libQnnHtp.so",
                        "htp_performance_mode" to "sustained_high_performance"
                    )
                )
            }
            e.createSession(ctxFile.absolutePath, opts)
        }
        if (htpRes.isSuccess) {
            activeBackend = "Hexagon NPU (QNN)"
            return htpRes.getOrThrow()
        }
        Log.w("KuraML", "HTP context open failed (${htpRes.exceptionOrNull()?.message}); using CPU")
        return openCpu(e, visionFile)
    }

    private fun openGpuOrCpu(e: OrtEnvironment, visionFile: File): OrtSession {
        val gpuRes = runCatching {
            val opts = cpuSessionOptions().apply {
                addQnn(mapOf("backend_path" to "libQnnGpu.so"))
            }
            e.createSession(visionFile.absolutePath, opts)
        }
        if (gpuRes.isSuccess) {
            activeBackend = "Adreno GPU (QNN)"
            return gpuRes.getOrThrow()
        }
        Log.w("KuraML", "GPU session open failed (${gpuRes.exceptionOrNull()?.message}); using CPU")
        return openCpu(e, visionFile)
    }

    private fun resolveModelFile(name: String): File? {
        val ext = File(modelsDir(), name)
        if (ext.exists() && ext.length() > 0) return ext
        val appExt = File(context.getExternalFilesDir(null), "models/$name")
        if (appExt.exists() && appExt.length() > 0) return appExt
        return null
    }

    fun loadSeeds(userLabels: List<UserLabel>): List<KnnSeed> {
        val seeds = mutableListOf<KnnSeed>()
        val seedFile = resolveModelFile(manifest.knnSeeds)
        if (seedFile != null) {
            seedFile.inputStream().use { seeds.addAll(KnnMemory.parseSeedsBinary(it, manifest.classes)) }
        } else {
            runCatching {
                context.assets.open("knn_seeds.bin").use { seeds.addAll(KnnMemory.parseSeedsBinary(it, manifest.classes)) }
            }
        }
        for (ul in userLabels) {
            val blob = ul.embeddingFp16 ?: continue
            if (blob.size == manifest.embeddingDim * 2) {
                seeds.add(KnnSeed(ul.trueLabel, KnnMemory.decodeFp16(blob, manifest.embeddingDim)))
            }
        }
        return seeds
    }

    fun preprocess(file: File): PreprocessedImage {
        val t0 = System.currentTimeMillis()
        val (origW, origH, tensorInput) = decodeAndNormalize(file, manifest.imageSize)
        return PreprocessedImage(file, origW, origH, tensorInput, System.currentTimeMillis() - t0)
    }

    fun classify(
        file: File,
        seeds: List<KnnSeed>,
        confThreshold: Float,
        marginThreshold: Float,
        ecchiGuardThreshold: Float
    ): ClassificationResult = classifyPreprocessed(
        preprocess(file),
        seeds,
        confThreshold,
        marginThreshold,
        ecchiGuardThreshold
    )

    fun classifyPreprocessed(
        pre: PreprocessedImage,
        seeds: List<KnnSeed>,
        confThreshold: Float,
        marginThreshold: Float,
        ecchiGuardThreshold: Float
    ): ClassificationResult {
        val e = env ?: error("Classifier not opened")
        val vSess = visionSession ?: error("Vision session not open")
        val hSess = headSession ?: error("Head session not open")

        val file = pre.file
        val origW = pre.origW
        val origH = pre.origH
        val tInf0 = System.currentTimeMillis()
        val inputName = vSess.inputNames.first()
        val outName = embeddingOutput ?: error("Vision session not open")
        val embedding = OnnxTensor.createTensor(e, FloatBuffer.wrap(pre.tensorInput), longArrayOf(1, 3, manifest.imageSize.toLong(), manifest.imageSize.toLong())).use { inTensor ->
            vSess.run(mapOf(inputName to inTensor)).use { res ->
                @Suppress("UNCHECKED_CAST")
                val raw = (res.get(outName).get().value as Array<FloatArray>)[0]
                KnnMemory.normalizeL2(raw)
            }
        }
        val tInf = System.currentTimeMillis()
        Log.i("KuraML", "${file.name}: decode=${pre.decodeMs}ms, vision=${tInf - tInf0}ms [$activeBackend]")

        val headInDim = if (manifest.appendAspectAndRes) manifest.embeddingDim + 2 else manifest.embeddingDim
        val headVec = FloatArray(headInDim)
        embedding.copyInto(headVec, endIndex = min(embedding.size, manifest.embeddingDim))
        if (manifest.appendAspectAndRes) {
            val aspect = (origW.toFloat() / max(1, origH).toFloat()).coerceIn(0.2f, 4.0f) / 4.0f
            val resLog = min(1.0f, (ln(max(256, max(origW, origH)).toDouble()) / ln(2.0) / 14.0).toFloat())
            headVec[manifest.embeddingDim] = aspect
            headVec[manifest.embeddingDim + 1] = resLog
        }

        val headInName = hSess.inputNames.first()
        val headProbs = OnnxTensor.createTensor(e, FloatBuffer.wrap(headVec), longArrayOf(1, headInDim.toLong())).use { hTensor ->
            hSess.run(mapOf(headInName to hTensor)).use { hRes ->
                (hRes[0].value as Array<FloatArray>)[0]
            }
        }

        val (allClasses, blendedProbs) = KnnMemory.blend(
            headProbs = headProbs,
            headClasses = manifest.classes,
            queryEmbedding = embedding,
            seeds = seeds
        )
        val decision = AmbiguityGate.route(
            probs = blendedProbs,
            classes = allClasses,
            reviewClasses = manifest.reviewClasses.toSet(),
            guardClass = manifest.guardClass,
            guardThreshold = ecchiGuardThreshold,
            confThreshold = confThreshold,
            marginThreshold = marginThreshold
        )
        return ClassificationResult(
            decision = decision,
            embeddingFp16 = KnnMemory.encodeFp16(embedding),
            width = origW,
            height = origH
        )
    }

    private fun decodeAndNormalize(file: File, targetSize: Int): Triple<Int, Int, FloatArray> {
        var origW = targetSize
        var origH = targetSize
        val source = ImageDecoder.createSource(file)
        val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            origW = max(1, info.size.width)
            origH = max(1, info.size.height)
            decoder.setTargetSize(targetSize, targetSize)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }

        val pixels = IntArray(targetSize * targetSize)
        bmp.getPixels(pixels, 0, targetSize, 0, 0, targetSize, targetSize)
        bmp.recycle()

        val plane = targetSize * targetSize
        val out = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val px = pixels[i]
            val r = ((px ushr 16) and 0xFF) / 127.5f - 1.0f
            val g = ((px ushr 8) and 0xFF) / 127.5f - 1.0f
            val b = (px and 0xFF) / 127.5f - 1.0f
            out[i] = r
            out[plane + i] = g
            out[2 * plane + i] = b
        }
        return Triple(origW, origH, out)
    }

    override fun close() {
        runCatching { visionSession?.close() }
        runCatching { headSession?.close() }
        visionSession = null
        headSession = null
    }
}
