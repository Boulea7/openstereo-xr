// OPENSTEREO-VENDOR: from pico-space-pro-kit examples/stereo-viewer @ 9e9a46cba8776debb04727265efb6d02314850a3 (MIT, Copyright (c) 2026 Boulea7); adapted for manifest-verified rectangular ZipDepth and MiDaS inputs.
package io.github.boulea7.openstereo.depth

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegate
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Run construction, inference and close on the same media worker, as required by the GPU delegate. */
class MonocularDepth(context: Context, model: NeuralModel = NeuralModel.MIDAS) : AutoCloseable {
    private enum class Engine(val label: String) {
        GPU("GPU delegate"), CPU_XNNPACK("CPU with XNNPACK enabled"), CPU("CPU reference")
    }

    private val owner = Thread.currentThread()
    private val asset = DepthModelAsset(context.assets, model)
    private val width = asset.width
    private val height = asset.height
    private val mappedModel = asset.verifiedMapping(context.assets)
    val modelLabel: String get() = asset.label
    val defaultSeparation: Float get() = asset.defaultSeparation
    private val sample = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(sample)
    private val destination = Rect(0, 0, width, height)
    private val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(width * height)
    private val input = directFloats(pixels.size * 3)
    private val output = directFloats(pixels.size)
    private val inputFloats = input.asFloatBuffer()
    private val outputFloats = output.asFloatBuffer()
    private val rawDepth = FloatArray(pixels.size)
    private val red = channelNormalization(0.485f, 0.229f)
    private val green = channelNormalization(0.456f, 0.224f)
    private val blue = channelNormalization(0.406f, 0.225f)
    private var gpu: GpuDelegate? = null
    private var closed = false
    private var engine = Engine.CPU
    private var interpreter: Interpreter? = openGpuOrNull() ?: openCpu()
    val backend: String get() = engine.label

    private fun openCpu(): Interpreter {
        // On arm64 Android emulators XNNPACK may dispatch RDSVL through virtualized SME flags.
        // A native SIGILL cannot be recovered in Kotlin. The reference kernels need no SME.
        if (android.os.Build.HARDWARE in setOf("ranchu", "goldfish")) return openReferenceCpu()
        return try {
            openInterpreter(null, useXnnpack = true).also { engine = Engine.CPU_XNNPACK }
        } catch (_: RuntimeException) {
            openReferenceCpu()
        } catch (_: LinkageError) {
            openReferenceCpu()
        }
    }

    private fun openReferenceCpu(): Interpreter = try {
        openInterpreter(null).also { engine = Engine.CPU }
    } catch (error: LinkageError) {
        throw IllegalStateException("LiteRT CPU runtime is unavailable.", error)
    }

    private fun openInterpreter(delegate: GpuDelegate?, useXnnpack: Boolean = false): Interpreter {
        val options = Interpreter.Options().setNumThreads(2).setUseXNNPACK(useXnnpack)
        if (delegate != null) options.addDelegate(delegate)
        val runner = Interpreter(mappedModel, options)
        try {
            runner.allocateTensors()
            val source = runner.getInputTensor(0)
            val result = runner.getOutputTensor(0)
            check(source.dataType() == DataType.FLOAT32 && source.shape().contentEquals(intArrayOf(1, height, width, 3)))
            check(result.dataType() == DataType.FLOAT32 && result.shape().contentEquals(asset.outputShape))
            return runner
        } catch (error: Exception) {
            runner.close()
            throw error
        }
    }

    private fun openGpuOrNull(): Interpreter? {
        var candidate: GpuDelegate? = null
        try {
            candidate = GpuDelegate()
            val runner = openInterpreter(candidate)
            gpu = candidate
            engine = Engine.GPU
            return runner
        } catch (error: RuntimeException) {
            candidate?.close()
        } catch (error: LinkageError) {
            candidate?.close()
        }
        return null
    }

