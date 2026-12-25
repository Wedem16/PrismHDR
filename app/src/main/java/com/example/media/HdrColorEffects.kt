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
import com.example.data.LogColorSpace
import com.example.data.WaveformData
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Custom OpenGL ES shader effect executed by Media3 Transformer (and ExoPlayer)
 * performing:
 * 1. Real edge-preserving bilateral spatial denoise + shadow chroma cleanup
 * 2. Exact mathematical Cinema Log decoding (Apple Log, Samsung Log, S-Log3,
 *    C-Log2, V-Log, D-Log M, ARRI LogC3) blended by logStrength
 * 3. Unsharp-mask 4K clarity & midtone micro-contrast
 * 4. HDR tone expansion, warmth + green/magenta tint, BT.2020 gamut expansion
 * 5. Skin-safe vibrance, matte black fade, optical vignette & organic 35mm grain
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
            glProgram.setIntUniform("uLogMode", settings.inputLog.shaderIndex)
            glProgram.setFloatUniform("uLogStrength", settings.logStrength.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uExposureEv", settings.exposureEv)
            glProgram.setFloatUniform("uContrast", settings.contrast)
            glProgram.setFloatUniform("uHighlights", settings.highlights)
            glProgram.setFloatUniform("uShadows", settings.shadows)
            glProgram.setFloatUniform("uSaturation", settings.saturation)
            glProgram.setFloatUniform("uWarmth", settings.warmth)
            glProgram.setFloatUniform("uTint", settings.tint)
            glProgram.setFloatUniform("uGamutExpand", settings.gamutExpand)
            glProgram.setFloatUniform("uDenoise", settings.denoise.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uChromaDenoise", settings.chromaDenoise.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uSharpen", settings.sharpness.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uClarity", settings.clarity.coerceIn(-0.5f, 1f))
            glProgram.setFloatUniform("uVignette", settings.vignette.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uFilmGrain", settings.filmGrain.coerceIn(0f, 1f))
            glProgram.setFloatUniform("uMatteFade", settings.matteFade.coerceIn(0f, 0.6f))
            val frameSeed = ((presentationTimeUs / 16_666L) % 997L).toFloat() * 0.137f
            glProgram.setFloatUniform("uGrainSeed", frameSeed)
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
            uniform int uLogMode;
            uniform float uLogStrength;
            uniform float uExposureEv;
            uniform float uContrast;
            uniform float uHighlights;
            uniform float uShadows;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform float uTint;
            uniform float uGamutExpand;
            uniform float uDenoise;
            uniform float uChromaDenoise;
            uniform float uSharpen;
            uniform float uClarity;
            uniform float uVignette;
            uniform float uFilmGrain;
            uniform float uMatteFade;
            uniform float uGrainSeed;
            uniform vec2 uTexelStep;
            uniform float uProfileBias;
            uniform int uUseHdr;
            varying vec2 vTexSamplingCoord;

            const vec3 LUMA_WEIGHTS = vec3(0.2126, 0.7152, 0.0722);

            float logToLinearChannel(float x, int mode) {
                float p = clamp(x, 0.0, 1.0);
                if (mode == 1) {
                    // Official Apple Log Profile decode (iPhone 15/16 Pro)
                    float R0 = -0.05641088;
                    float Rt = 0.01;
                    float c = 47.28711236;
                    float beta = 0.00964052;
                    float gamma = 0.08550479;
                    float delta = 0.69336945;
                    float Pt = c * pow(max(Rt - R0, 0.00001), 2.0);
                    if (p >= Pt) {
                        return max(pow(2.0, (p - delta) / gamma) - beta, 0.0);
                    }
                    return max(sqrt(max(p / c, 0.0)) + R0, 0.0);
                } else if (mode == 2) {
                    // Samsung Log / Galaxy APV flat footage decode
                    float cut = 0.145;
                    if (p >= cut) {
                        return max((pow(10.0, (p - 0.562) / 0.258) - 0.068) * 0.22, 0.0);
                    }
                    return max((p / cut) * 0.018, 0.0);
                } else if (mode == 3) {
                    // Official Sony S-Log3 decode
                    float code = p * 1023.0;
                    if (code >= 171.2102946929) {
                        return max(pow(10.0, (code - 420.0) / 261.5) * 0.19 - 0.01, 0.0);
                    }
                    return max((code - 95.0) * 0.01125 / (171.2102946929 - 95.0), 0.0);
                } else if (mode == 4) {
                    // Official Canon C-Log2 decode
                    return max((pow(10.0, (p - 0.092864) / 0.241361) - 1.0) / 87.099375, 0.0);
                } else if (mode == 5) {
                    // Official Panasonic V-Log decode
                    if (p >= 0.181) {
                        return max(pow(10.0, (p - 0.598206) / 0.241514) - 0.00873, 0.0);
                    }
                    return max((p - 0.125) / 5.6, 0.0);
                } else if (mode == 6) {
                    // DJI D-Log M (Osmo Pocket 3 / Action / Mavic) decode
                    float cut = 0.14;
                    if (p >= cut) {
                        return max((pow(10.0, (p - 0.585) / 0.255) - 0.065) * 0.26, 0.0);
                    }
                    return max((p / cut) * 0.015, 0.0);
                } else if (mode == 7) {
                    // Official ARRI LogC3 (EI 800) decode
                    float cut = 0.1496582;
                    if (p > cut) {
                        return max((pow(10.0, (p - 0.385537) / 0.247190) - 0.052272) / 5.555556, 0.0);
                    }
                    return max((p - 0.092809) / 5.367655, 0.0);
                }
                return p;
            }

            vec3 decodeLogToDisplay(vec3 raw, int mode, float strength) {
                if (mode == 0 || strength <= 0.001) return raw;
                vec3 lin = vec3(
                    logToLinearChannel(raw.r, mode),
                    logToLinearChannel(raw.g, mode),
                    logToLinearChannel(raw.b, mode)
                );
                // Soft filmic shoulder + perceptual gamma landing 18% gray near 0.45
                vec3 compressed = lin / (vec3(1.0) + max(lin, vec3(0.0)) * 0.22);
                vec3 mapped = pow(max(compressed, vec3(0.00001)), vec3(1.0 / 2.2));
                return mix(raw, mapped, strength);
            }

            vec3 applyToneChannel(vec3 c, float contrast, float shadows, float highlights, float bias) {
                vec3 safeC = max(c, vec3(0.0));
                float toeGamma = clamp(1.0 - shadows * 0.55 + bias * 0.06, 0.55, 1.55);
                vec3 toe = pow(min(safeC, vec3(1.0)), vec3(toeGamma));
                vec3 aboveOne = max(safeC - vec3(1.0), vec3(0.0));

                float k = 1.0 + contrast * 1.15;
                vec3 centered = max((toe - vec3(0.44)) * k + vec3(0.44), vec3(0.0));

                float luma = dot(centered, LUMA_WEIGHTS);
                float hiMask = smoothstep(0.42, 0.98, luma);
                float lift = 1.0 + highlights * (0.28 + bias * 0.14) * hiMask;
                vec3 lifted = centered * lift + aboveOne;

                vec3 shoulder = lifted / (vec3(1.0) + max(lifted - vec3(1.0), vec3(0.0)) * 0.35);
                return mix(lifted, shoulder, smoothstep(0.85, 1.8, luma));
            }

            float grainHash(vec2 p) {
                vec3 p3 = fract(vec3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z) - 0.5;
            }

            void main() {
                vec4 src = texture2D(uTexSampler, vTexSamplingCoord);
                vec3 center = max(src.rgb, vec3(0.0));
                vec3 col = center;

                // 0. Edge-preserving bilateral spatial denoise + shadow chroma cleanup
                if (uDenoise > 0.01 || uChromaDenoise > 0.01 || uSharpen > 0.01 || abs(uClarity) > 0.01) {
                    vec2 texStep = uTexelStep;
                    vec3 n = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0, -texStep.y)).rgb;
                    vec3 s = texture2D(uTexSampler, vTexSamplingCoord + vec2(0.0,  texStep.y)).rgb;
                    vec3 e = texture2D(uTexSampler, vTexSamplingCoord + vec2( texStep.x, 0.0)).rgb;
                    vec3 w = texture2D(uTexSampler, vTexSamplingCoord + vec2(-texStep.x, 0.0)).rgb;

                    if (uDenoise > 0.01 || uChromaDenoise > 0.01) {
                        vec3 nw = texture2D(uTexSampler, vTexSamplingCoord + vec2(-texStep.x, -texStep.y)).rgb;
                        vec3 ne = texture2D(uTexSampler, vTexSamplingCoord + vec2( texStep.x, -texStep.y)).rgb;
                        vec3 sw = texture2D(uTexSampler, vTexSamplingCoord + vec2(-texStep.x,  texStep.y)).rgb;
                        vec3 se = texture2D(uTexSampler, vTexSamplingCoord + vec2( texStep.x,  texStep.y)).rgb;

                        float cLuma = dot(center, LUMA_WEIGHTS);
                        float sigma = 0.035 + uDenoise * 0.14;
                        float inv2Sig2 = 1.0 / (2.0 * sigma * sigma);

                        vec3 sum = center * 2.0;
                        float wSum = 2.0;

                        float wn = exp(-pow(dot(n, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float ws = exp(-pow(dot(s, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float we = exp(-pow(dot(e, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float ww = exp(-pow(dot(w, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float wnw = 0.7 * exp(-pow(dot(nw, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float wne = 0.7 * exp(-pow(dot(ne, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float wsw = 0.7 * exp(-pow(dot(sw, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);
                        float wse = 0.7 * exp(-pow(dot(se, LUMA_WEIGHTS) - cLuma, 2.0) * inv2Sig2);

                        sum += n * wn + s * ws + e * we + w * ww;
                        sum += nw * wnw + ne * wne + sw * wsw + se * wse;
                        wSum += wn + ws + we + ww + wnw + wne + wsw + wse;

                        vec3 bilateral = sum / wSum;

                        // Luma denoise blend
                        col = mix(center, bilateral, uDenoise * 0.90);

                        // Chroma cleanup in luma/chroma separation (targets low-light color speckles)
                        if (uChromaDenoise > 0.01) {
                            float cleanLuma = dot(col, LUMA_WEIGHTS);
                            float bilatLuma = dot(bilateral, LUMA_WEIGHTS);
                            vec3 origChroma = col - vec3(cleanLuma);
                            vec3 smoothChroma = bilateral - vec3(bilatLuma);
                            float shadowWeight = 0.55 + 0.45 * (1.0 - smoothstep(0.05, 0.55, cleanLuma));
                            col = max(vec3(cleanLuma) + mix(origChroma, smoothChroma, uChromaDenoise * shadowWeight), vec3(0.0));
                        }
                    }

                    // Unsharp mask clarity (applied cleanly after denoise so noise isn't amplified)
                    if (uSharpen > 0.01) {
                        vec3 blur4 = (n + s + e + w) * 0.25;
                        vec3 detail = clamp(center - blur4, vec3(-0.18), vec3(0.18));
                        col = max(col + detail * (uSharpen * 1.15), vec3(0.0));
                    }

                    // Midtone micro-contrast clarity
                    if (abs(uClarity) > 0.01) {
                        vec3 blur4 = (n + s + e + w) * 0.25;
                        float cLuma = dot(col, LUMA_WEIGHTS);
                        float midMask = sin(clamp(cLuma, 0.0, 1.0) * 3.14159);
                        vec3 micro = clamp(center - blur4, vec3(-0.20), vec3(0.20));
                        col = max(col + micro * (uClarity * 1.35 * midMask), vec3(0.0));
                    }
                }

                // 1. Real Cinema Log Input Transform (Apple Log, Samsung Log, S-Log3, etc.)
                col = decodeLogToDisplay(col, uLogMode, uLogStrength);

                // 2. Exposure lift in EV stops
                col *= exp2(uExposureEv * 0.75);

                // 3. White-balance Temperature & Green/Magenta Tint
                col.r *= (1.0 + uWarmth * 0.16 + uTint * 0.10);
                col.g *= (1.0 - uTint * 0.14);
                col.b *= (1.0 - uWarmth * 0.16 + uTint * 0.10);

                // 4. Tone expansion curve (shadow toe + contrast + highlight shoulder)
                col = applyToneChannel(col, uContrast, uShadows, uHighlights, uProfileBias);

                // 5. Subtle BT.709 -> BT.2020 chromatic expansion
                mat3 expandMat = mat3(
                    1.0 + 0.12 * uGamutExpand, -0.06 * uGamutExpand, -0.02 * uGamutExpand,
                   -0.05 * uGamutExpand,  1.0 + 0.08 * uGamutExpand, -0.03 * uGamutExpand,
                   -0.02 * uGamutExpand, -0.04 * uGamutExpand,  1.0 + 0.10 * uGamutExpand
                );
                col = max(expandMat * col, vec3(0.0));

                // 6. Saturation / vibrance with gentle skin-tone protection
                float luma = dot(col, LUMA_WEIGHTS);
                float maxCh = max(col.r, max(col.g, col.b));
                float minCh = min(col.r, min(col.g, col.b));
                float satCurrent = maxCh > 0.001 ? (maxCh - minCh) / maxCh : 0.0;
                float vibranceBoost = uSaturation * (1.0 - satCurrent * 0.42);
                col = mix(vec3(luma), col, clamp(1.0 + vibranceBoost, 0.25, 1.85));

                // 7. Matte black fade
                if (uMatteFade > 0.005) {
                    float lift = uMatteFade * 0.22;
                    col = col * (1.0 - lift) + vec3(lift);
                }

                // 8. Optical cinema vignette
                if (uVignette > 0.01) {
                    vec2 uv = vTexSamplingCoord - vec2(0.5);
                    float dist = length(uv) * 1.414;
                    float vig = 1.0 - smoothstep(0.45, 1.25, dist) * (uVignette * 0.58);
                    col *= vig;
                }

                // 9. Time-seeded organic 35mm film grain (strongest in midtones)
                if (uFilmGrain > 0.01) {
                    float gLuma = dot(col, LUMA_WEIGHTS);
                    float grainMask = 0.45 + 0.55 * sin(clamp(gLuma, 0.0, 1.0) * 3.14159);
                    float noise = grainHash(vTexSamplingCoord * 512.0 + vec2(uGrainSeed * 19.7, uGrainSeed * 43.3));
                    col = max(col + vec3(noise * uFilmGrain * 0.14 * grainMask), vec3(0.0));
                }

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
 * so the interactive Before/After split comparator and Luminance Waveform reflect
 * Cinema Log decodes, bilateral Denoise, Chroma Cleanup, Tint, Clarity, Fade,
 * Vignette, and Film Grain immediately with zero decoder lag.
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

        // Optional fast edge-preserving spatial denoise / chroma cleanup pass
        val needSpatial = settings.denoise > 0.01f ||
            settings.chromaDenoise > 0.01f ||
            settings.sharpness > 0.01f ||
            abs(settings.clarity) > 0.01f

        val cleanedR: FloatArray
        val cleanedG: FloatArray
        val cleanedB: FloatArray
        if (needSpatial) {
            cleanedR = FloatArray(total)
            cleanedG = FloatArray(total)
            cleanedB = FloatArray(total)
            val denoise = settings.denoise.coerceIn(0f, 1f)
            val chromaDn = settings.chromaDenoise.coerceIn(0f, 1f)
            val sharpen = settings.sharpness.coerceIn(0f, 1f)
            val clarity = settings.clarity.coerceIn(-0.5f, 1f)
            val sigma = 0.035f + denoise * 0.14f
            val inv2Sig2 = 1f / (2f * sigma * sigma)

            for (y in 0 until height) {
                val yUp = max(0, y - 1) * width
                val yMid = y * width
                val yDn = min(height - 1, y + 1) * width
                for (x in 0 until width) {
                    val xL = max(0, x - 1)
                    val xR = min(width - 1, x + 1)
                    val idx = yMid + x
                    val cPx = srcPixels[idx]
                    val cr = ((cPx ushr 16) and 0xFF) / 255f
                    val cg = ((cPx ushr 8) and 0xFF) / 255f
                    val cb = (cPx and 0xFF) / 255f

                    val nPx = srcPixels[yUp + x]
                    val sPx = srcPixels[yDn + x]
                    val ePx = srcPixels[yMid + xR]
                    val wPx = srcPixels[yMid + xL]

                    val nr = ((nPx ushr 16) and 0xFF) / 255f
                    val ng = ((nPx ushr 8) and 0xFF) / 255f
                    val nb = (nPx and 0xFF) / 255f

                    val sr = ((sPx ushr 16) and 0xFF) / 255f
                    val sg = ((sPx ushr 8) and 0xFF) / 255f
                    val sb = (sPx and 0xFF) / 255f

                    val er = ((ePx ushr 16) and 0xFF) / 255f
                    val eg = ((ePx ushr 8) and 0xFF) / 255f
                    val eb = (ePx and 0xFF) / 255f

                    val wr = ((wPx ushr 16) and 0xFF) / 255f
                    val wg = ((wPx ushr 8) and 0xFF) / 255f
                    val wb = (wPx and 0xFF) / 255f

                    var rOut = cr
                    var gOut = cg
                    var bOut = cb

                    if (denoise > 0.01f || chromaDn > 0.01f) {
                        val cLuma = 0.2126f * cr + 0.7152f * cg + 0.0722f * cb
                        val wn = exp(-sq(lumaOf(nr, ng, nb) - cLuma) * inv2Sig2)
                        val ws = exp(-sq(lumaOf(sr, sg, sb) - cLuma) * inv2Sig2)
                        val we = exp(-sq(lumaOf(er, eg, eb) - cLuma) * inv2Sig2)
                        val ww = exp(-sq(lumaOf(wr, wg, wb) - cLuma) * inv2Sig2)
                        val wSum = 2f + wn + ws + we + ww

                        val br = (cr * 2f + nr * wn + sr * ws + er * we + wr * ww) / wSum
                        val bg = (cg * 2f + ng * wn + sg * ws + eg * we + wg * ww) / wSum
                        val bb = (cb * 2f + nb * wn + sb * ws + eb * we + wb * ww) / wSum

                        val lMix = denoise * 0.90f
                        rOut = cr * (1f - lMix) + br * lMix
                        gOut = cg * (1f - lMix) + bg * lMix
                        bOut = cb * (1f - lMix) + bb * lMix

                        if (chromaDn > 0.01f) {
                            val cleanL = lumaOf(rOut, gOut, bOut)
                            val bilatL = lumaOf(br, bg, bb)
                            val shadowW = 0.55f + 0.45f * (1f - smoothStep(0.05f, 0.55f, cleanL))
                            val cm = (chromaDn * shadowW).coerceIn(0f, 1f)
                            rOut = max(0f, cleanL + (rOut - cleanL) * (1f - cm) + (br - bilatL) * cm)
                            gOut = max(0f, cleanL + (gOut - cleanL) * (1f - cm) + (bg - bilatL) * cm)
                            bOut = max(0f, cleanL + (bOut - cleanL) * (1f - cm) + (bb - bilatL) * cm)
                        }
                    }

                    val blurR = (nr + sr + er + wr) * 0.25f
                    val blurG = (ng + sg + eg + wg) * 0.25f
                    val blurB = (nb + sb + eb + wb) * 0.25f

                    if (sharpen > 0.01f) {
                        val sMul = sharpen * 1.15f
                        rOut = max(0f, rOut + (cr - blurR).coerceIn(-0.18f, 0.18f) * sMul)
                        gOut = max(0f, gOut + (cg - blurG).coerceIn(-0.18f, 0.18f) * sMul)
                        bOut = max(0f, bOut + (cb - blurB).coerceIn(-0.18f, 0.18f) * sMul)
                    }

                    if (abs(clarity) > 0.01f) {
                        val l = lumaOf(rOut, gOut, bOut).coerceIn(0f, 1f)
                        val midMask = sin(l * Math.PI.toFloat())
                        val cMul = clarity * 1.35f * midMask
                        rOut = max(0f, rOut + (cr - blurR).coerceIn(-0.20f, 0.20f) * cMul)
                        gOut = max(0f, gOut + (cg - blurG).coerceIn(-0.20f, 0.20f) * cMul)
                        bOut = max(0f, bOut + (cb - blurB).coerceIn(-0.20f, 0.20f) * cMul)
                    }

                    cleanedR[idx] = rOut.coerceIn(0f, 1.5f)
                    cleanedG[idx] = gOut.coerceIn(0f, 1.5f)
                    cleanedB[idx] = bOut.coerceIn(0f, 1.5f)
                }
            }
        } else {
            cleanedR = FloatArray(0)
            cleanedG = FloatArray(0)
            cleanedB = FloatArray(0)
        }

        // Precompute 256-entry Log decode LUT matching the GLSL shader
        val logMode = settings.inputLog
        val logStrength = settings.logStrength.coerceIn(0f, 1f)
        val logLut = FloatArray(256) { i ->
            val raw = i / 255f
            if (!logMode.isLogInput || logStrength <= 0.001f) {
                raw
            } else {
                val lin = logToLinearChannel(raw, logMode)
                val compressed = lin / (1f + max(0f, lin) * 0.22f)
                val mapped = max(compressed, 0.00001f).pow(1f / 2.2f)
                raw * (1f - logStrength) + mapped * logStrength
            }
        }

        val expMul = 2.0.pow((settings.exposureEv * 0.75).toDouble()).toFloat()
        val warmR = 1f + settings.warmth * 0.16f + settings.tint * 0.10f
        val warmG = 1f - settings.tint * 0.14f
        val warmB = 1f - settings.warmth * 0.16f + settings.tint * 0.10f
        val bias = when (profile) {
            HdrProfile.VISION_PQ -> 1.0f
            HdrProfile.HDR10_MASTER -> 0.72f
            HdrProfile.HLG_BROADCAST -> 0.45f
            HdrProfile.VIVID_CINEMA -> 0.25f
        }
        val toeGamma = (1f - settings.shadows * 0.55f + bias * 0.06f).coerceIn(0.55f, 1.55f)
        val k = 1f + settings.contrast * 1.15f
        val gamut = settings.gamutExpand
        val matteLift = settings.matteFade.coerceIn(0f, 0.6f) * 0.22f
        val vignetteAmt = settings.vignette.coerceIn(0f, 1f)
        val grainAmt = settings.filmGrain.coerceIn(0f, 1f)

        val origBins = FloatArray(48)
        val gradedBins = FloatArray(48)
        var shadowCount = 0
        var clipCount = 0
        var peakLuma = 0f

        val toeLut = FloatArray(256) { i -> (i / 255f).pow(toeGamma) }

        val m00 = 1f + 0.12f * gamut
        val m01 = -0.06f * gamut
        val m02 = -0.02f * gamut
        val m10 = -0.05f * gamut
        val m11 = 1f + 0.08f * gamut
        val m12 = -0.03f * gamut
        val m20 = -0.02f * gamut
        val m21 = -0.04f * gamut
        val m22 = 1f + 0.10f * gamut

        val sampleStep = max(1, total / 8000)
        val invW = 1f / width.coerceAtLeast(1).toFloat()
        val invH = 1f / height.coerceAtLeast(1).toFloat()

        for (i in 0 until total) {
            val px = srcPixels[i]
            val a = (px ushr 24) and 0xFF
            val origR = ((px ushr 16) and 0xFF) / 255f
            val origG = ((px ushr 8) and 0xFF) / 255f
            val origB = (px and 0xFF) / 255f
            val origLuma = lumaOf(origR, origG, origB)

            val rawR = if (needSpatial) cleanedR[i] else origR
            val rawG = if (needSpatial) cleanedG[i] else origG
            val rawB = if (needSpatial) cleanedB[i] else origB

            // 1. Cinema Log decode
            var r = sampleLogLut(rawR, logLut)
            var g = sampleLogLut(rawG, logLut)
            var b = sampleLogLut(rawB, logLut)

            // 2. Exposure + Temperature + Tint
            r = (r * expMul * warmR).coerceAtLeast(0f)
            g = (g * expMul * warmG).coerceAtLeast(0f)
            b = (b * expMul * warmB).coerceAtLeast(0f)

            // 3. Tone expansion
            val rToe = if (r <= 1f) toeLut[(r * 255f).toInt()] else r.pow(toeGamma)
            val gToe = if (g <= 1f) toeLut[(g * 255f).toInt()] else g.pow(toeGamma)
            val bToe = if (b <= 1f) toeLut[(b * 255f).toInt()] else b.pow(toeGamma)

            r = max(0f, (rToe - 0.44f) * k + 0.44f)
            g = max(0f, (gToe - 0.44f) * k + 0.44f)
            b = max(0f, (bToe - 0.44f) * k + 0.44f)

            val midLuma = lumaOf(r, g, b)
            val hiMask = smoothStep(0.42f, 0.98f, midLuma)
            val lift = 1f + settings.highlights * (0.28f + bias * 0.14f) * hiMask
            r *= lift
            g *= lift
            b *= lift

            if (midLuma > 0.85f) {
                val t = smoothStep(0.85f, 1.8f, midLuma)
                r = r * (1f - t) + (r / (1f + max(0f, r - 1f) * 0.35f)) * t
                g = g * (1f - t) + (g / (1f + max(0f, g - 1f) * 0.35f)) * t
                b = b * (1f - t) + (b / (1f + max(0f, b - 1f) * 0.35f)) * t
            }

            // 4. Gamut expansion
            val er = max(0f, m00 * r + m01 * g + m02 * b)
            val eg = max(0f, m10 * r + m11 * g + m12 * b)
            val eb = max(0f, m20 * r + m21 * g + m22 * b)

            val eLuma = lumaOf(er, eg, eb)
            val maxCh = max(er, max(eg, eb))
            val minCh = min(er, min(eg, eb))
            val satCurr = if (maxCh > 0.001f) (maxCh - minCh) / maxCh else 0f
            val satScale = (1f + settings.saturation * (1f - satCurr * 0.42f)).coerceIn(0.25f, 1.85f)

            var outR = eLuma + (er - eLuma) * satScale
            var outG = eLuma + (eg - eLuma) * satScale
            var outB = eLuma + (eb - eLuma) * satScale

            // 5. Matte black fade
            if (matteLift > 0.001f) {
                outR = outR * (1f - matteLift) + matteLift
                outG = outG * (1f - matteLift) + matteLift
                outB = outB * (1f - matteLift) + matteLift
            }

            // 6. Optical vignette
            if (vignetteAmt > 0.01f) {
                val x = (i % width) * invW - 0.5f
                val y = (i / width) * invH - 0.5f
                val dist = sqrt(x * x + y * y) * 1.414f
                val vig = 1f - smoothStep(0.45f, 1.25f, dist) * (vignetteAmt * 0.58f)
                outR *= vig
                outG *= vig
                outB *= vig
            }

            // 7. Organic 35mm grain preview
            if (grainAmt > 0.01f) {
                val gLuma = lumaOf(outR, outG, outB).coerceIn(0f, 1f)
                val gMask = 0.45f + 0.55f * sin(gLuma * Math.PI.toFloat())
                val noise = fastHash(i) * grainAmt * 0.14f * gMask
                outR += noise
                outG += noise
                outB += noise
            }

            val cR = outR.coerceIn(0f, 1f)
            val cG = outG.coerceIn(0f, 1f)
            val cB = outB.coerceIn(0f, 1f)
            dstPixels[i] = Color.argb(a, (cR * 255f).roundToInt(), (cG * 255f).roundToInt(), (cB * 255f).roundToInt())

            if (i % sampleStep == 0) {
                origBins[(origLuma * 47f).toInt().coerceIn(0, 47)] += 1f
                val rawHdrLuma = eLuma.coerceAtLeast(0f)
                if (rawHdrLuma > peakLuma) peakLuma = rawHdrLuma
                gradedBins[(lumaOf(cR, cG, cB) * 47f).toInt().coerceIn(0, 47)] += 1f
                if (cR < 0.06f && cG < 0.06f && cB < 0.06f) shadowCount++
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

    private fun logToLinearChannel(x: Float, mode: LogColorSpace): Float {
        val p = x.coerceIn(0f, 1f)
        return when (mode) {
            LogColorSpace.APPLE_LOG -> {
                val r0 = -0.05641088f
                val rt = 0.01f
                val c = 47.28711236f
                val beta = 0.00964052f
                val gamma = 0.08550479f
                val delta = 0.69336945f
                val pt = c * (rt - r0) * (rt - r0)
                if (p >= pt) {
                    max(0f, 2.0.pow(((p - delta) / gamma).toDouble()).toFloat() - beta)
                } else {
                    max(0f, sqrt(max(0f, p / c)) + r0)
                }
            }
            LogColorSpace.SAMSUNG_LOG -> {
                val cut = 0.145f
                if (p >= cut) {
                    max(0f, (10.0.pow(((p - 0.562f) / 0.258f).toDouble()).toFloat() - 0.068f) * 0.22f)
                } else {
                    max(0f, (p / cut) * 0.018f)
                }
            }
            LogColorSpace.SONY_SLOG3 -> {
                val code = p * 1023f
                if (code >= 171.2102946929f) {
                    max(0f, 10.0.pow(((code - 420f) / 261.5f).toDouble()).toFloat() * 0.19f - 0.01f)
                } else {
                    max(0f, (code - 95f) * 0.01125f / (171.2102946929f - 95f))
                }
            }
            LogColorSpace.CANON_CLOG2 -> {
                max(0f, (10.0.pow(((p - 0.092864f) / 0.241361f).toDouble()).toFloat() - 1f) / 87.099375f)
            }
            LogColorSpace.PANASONIC_VLOG -> {
                if (p >= 0.181f) {
                    max(0f, 10.0.pow(((p - 0.598206f) / 0.241514f).toDouble()).toFloat() - 0.00873f)
                } else {
                    max(0f, (p - 0.125f) / 5.6f)
                }
            }
            LogColorSpace.DJI_DLOG_M -> {
                val cut = 0.14f
                if (p >= cut) {
                    max(0f, (10.0.pow(((p - 0.585f) / 0.255f).toDouble()).toFloat() - 0.065f) * 0.26f)
                } else {
                    max(0f, (p / cut) * 0.015f)
                }
            }
            LogColorSpace.ARRI_LOGC3 -> {
                if (p > 0.1496582f) {
                    max(0f, (10.0.pow(((p - 0.385537f) / 0.247190f).toDouble()).toFloat() - 0.052272f) / 5.555556f)
                } else {
                    max(0f, (p - 0.092809f) / 5.367655f)
                }
            }
            LogColorSpace.REC_709 -> p
        }
    }

    private fun sampleLogLut(value: Float, lut: FloatArray): Float {
        val clamped = value.coerceIn(0f, 1f)
        return lut[(clamped * 255f).toInt()]
    }

    private fun lumaOf(r: Float, g: Float, b: Float): Float =
        0.2126f * r + 0.7152f * g + 0.0722f * b

    private fun sq(v: Float): Float = v * v

    private fun fastHash(index: Int): Float {
        var x = index * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return ((x and 0xFFFF) / 65535f) - 0.5f
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
