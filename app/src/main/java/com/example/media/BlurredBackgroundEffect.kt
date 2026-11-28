package com.example.media

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Single-pass GPU Media3 GlEffect that reframes input frames into a target output canvas,
 * fitting the sharp video in the center and filling empty margins with a softly blurred,
 * cover-scaled version of the source frame.
 */
@OptIn(UnstableApi::class)
class BlurredBackgroundEffect(
    private val targetWidth: Int,
    private val targetHeight: Int
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return BlurredBackgroundShaderProgram(
            useHdr = useHdr,
            targetWidth = targetWidth,
            targetHeight = targetHeight
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return inputWidth == targetWidth && inputHeight == targetHeight
    }
}

@OptIn(UnstableApi::class)
private class BlurredBackgroundShaderProgram(
    useHdr: Boolean,
    private val targetWidth: Int,
    private val targetHeight: Int
) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

    private val glProgram: GlProgram = try {
        GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).also { program ->
            program.setBufferAttribute(
                "aFramePosition",
                GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
            program.setBufferAttribute(
                "aTexSamplingCoord",
                GlUtil.getTextureCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
            )
        }
    } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
    }

    private var fgLeft = 0f
    private var fgBottom = 0f
    private var fgRight = 1f
    private var fgTop = 1f
    private var bgScaleX = 1f
    private var bgScaleY = 1f
    private var blurStepX = 0.01f
    private var blurStepY = 0.01f

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val inRatio = inputWidth.toFloat() / inputHeight.coerceAtLeast(1).toFloat()
        val outRatio = targetWidth.toFloat() / targetHeight.coerceAtLeast(1).toFloat()

        // Aspect-fit rectangle for crisp foreground in [0..1] UV space
        if (inRatio > outRatio) {
            // Input is wider than output -> letterbox top & bottom
            val fitHeightFrac = (outRatio / inRatio).coerceIn(0.05f, 1f)
            fgLeft = 0f
            fgRight = 1f
            fgBottom = (1f - fitHeightFrac) * 0.5f
            fgTop = 1f - fgBottom
            // Background covers output -> crop left & right of source
            bgScaleX = outRatio / inRatio
            bgScaleY = 1f
        } else {
            // Input is taller than output -> pillarbox left & right
            val fitWidthFrac = (inRatio / outRatio).coerceIn(0.05f, 1f)
            fgLeft = (1f - fitWidthFrac) * 0.5f
            fgRight = 1f - fgLeft
            fgBottom = 0f
            fgTop = 1f
            // Background covers output -> crop top & bottom of source
            bgScaleX = 1f
            bgScaleY = inRatio / outRatio
        }

        blurStepX = 10f / inputWidth.coerceAtLeast(64).toFloat()
        blurStepY = 10f / inputHeight.coerceAtLeast(64).toFloat()
        return Size(targetWidth, targetHeight)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
            glProgram.use()
            glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
            glProgram.setFloatsUniform("uFgBounds", floatArrayOf(fgLeft, fgBottom, fgRight, fgTop))
            glProgram.setFloatsUniform("uBgScale", floatArrayOf(bgScaleX, bgScaleY))
            glProgram.setFloatsUniform("uBlurStep", floatArrayOf(blurStepX, blurStepY))
            glProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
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
            #version 100
            attribute vec4 aFramePosition;
            attribute vec4 aTexSamplingCoord;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = aTexSamplingCoord.xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #version 100
            precision mediump float;
            uniform sampler2D uTexSampler;
            uniform vec4 uFgBounds;
            uniform vec2 uBgScale;
            uniform vec2 uBlurStep;
            varying vec2 vTexSamplingCoord;

            vec4 sampleBlurred(vec2 uv) {
                vec4 sum = texture2D(uTexSampler, uv) * 0.20;
                sum += texture2D(uTexSampler, clamp(uv + vec2( uBlurStep.x,  0.0), 0.0, 1.0)) * 0.11;
                sum += texture2D(uTexSampler, clamp(uv + vec2(-uBlurStep.x,  0.0), 0.0, 1.0)) * 0.11;
                sum += texture2D(uTexSampler, clamp(uv + vec2( 0.0,  uBlurStep.y), 0.0, 1.0)) * 0.11;
                sum += texture2D(uTexSampler, clamp(uv + vec2( 0.0, -uBlurStep.y), 0.0, 1.0)) * 0.11;
                sum += texture2D(uTexSampler, clamp(uv + vec2( uBlurStep.x,  uBlurStep.y) * 1.6, 0.0, 1.0)) * 0.09;
                sum += texture2D(uTexSampler, clamp(uv + vec2(-uBlurStep.x,  uBlurStep.y) * 1.6, 0.0, 1.0)) * 0.09;
                sum += texture2D(uTexSampler, clamp(uv + vec2( uBlurStep.x, -uBlurStep.y) * 1.6, 0.0, 1.0)) * 0.09;
                sum += texture2D(uTexSampler, clamp(uv + vec2(-uBlurStep.x, -uBlurStep.y) * 1.6, 0.0, 1.0)) * 0.09;
                return vec4(sum.rgb * 0.80, 1.0);
            }

            void main() {
                vec2 uv = vTexSamplingCoord;
                bool inFg = uv.x >= uFgBounds.x && uv.x <= uFgBounds.z &&
                            uv.y >= uFgBounds.y && uv.y <= uFgBounds.w;
                if (inFg) {
                    vec2 fgUv = vec2(
                        (uv.x - uFgBounds.x) / max(0.0001, uFgBounds.z - uFgBounds.x),
                        (uv.y - uFgBounds.y) / max(0.0001, uFgBounds.w - uFgBounds.y)
                    );
                    gl_FragColor = texture2D(uTexSampler, clamp(fgUv, 0.0, 1.0));
                } else {
                    vec2 bgUv = (uv - vec2(0.5)) * uBgScale + vec2(0.5);
                    gl_FragColor = sampleBlurred(clamp(bgUv, 0.0, 1.0));
                }
            }
        """
    }
}