    fun estimate(bitmap: Bitmap): FloatArray {
        check(owner === Thread.currentThread() && !closed) { "The depth worker is unavailable." }
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(bitmap, null, destination, filter)
        sample.getPixels(pixels, 0, width, 0, 0, width, height)
        inputFloats.clear()
        for (pixel in pixels) {
            inputFloats.put(red[(pixel ushr 16) and 255])
            inputFloats.put(green[(pixel ushr 8) and 255])
            inputFloats.put(blue[pixel and 255])
        }
        // Drivers may accept a delegate at creation and fail on the first real dispatch.
        while (true) {
            val runner = checkNotNull(interpreter) { "No depth backend is available." }
            input.rewind()
            output.rewind()
            try {
                runner.run(input, output)
                break
            } catch (error: RuntimeException) {
                val failed = engine
                if (failed == Engine.CPU) throw error
                releaseRunner()
                interpreter = if (failed == Engine.GPU) openCpu() else openReferenceCpu()
            }
        }
        outputFloats.rewind()
        outputFloats.get(rawDepth)
        return resampleInverseDepth(rawDepth, width, height, bitmap.width, bitmap.height)
    }

    override fun close() {
        if (closed) return
        check(owner === Thread.currentThread()) { "Close depth inference on its creating thread." }
        closed = true
        try {
            releaseRunner()
        } finally {
            sample.recycle()
        }
    }

    private fun releaseRunner() {
        val previous = interpreter
        val delegate = gpu
        interpreter = null
        gpu = null
        try {
            previous?.close()
        } finally {
            delegate?.close()
        }
    }

    private fun directFloats(count: Int): ByteBuffer =
        ByteBuffer.allocateDirect(count * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())

    private fun channelNormalization(mean: Float, deviation: Float) =
        FloatArray(256) { value -> if (asset.imagenet) (value / 255f - mean) / deviation else value / 255f }
}

/** Model values are relative inverse depth. A flat result has zero differential stereo parallax. */
internal fun resampleInverseDepth(
    source: FloatArray, width: Int, height: Int, outputWidth: Int, outputHeight: Int,
): FloatArray {
    require(width > 0 && height > 0 && source.size == width * height && outputWidth > 0 && outputHeight > 0)
    var minimum = Float.POSITIVE_INFINITY
    var maximum = Float.NEGATIVE_INFINITY
    for (value in source) {
        require(value.isFinite()) { "Invalid model output." }
        minimum = minOf(minimum, value)
        maximum = maxOf(maximum, value)
    }
    val result = FloatArray(outputWidth * outputHeight)
    val range = maximum - minimum
    if (range < 1e-6f) {
        result.fill(0.5f)
        return result
    }
    val xScale = width.toFloat() / outputWidth
    val yScale = height.toFloat() / outputHeight
    val xIndex = IntArray(outputWidth)
    val xWeights = FloatArray(outputWidth)
    for (x in 0 until outputWidth) {
        val mapped = ((x + 0.5f) * xScale - 0.5f).coerceIn(0f, (width - 1).toFloat())
        xIndex[x] = mapped.toInt()
        xWeights[x] = mapped - xIndex[x]
    }
    for (y in 0 until outputHeight) {
        val mapped = ((y + 0.5f) * yScale - 0.5f).coerceIn(0f, (height - 1).toFloat())
        val y0 = mapped.toInt()
        val y1 = minOf(y0 + 1, height - 1)
        val wy = mapped - y0
        for (x in 0 until outputWidth) {
            val x0 = xIndex[x]
            val x1 = minOf(x0 + 1, width - 1)
            val top = source[y0 * width + x0] + xWeights[x] * (source[y0 * width + x1] - source[y0 * width + x0])
            val bottom = source[y1 * width + x0] + xWeights[x] * (source[y1 * width + x1] - source[y1 * width + x0])
            result[y * outputWidth + x] = ((top + wy * (bottom - top) - minimum) / range).coerceIn(0f, 1f)
        }
    }
    return result
}
