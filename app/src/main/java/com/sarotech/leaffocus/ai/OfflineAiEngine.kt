package com.sarotech.leaffocus.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.nnapi.NnApiDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.hypot

data class PortraitDepthBundle(
    val depthBitmap: Bitmap,
    val hairAlphaBitmap: Bitmap,
    val width: Int,
    val height: Int
)

class OfflineAiEngine(private val context: Context) {

    private var depthInterpreter: Interpreter? = null
    private var mattingInterpreter: Interpreter? = null

    init {
        val options = Interpreter.Options().apply {
            setNumThreads(Runtime.getRuntime().availableProcessors().coerceAtMost(8))
            val compat = CompatibilityList()
            if (compat.isDelegateSupportedOnThisDevice) {
                addDelegate(GpuDelegate(compat.bestOptionsForThisDevice))
            } else {
                addDelegate(NnApiDelegate())
            }
        }
        depthInterpreter = tryLoadInterpreter("models/depth_anything_v2_base_fp16.tflite", options)
        mattingInterpreter = tryLoadInterpreter("models/modnet_photographic_portrait.tflite", options)
    }

    private fun tryLoadInterpreter(assetPath: String, options: Interpreter.Options): Interpreter? {
        return try {
            val fd = context.assets.openFd(assetPath)
            val channel = FileInputStream(fd.fileDescriptor).channel
            val buffer: MappedByteBuffer = channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            Interpreter(buffer, options)
        } catch (_: Exception) {
            null
        }
    }

    fun analyzePortrait(source: Bitmap): PortraitDepthBundle {
        val targetW = 512
        val targetH = (source.height.toFloat() / source.width.toFloat() * targetW).toInt().coerceIn(256, 768)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)

        val rgbPixels = IntArray(targetW * targetH)
        scaled.getPixels(rgbPixels, 0, targetW, 0, 0, targetW, targetH)

        val rawDepth = runDepthOrFallback(scaled, targetW, targetH)
        val rawAlpha = runMattingOrFallback(scaled, targetW, targetH)

        val refinedDepth = NativeEdgeRefiner.fuseDepthWithHairMatte(
            depthArray = rawDepth,
            hairAlphaArray = rawAlpha,
            rgbPixels = rgbPixels,
            width = targetW,
            height = targetH
        )

        return PortraitDepthBundle(
            depthBitmap = floatArrayToGrayBitmap(refinedDepth, targetW, targetH),
            hairAlphaBitmap = floatArrayToGrayBitmap(rawAlpha, targetW, targetH),
            width = targetW,
            height = targetH
        )
    }

    private fun runDepthOrFallback(bitmap: Bitmap, w: Int, h: Int): FloatArray {
        val interpreter = depthInterpreter
        if (interpreter != null) {
            return runGenericSingleChannelModel(interpreter, bitmap, w, h)
        }
        // Built-in center-weighted optical depth fallback when .tflite weights are not yet bundled
        val out = FloatArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.45f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dx = (x - cx) / (w * 0.42f)
                val dy = (y - cy) / (h * 0.48f)
                val d = exp(-(dx * dx + dy * dy) * 1.15f)
                out[y * w + x] = d.coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun runMattingOrFallback(bitmap: Bitmap, w: Int, h: Int): FloatArray {
        val interpreter = mattingInterpreter
        if (interpreter != null) {
            return runGenericSingleChannelModel(interpreter, bitmap, w, h)
        }
        val out = FloatArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.45f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val r = hypot((x - cx) / (w * 0.34f), (y - cy) / (h * 0.42f))
                out[y * w + x] = (1f - ((r - 0.65f) / 0.35f)).coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun runGenericSingleChannelModel(
        interpreter: Interpreter,
        bitmap: Bitmap,
        outW: Int,
        outH: Int
    ): FloatArray {
        val inputShape = interpreter.getInputTensor(0).shape() // [1, H, W, 3]
        val inH = inputShape[1]
        val inW = inputShape[2]
        val resized = Bitmap.createScaledBitmap(bitmap, inW, inH, true)
        val inputBuf = ByteBuffer.allocateDirect(4 * inW * inH * 3).order(ByteOrder.nativeOrder())
        val pixels = IntArray(inW * inH)
        resized.getPixels(pixels, 0, inW, 0, 0, inW, inH)
        for (p in pixels) {
            inputBuf.putFloat(((p shr 16) and 0xFF) / 255f)
            inputBuf.putFloat(((p shr 8) and 0xFF) / 255f)
            inputBuf.putFloat((p and 0xFF) / 255f)
        }
        inputBuf.rewind()

        val outputShape = interpreter.getOutputTensor(0).shape()
        val oH = outputShape[1]
        val oW = outputShape[2]
        val outputBuf = ByteBuffer.allocateDirect(4 * oW * oH).order(ByteOrder.nativeOrder())
        interpreter.run(inputBuf, outputBuf)
        outputBuf.rewind()

        val raw = FloatArray(oW * oH)
        var minV = Float.MAX_VALUE
        var maxV = -Float.MAX_VALUE
        for (i in raw.indices) {
            val v = outputBuf.float
            raw[i] = v
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        val range = (maxV - minV).coerceAtLeast(1e-5f)
        val result = FloatArray(outW * outH)
        for (y in 0 until outH) {
            val sy = (y * oH) / outH
            for (x in 0 until outW) {
                val sx = (x * oW) / outW
                result[y * outW + x] = ((raw[sy * oW + sx] - minV) / range).coerceIn(0f, 1f)
            }
        }
        return result
    }

    private fun floatArrayToGrayBitmap(data: FloatArray, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        for (i in data.indices) {
            val v = (data[i].coerceIn(0f, 1f) * 255f).toInt()
            pixels[i] = Color.rgb(v, v, v)
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp
    }

    fun close() {
        depthInterpreter?.close()
        mattingInterpreter?.close()
    }
}
