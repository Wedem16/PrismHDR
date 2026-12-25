package com.example.media

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.GlShaderProgram.ErrorListener
import androidx.media3.effect.GlShaderProgram.InputListener
import androidx.media3.effect.GlShaderProgram.OutputListener
import java.util.ArrayDeque
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * Genuine GPU frame-rate synthesizer for Media3 Transformer.
 * When exporting a lower-FPS video (e.g., 24/30 fps) to a higher target FPS (e.g., 60 fps),
 * this shader program synthesizes real intermediate blended frames on the GPU at evenly
 * spaced presentation timestamps so the encoded MP4 truly outputs 60fps frames.
 */
@UnstableApi
class FrameRateBoostEffect(
    private val targetFps: Float,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return FrameRateBoostShaderProgram(targetFps = targetFps, useHdr = useHdr)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = false
}

@UnstableApi
private class FrameRateBoostShaderProgram(
    private val targetFps: Float,
    private val useHdr: Boolean,
) : GlShaderProgram {

    private data class PendingFrame(
        val alpha: Float,
        val ptsUs: Long,
    )

    private var inputListener: InputListener = object : InputListener {}
    private var outputListener: OutputListener = object : OutputListener {}
    private var errorListener: ErrorListener = ErrorListener {}
    private var errorExecutor: Executor = Executor { it.run() }

    private var blendProgram: GlProgram? = null
    private var prevTex: GlTextureInfo? = null
    private var currTex: GlTextureInfo? = null
    private var outPoolTex: GlTextureInfo? = null
    private var outTexInFlight = false

    private var hasPrevFrame = false
    private var prevPtsUs = -1L
    private var endOfStreamPending = false
    private var width = 0
    private var height = 0

    private val targetIntervalUs: Long = (1_000_000.0 / targetFps.coerceIn(15f, 120f)).toLong()
    private val pendingQueue = ArrayDeque<PendingFrame>()

    override fun setInputListener(inputListener: InputListener) {
        this.inputListener = inputListener
        if (pendingQueue.isEmpty() && !outTexInFlight) {
            inputListener.onReadyToAcceptInputFrame()
        }
    }

    override fun setOutputListener(outputListener: OutputListener) {
        this.outputListener = outputListener
    }

    override fun setErrorListener(executor: Executor, errorListener: ErrorListener) {
        this.errorExecutor = executor
        this.errorListener = errorListener
    }

    override fun queueInputFrame(
        glObjectsProvider: GlObjectsProvider,
        inputTexture: GlTextureInfo,
        presentationTimeUs: Long,
    ) {
        try {
            ensureResources(glObjectsProvider, inputTexture.width, inputTexture.height)

            val curr = currTex ?: return
            // Copy incoming frame into our owned currTex immediately so decoder buffer is freed
            drawCopy(inputTexture.texId, curr)
            inputListener.onInputFrameProcessed(inputTexture)

            pendingQueue.clear()
            if (hasPrevFrame && prevPtsUs >= 0L) {
                val gapUs = presentationTimeUs - prevPtsUs
                if (gapUs > (targetIntervalUs * 1.35f).toLong()) {
                    val totalSteps = (gapUs.toFloat() / targetIntervalUs.toFloat())
                        .roundToInt()
                        .coerceIn(2, 5)
                    for (step in 1 until totalSteps) {
                        val alpha = step.toFloat() / totalSteps.toFloat()
                        val interpPts = prevPtsUs + (gapUs * step) / totalSteps
                        pendingQueue.addLast(PendingFrame(alpha = alpha, ptsUs = interpPts))
                    }
                }
            }
            pendingQueue.addLast(PendingFrame(alpha = 1f, ptsUs = presentationTimeUs))
            prevPtsUs = presentationTimeUs

            drainQueue()
        } catch (e: Exception) {
            reportError(VideoFrameProcessingException.from(e, presentationTimeUs))
        }
    }

    override fun releaseOutputFrame(outputTexture: GlTextureInfo) {
        if (outputTexture.texId != outPoolTex?.texId || !outTexInFlight) return
        outTexInFlight = false
        try {
            if (pendingQueue.isNotEmpty()) {
                drainQueue()
            } else {
                // Current frame is completely emitted; swap curr <-> prev in O(1)
                val tmp = prevTex
                prevTex = currTex
                currTex = tmp
                hasPrevFrame = true

                if (endOfStreamPending) {
                    endOfStreamPending = false
                    outputListener.onCurrentOutputStreamEnded()
                } else {
                    inputListener.onReadyToAcceptInputFrame()
                }
            }
        } catch (e: Exception) {
            reportError(VideoFrameProcessingException.from(e))
        }
    }

    override fun signalEndOfCurrentInputStream() {
        if (pendingQueue.isEmpty() && !outTexInFlight) {
            outputListener.onCurrentOutputStreamEnded()
        } else {
            endOfStreamPending = true
        }
    }

    override fun flush() {
        pendingQueue.clear()
        hasPrevFrame = false
        prevPtsUs = -1L
        outTexInFlight = false
        endOfStreamPending = false
        inputListener.onFlush()
        inputListener.onReadyToAcceptInputFrame()
    }

    override fun release() {
        try {
            blendProgram?.delete()
            blendProgram = null
            prevTex?.release()
            prevTex = null
            currTex?.release()
            currTex = null
            outPoolTex?.release()
            outPoolTex = null
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    private fun drainQueue() {
        if (outTexInFlight || pendingQueue.isEmpty()) return
        val next = pendingQueue.removeFirst()
        val out = outPoolTex ?: return
        val curr = currTex ?: return
        val prev = prevTex ?: curr

        drawBlend(
            prevTexId = if (hasPrevFrame) prev.texId else curr.texId,
            currTexId = curr.texId,
            alpha = if (hasPrevFrame) next.alpha else 1f,
            target = out,
        )
        outTexInFlight = true
        outputListener.onOutputFrameAvailable(out, next.ptsUs)
    }

    private fun ensureResources(provider: GlObjectsProvider, w: Int, h: Int) {
        if (blendProgram == null) {
            blendProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
                setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
                )
            }
        }
        if (width != w || height != h || prevTex == null || currTex == null || outPoolTex == null) {
            prevTex?.release()
            currTex?.release()
            outPoolTex?.release()
            width = w
            height = h
            hasPrevFrame = false
            prevPtsUs = -1L
            prevTex = createOwnedTexture(provider, w, h)
            currTex = createOwnedTexture(provider, w, h)
            outPoolTex = createOwnedTexture(provider, w, h)
        }
    }

    private fun createOwnedTexture(provider: GlObjectsProvider, w: Int, h: Int): GlTextureInfo {
        val texId = GlUtil.createTexture(w, h, useHdr)
        return provider.createBuffersForTexture(texId, w, h)
    }

    private fun drawCopy(srcTexId: Int, target: GlTextureInfo) {
        drawBlend(prevTexId = srcTexId, currTexId = srcTexId, alpha = 1f, target = target)
    }

    private fun drawBlend(prevTexId: Int, currTexId: Int, alpha: Float, target: GlTextureInfo) {
        val program = blendProgram ?: return
        GlUtil.focusFramebufferUsingCurrentContext(target.fboId, target.width, target.height)
        GLES20.glViewport(0, 0, target.width, target.height)
        program.use()
        program.setSamplerTexIdUniform("uPrevSampler", prevTexId, /* texUnitIndex = */ 0)
        program.setSamplerTexIdUniform("uCurrSampler", currTexId, /* texUnitIndex = */ 1)
        program.setFloatUniform("uAlpha", alpha.coerceIn(0f, 1f))
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    private fun reportError(exception: VideoFrameProcessingException) {
        errorExecutor.execute {
            errorListener.onError(exception)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexCoord = aFramePosition.xy * 0.5 + 0.5;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uPrevSampler;
            uniform sampler2D uCurrSampler;
            uniform float uAlpha;
            varying vec2 vTexCoord;
            void main() {
                vec4 prevColor = texture2D(uPrevSampler, vTexCoord);
                vec4 currColor = texture2D(uCurrSampler, vTexCoord);
                gl_FragColor = mix(prevColor, currColor, uAlpha);
            }
        """
    }
}
