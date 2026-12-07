package com.kura.sorter.ml

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ModelManifest(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    val name: String = "SigLIP2-SO400M Custom Head",
    @SerialName("vision_model") val visionModel: String = "vision_model.onnx",
    @SerialName("head_model") val headModel: String = "sorter_head.onnx",
    @SerialName("knn_seeds") val knnSeeds: String = "knn_seeds.bin",
    @SerialName("image_size") val imageSize: Int = 384,
    @SerialName("embedding_dim") val embeddingDim: Int = 1152,
    @SerialName("append_aspect_and_res") val appendAspectAndRes: Boolean = true,
    val classes: List<String> = listOf("wallpapers", "artworks", "ecchi", "memes", "others"),
    @SerialName("review_classes") val reviewClasses: List<String> = listOf("memes", "others"),
    @SerialName("default_conf_threshold") val defaultConfThreshold: Float = 0.45f,
    @SerialName("default_margin_threshold") val defaultMarginThreshold: Float = 0.10f,
    @SerialName("guard_class") val guardClass: String = "ecchi",
    @SerialName("guard_threshold") val guardThreshold: Float = 0.22f,
    @SerialName("htp_context_model") val htpContextModel: String = "vision_model_htp.onnx",
    val backend: String = "htp"
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

        fun parse(raw: String): ModelManifest = json.decodeFromString(serializer(), raw)
        fun default(): ModelManifest = ModelManifest()
    }
}
