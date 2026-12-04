package io.github.boulea7.openstereo.depth

import android.content.res.AssetManager
import org.json.JSONObject
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest

enum class NeuralModel(val id: String) {
    ZIPDEPTH("zipdepth-base-fp16"), MIDAS("midas-small-fp16"),
}

internal class DepthModelAsset(assets: AssetManager, model: NeuralModel) {
    private val spec = assets.open("model-manifest.json").bufferedReader().use { reader ->
        val models = JSONObject(reader.readText()).getJSONArray("models")
        (0 until models.length()).map(models::getJSONObject).single { it.getString("id") == model.id }
    }
    val label: String = spec.getString("label")
    val width = spec.getJSONArray("input").getInt(0)
    val height = spec.getJSONArray("input").getInt(1)
    val imagenet = spec.getString("normalization") == "imagenet"
    val outputShape = spec.getJSONArray("outputShape").let { output ->
        IntArray(output.length()) { index -> output.getInt(index) }
    }
    val defaultSeparation = spec.getDouble("defaultSeparationFraction").toFloat()

    fun verifiedMapping(assets: AssetManager): MappedByteBuffer =
        assets.openFd(spec.getString("asset")).use { fd ->
            check(fd.declaredLength == spec.getLong("bytes")) { "Unexpected model length" }
            fd.createInputStream().use { stream ->
                val bytes = stream.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                val digest = MessageDigest.getInstance("SHA-256").apply { update(bytes.duplicate()) }
                val hex = digest.digest().joinToString("") { "%02x".format(it) }
                check(hex == spec.getString("sha256")) { "Unexpected model checksum" }
                bytes
            }
        }
}
