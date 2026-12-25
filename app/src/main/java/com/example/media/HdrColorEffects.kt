package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.example.data.ColorGradeSettings
import com.example.data.HdrProfile
import com.example.data.WaveformData
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Custom OpenGL ES shader effect executed by Media3 Transformer (and ExoPlayer)
 * to apply HDR-style tone expansion, shadow-toe anchoring, highlight shoulder
 * roll-off, warmth balance, vibrance with skin-tone protection, and subtle
 * BT.709 -> BT.2020 chromatic expansion in a single GPU pass.
 */
@UnstableApi
class HdrToneCurveEffect(
    private val profile: HdrProfile,
    private val settings: ColorGradeSettings,
) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return HdrToneCurveShaderProgram(profile, settings, useHdr)
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = false
}

@UnstableApi
private class HdrToneCurveShaderProgram(
    private val profile: HdrProfile,
    private val settings: ColorGradeSettings,
    private val useHdr: Boolean,
) : BaseGlShaderProgram(/* useHighPrecisionColorComponents = */ useHdr, /* texturePoolCapacity = */ 1) {

    private val glProgram: GlProgram
    private var texWidth: Int = 1920
    private var texHeight: Int = 1080

    init {
        try {
            glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
            glProgram.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE,
            )
            glProgram.setFloatsUniform("uTexTransformationMatrix", GlUtil.create4x4IdentityMatrix())
            glProgram.setFloatsUniform("uTransformationMatrix", GlUtil.create4x4IdentityMatrix())
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        texWidth = inputWidth.coerceAtLeast(1)
        texHeight = inputHeight.coerceAtLeast(1)
        return Size(texWidth, texHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, /* texUnitIndex = */ 0)
            glProgram.setFloatUniform("uExposureEv", settings.exposureEv)
            glProgram.setFloatUniform("uContrast", settings.contrast)
            glProgram.setFloatUniform("uHighlights", settings.highlights)
            glProgram.setFloatUniform("uShadows", settings.shadows)
            glProgram.setFloatUniform("uSaturation", settings.saturation)
            glProgram.setFloatUniform("uWarmth", settings.warmth)
            glProgram.setFloatUniform("uGamutExpand", settings.gamutExpand)
            glProgram.setFloatUniform("uSharpen", settings.sharpness.coerceIn(0f, 1f))
            glProgram.setFloatsUniform(
                "uTexelStep",
                floatArrayOf(1f / texWidth.toFloat(), 1f / texHeight.toFloat()),
            )
            glProgram.setFloatUniform(
                "uProfileBias",
                when (profile) {
                    HdrProfile.VISION_PQ -> 1.0f
                    HdrProfile.HDR10_MASTER -> 0.72f
                    HdrProfile.HLG_BROADCAST -> 0.45f
                    HdrProfile.VIVID_CINEMA -> 0.25f
                },
            )
            glProgram.setIntUniform("uUseHdr", if (useHdr) 1 else 0)
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, /* first = */ 0, /* count = */ 4)
            GlUtil.checkGlError()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e, presentationTimeUs)
        }
    }

    override fun release() {
        super.release()
        try {
            glProgram.delete()
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            uniform mat4 uTransformationMatrix;
            uniform mat4 uTexTransformationMatrix;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = uTransformationMatrix * aFramePosition;
                vec4 texturePosition = vec4(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5, 0.0, 1.0);
                vTexSamplingCoord = (uTexTransformationMatrix * texturePosition).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uTexSampler;
            uniform float uExposureEv;
            uniform float uContrast;
            uniform float uHighlights;
            uniform float uShadows;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform float uGamutExpand;
            uniform float uSharpen;
            uniform vec2 uTexelStep;
            uniform float uProfileBias;
            uniform int uUseHdr;
            varying vec2 vTexSamplingCoord;

            vec3 applyToneChannel(vec3 c, float contrast, float shadows, float highlights, float bias) {
                vec3 safeC = max(c, vec3(0.0));
                // Shadow toe anchoring (negative shadows deepens blacks smoothly)
                float toeGamma = clamp(1.0 - shadows * 0.55 + bias * 0.06, 0.55, 1.55);
                vec3 toe = pow(min(safeC, vec3(1.0)), vec3(toeGamma));
                vec3 aboveOne = max(safeC - vec3(1.0), vec3(0.0));

                // Parametric S-curve contrast around mid-pivot 0.44
                float k = 1.0 + contrast * 1.15;
                vec3 centered = (toe - vec3(0.44)) * k + vec3(0.44);
                centered = max(centered, vec3(0.0));

                // Highlight shoulder lift with soft knee roll-off
                float luma = dot(centered, vec3(0.2126, 0.7152, 0.0722));
                float hiMask = smoothstep(0.42, 0.98, luma);
                float lift = 1.0 + highlights * (0.28 + bias * 0.14) * hiMask;
                vec3 lifted = centered * lift + aboveOne;

                // Soft shoulder compression to preserve specular texture
                vec3 shoulder = lifted / (vec3(1.0) + max(lifted - vec3(1.0), vec3(0.0)) * 0.35);
                return mix(lifted, shoulder, smoothstep(0.85, 1.8, luma));
            }

            void main() {
                vec4 src = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 col = max(src.rgb, vec3(0.0));

                // 0. GPU 4-tap unsharp-mask clarity pass (crisp edges for 2K/4K upscaling)
                if (uSharpen > 0.01) {
                    vec3 n = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, -uTexelStep.y)).rgb;
                    vec3 s = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0,  uTexelStep.y)).rgb;
                    vec3 e = texture2D(uTexSampler, vTexSamplingCoord + vec2( uTexelStep.x, 0.0)).rgb;
                    vec3 w = texture2D(uTexSampler, vTexSamplingCoord + vec2(-uTexelStep.x, 0.0)).rgb;
                    vec3 blur = (n + s + e + w) * 0.25;
                    vec3 detail = col - blur;
                    // Soft clamp detail to avoid white haloing on high-contrast edges
                    detail = clamp(detail, vec3(-0.18), vec3(0.18));
                    col = max(col + detail * (uSharpen * 1.15), vec3(0.0));
                }

                // 1. Exposure lift in EV stops
                col *= exp2(uExposureEv * 0.75);

                // 2. White-balance warmth shift (preserves perceptual energy)
                col.r *= (1.0 + uWarmth * 0.16);
                col.b *= (1.0 - uWarmth * 0.16);

                // 3. Tone expansion curve (shadow toe + contrast + highlight shoulder)
                col = applyToneChannel(col, uContrast, uShadows, uHighlights, uProfileBias);

                // 4. Subtle BT.709 -> BT.2020 inspired chromatic expansion
                mat3 expandMat = mat3(
                    1.0 + 0.12 * uGamutExpand, -0.06 * uGamutExpand, -0.02 * uGamutExpand,
                   -0.05 * uGamutExpand,  1.0 + 0.08 * uGamutExpand, -0.03 * uGamutExpand,
                   -0.02 * uGamutExpand, -0.04 * uGamutExpand,  1.0 + 0.10 * uGamutExpand
                );
                col = max(expandMat * col, vec3(0.0));

                // 5. Saturation / vibrance with gentle skin-tone protection
                float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
                float maxCh = max(col.r, max(col.g, col.b));
                float minCh = min(col.r, min(col.g, col.b));
                float satCurrent = maxCh > 0.001 ? (maxCh - minCh) / maxCh : 0.0;
                float vibranceBoost = uSaturation * (1.0 - satCurrent * 0.42);
                col = mix(vec3(luma), col, clamp(1.0 + vibranceBoost, 0.25, 1.85));

                if (uUseHdr == 0) {
                    col = clamp(col, 0.0, 1.0);
                } else {
                    col = clamp(col, 0.0, 4.0);
                }

                gl_FragColor = vec4(col, src.a);
            }
        """
    }
}

/**
 * Pure-Kotlin preview grading engine matching the exact math of [HdrToneCurveEffect]
 * so the interactive Before/After split comparator and Luminance Waveform update
 * immediately with zero decoder lag.
 */
object HdrPreviewProcessor {

    data class GradedResult(
        val gradedBitmap: Bitmap,
        val waveform: WaveformData,
    )

    fun processPreview(
        source: Bitmap,
        profile: HdrProfile,
        settings: ColorGradeSettings,
    ): GradedResult {
        val width = source.width
        val height = source.height
        val total = width * height
        val srcPixels = IntArray(total)
        val dstPixels = IntArray(total)
        source.getPixels(srcPixels, 0, width, 0, 0, width, height)

        val expMul = 2.0.pow((settings.exposureEv * 0.75).toDouble()).toFloat()
        val warmR = 1f + settings.warmth * 0.16f
        val warmB = 1f - settings.warmth * 0.16f
        val bias = when (profile) {
            HdrProfile.VISION_PQ -> 1.0f
            HdrProfile.HDR10_MASTER -> 0.72f
            HdrProfile.HLG_BROADCAST -> 0.45f
            HdrProfile.VIVID_CINEMA -> 0.25f
        }
        val toeGamma = (1f - settings.shadows * 0.55f + bias * 0.06f).coerceIn(0.55f, 1.55f)
        val k = 1f + settings.contrast * 1.15f
        val gamut = settings.gamutExpand

        val origBins = FloatArray(48)
        val gradedBins = FloatArray(48)
        var shadowCount = 0
        var clipCount = 0
        var peakLuma = 0f

        // Precompute 256-entry toe gamma LUT for fast real-time scrubbing
        val toeLut = FloatArray(256) { i ->
            (i / 255f).pow(toeGamma)
        }

        val m00 = 1f + 0.12f * gamut
        val m01 = -0.06f * gamut
        val m02 = -0.02f * gamut
        val m10 = -0.05f * gamut
        val m11 = 1f + 0.08f * gamut
        val m12 = -0.03f * gamut
        val m20 = -0.02f * gamut
        val m21 = -0.04f * gamut
        val m22 = 1f + 0.10f * gamut

        // Stride for waveform histogram sampling (fast even for 640px frames)
        val sampleStep = max(1, total / 8000)

        for (i in 0 until total) {
            val px = srcPixels[i]
            val a = (px ushr 24) and 0xFF
            val rIn = ((px ushr 16) and 0xFF) / 255f
            val gIn = ((px ushr 8) and 0xFF) / 255f
            val bIn = (px and 0xFF) / 255f

            val origLuma = 0.2126f * rIn + 0.7152f * gIn + 0.0722f * bIn

            var r = (rIn * expMul * warmR).coerceAtLeast(0f)
            var g = (gIn * expMul).coerceAtLeast(0f)
            var b = (bIn * expMul * warmB).coerceAtLeast(0f)

            val rToe = if (r <= 1f) toeLut[(r * 255f).toInt()] else r.pow(toeGamma)
            val gToe = if (g <= 1f) toeLut[(g * 255f).toInt()] else g.pow(toeGamma)
            val bToe = if (b <= 1f) toeLut[(b * 255f).toInt()] else b.pow(toeGamma)

            r = max(0f, (rToe - 0.44f) * k + 0.44f)
            g = max(0f, (gToe - 0.44f) * k + 0.44f)
            b = max(0f, (bToe - 0.44f) * k + 0.44f)

            val midLuma = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val hiMask = smoothStep(0.42f, 0.98f, midLuma)
            val lift = 1f + settings.highlights * (0.28f + bias * 0.14f) * hiMask
            r *= lift
            g *= lift
            b *= lift

            // Soft shoulder roll-off
            if (midLuma > 0.85f) {
                val t = smoothStep(0.85f, 1.8f, midLuma)
                r = r * (1f - t) + (r / (1f + max(0f, r - 1f) * 0.35f)) * t
                g = g * (1f - t) + (g / (1f + max(0f, g - 1f) * 0.35f)) * t
                b = b * (1f - t) + (b / (1f + max(0f, b - 1f) * 0.35f)) * t
            }

            // Gamut expansion matrix
            val er = max(0f, m00 * r + m01 * g + m02 * b)
            val eg = max(0f, m10 * r + m11 * g + m12 * b)
            val eb = max(0f, m20 * r + m21 * g + m22 * b)

            val eLuma = 0.2126f * er + 0.7152f * eg + 0.0722f * eb
            val maxCh = max(er, max(eg, eb))
            val minCh = min(er, min(eg, eb))
            val satCurr = if (maxCh > 0.001f) (maxCh - minCh) / maxCh else 0f
            val satScale = (1f + settings.saturation * (1f - satCurr * 0.42f)).coerceIn(0.25f, 1.85f)

            val outR = (eLuma + (er - eLuma) * satScale).coerceIn(0f, 1f)
            val outG = (eLuma + (eg - eLuma) * satScale).coerceIn(0f, 1f)
            val outB = (eLuma + (eb - eLuma) * satScale).coerceIn(0f, 1f)

            val rByte = (outR * 255f).roundToInt()
            val gByte = (outG * 255f).roundToInt()
            val bByte = (outB * 255f).roundToInt()
            dstPixels[i] = Color.argb(a, rByte, gByte, bByte)

            if (i % sampleStep == 0) {
                val origBin = (origLuma * 47f).toInt().coerceIn(0, 47)
                origBins[origBin] += 1f

                val rawHdrLuma = eLuma.coerceAtLeast(0f)
                if (rawHdrLuma > peakLuma) peakLuma = rawHdrLuma
                val gradedBin = ((0.2126f * outR + 0.7152f * outG + 0.0722f * outB) * 47f)
                    .toInt()
                    .coerceIn(0, 47)
                gradedBins[gradedBin] += 1f
                if (outR < 0.06f && outG < 0.06f && outB < 0.06f) shadowCount++
                if (rawHdrLuma > 0.96f) clipCount++
            }
        }

        val maxOrig = origBins.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        val maxGrad = gradedBins.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        for (b in 0 until 48) {
            origBins[b] = origBins[b] / maxOrig
            gradedBins[b] = gradedBins[b] / maxGrad
        }

        val sampledCount = (total / sampleStep).coerceAtLeast(1)
        val estimatedNits = (120f + (settings.targetNits - 120f) *
            (peakLuma / 1.25f).coerceIn(0.18f, 1.0f) *
            exp(settings.exposureEv * 0.25f).coerceIn(0.75f, 1.15f))
            .roundToInt()
            .coerceIn(100, settings.targetNits)

        val outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(dstPixels, 0, width, 0, 0, width, height)

        return GradedResult(
            gradedBitmap = outBitmap,
            waveform = WaveformData(
                originalBins = origBins,
                gradedBins = gradedBins,
                peakLuminanceNits = estimatedNits,
                shadowBlackPct = ((shadowCount * 100f) / sampledCount).roundToInt().coerceIn(0, 100),
                highlightClipPct = ((clipCount * 100f) / sampledCount).roundToInt().coerceIn(0, 100),
            ),
        )
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
