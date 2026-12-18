package com.schoolwidget

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build

/**
 * Native Liquid Glass material for School Widget.
 *
 * The renderer adapts the useful parts of ybouane/liquidglass to Android:
 * layered scene tint, bevel lighting, multi-light specular highlights,
 * Fresnel-like edge reflection, chromatic edge accents and soft inner rims.
 *
 * Android Drawable does not have access to arbitrary pixels behind a View.
 * Therefore this material does not claim to perform real backdrop refraction.
 * On Android 13+ an AGSL RuntimeShader calculates the curved surface lighting;
 * older Android versions use the Canvas gradient fallback.
 */
class LiquidGlassDrawable(
    private val fill: Int,
    private val radius: Float,
    private val opacityScale: Int,
    private val accent: Int,
    private val coolTint: Boolean
) : Drawable() {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val refractionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private var drawableAlpha = 255
    private var colorFilter: ColorFilter? = null

    // Gradient objects are expensive to allocate repeatedly during scrolling.
    // Rebuild them only when Drawable bounds change; all material parameters
    // are immutable for this Drawable instance.
    private val shaderCacheBounds = Rect()
    private var shaderCacheValid = false
    private var baseMaterialShader: Shader? = null
    private var accentGlowShader: Shader? = null
    private var surfaceShineShader: Shader? = null
    private var upperRefractionShader: Shader? = null
    private var lowerRefractionShader: Shader? = null
    private var outerRimShader: Shader? = null
    private var innerRimShader: Shader? = null
    private var fallbackEdgeShader: Shader? = null
    private var fallbackSpecularOneShader: Shader? = null
    private var fallbackSpecularTwoShader: Shader? = null
    private var fallbackBevelShader: Shader? = null

    override fun onBoundsChange(bounds: Rect) {
        shaderCacheValid = false
        super.onBoundsChange(bounds)
    }

    private fun ensureShaderCache(width: Float, height: Float, alpha: Int, source: Int, materialStrength: Float) {
        if (shaderCacheValid && shaderCacheBounds == bounds) return

        shaderCacheBounds.set(bounds)
        val accentGlow = Color.argb(48, Color.red(accent), Color.green(accent), Color.blue(accent))
        val clearAccent = Color.argb(0, Color.red(accent), Color.green(accent), Color.blue(accent))
        val bandHeight = (height * .14f).coerceAtLeast(2f)

        baseMaterialShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb((alpha * .86f).toInt(), Color.red(source), Color.green(source), Color.blue(source)),
                Color.argb(alpha, Color.red(source), Color.green(source), Color.blue(source)),
                Color.argb((alpha * .68f).toInt(), Color.red(source), Color.green(source), Color.blue(source))
            ),
            floatArrayOf(0f, .48f, 1f),
            Shader.TileMode.CLAMP
        )
        accentGlowShader = RadialGradient(
            rect.left + width * .16f,
            rect.top + height * .08f,
            maxOf(width, height) * .9f,
            intArrayOf(accentGlow, clearAccent),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        surfaceShineShader = LinearGradient(
            rect.left, rect.top, rect.left + width * .08f, rect.top + height * .78f,
            intArrayOf(
                Color.argb(84, 255, 255, 255),
                Color.argb(28, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, .22f, 1f),
            Shader.TileMode.CLAMP
        )
        upperRefractionShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.top + bandHeight,
            intArrayOf(
                Color.argb(66, 255, 255, 255),
                Color.argb(20, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, .3f, 1f),
            Shader.TileMode.CLAMP
        )
        lowerRefractionShader = LinearGradient(
            rect.left, rect.bottom - bandHeight * 1.8f,
            rect.right, rect.bottom,
            intArrayOf(
                Color.argb(0, 220, 244, 255),
                Color.argb(24, 220, 244, 255),
                Color.argb(34, 255, 255, 255)
            ),
            floatArrayOf(0f, .72f, 1f),
            Shader.TileMode.CLAMP
        )
        outerRimShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(224, 255, 255, 255),
                Color.argb(82, 226, 244, 255),
                Color.argb(158, 255, 255, 255),
                Color.argb(78, 190, 218, 255)
            ),
            floatArrayOf(0f, .34f, .7f, 1f),
            Shader.TileMode.CLAMP
        )
        innerRimShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(104, 255, 255, 255),
                Color.argb(24, 255, 255, 255),
                Color.argb(58, 222, 243, 255),
                Color.argb(18, 255, 255, 255)
            ),
            null,
            Shader.TileMode.CLAMP
        )

        // Cached Canvas fallback for devices without the AGSL renderer.
        val spotRadius = maxOf(width, height) * .34f
        fallbackEdgeShader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(
                Color.argb(78, 255, 255, 255),
                Color.argb(18, 255, 255, 255),
                Color.argb(0, 255, 255, 255),
                Color.argb(24, 207, 235, 255)
            ),
            floatArrayOf(0f, .18f, .72f, 1f),
            Shader.TileMode.CLAMP
        )
        fallbackSpecularOneShader = RadialGradient(
            rect.left + width * .23f,
            rect.top + height * .12f,
            spotRadius,
            intArrayOf(
                Color.argb((48f + materialStrength * 22f).toInt(), 255, 255, 255),
                Color.argb(12, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, .4f, 1f),
            Shader.TileMode.CLAMP
        )
        fallbackSpecularTwoShader = RadialGradient(
            rect.right - width * .18f,
            rect.bottom - height * .12f,
            spotRadius * .72f,
            intArrayOf(
                Color.argb(25, 218, 242, 255),
                Color.argb(8, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, .46f, 1f),
            Shader.TileMode.CLAMP
        )
        fallbackBevelShader = LinearGradient(
            rect.left, rect.top, rect.right, rect.top + height * .08f,
            intArrayOf(
                Color.argb(0, 255, 255, 255),
                Color.argb((58f + materialStrength * 34f).toInt(), 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, .5f, 1f),
            Shader.TileMode.CLAMP
        )
        shaderCacheValid = true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return

        rect.set(b)
        val width = rect.width()
        val height = rect.height()
        val r = radius.coerceAtMost(minOf(width, height) * .5f)
        path.reset()
        path.addRoundRect(rect, r, r, Path.Direction.CW)

        val materialStrength = opacityScale.coerceIn(0, 100) / 100f
        val rawAlpha = Color.alpha(fill)
        val alpha = (rawAlpha * (.72f + materialStrength * .48f)).toInt().coerceIn(18, 116)
        val source = if (coolTint) {
            Color.rgb(
                (Color.red(fill) * .66f + 188f * .34f).toInt(),
                (Color.green(fill) * .66f + 226f * .34f).toInt(),
                (Color.blue(fill) * .66f + 246f * .34f).toInt()
            )
        } else {
            Color.rgb(Color.red(fill), Color.green(fill), Color.blue(fill))
        }

        ensureShaderCache(width, height, alpha, source, materialStrength)

        canvas.save()
        canvas.clipPath(path)

        // Base translucent material: keep the underlying app scene visible.
        basePaint.shader = baseMaterialShader
        applyPaint(basePaint)
        canvas.drawRect(rect, basePaint)
        basePaint.shader = null

        // Soft accent light, similar to the colored environment reflection
        // used by the source WebGL shader.
        glowPaint.shader = accentGlowShader
        applyPaint(glowPaint)
        canvas.drawRect(rect, glowPaint)
        glowPaint.shader = null

        // Two broad reflections create a curved, two-surface glass impression.
        shinePaint.shader = surfaceShineShader
        applyPaint(shinePaint)
        canvas.drawRect(rect, shinePaint)
        shinePaint.shader = null

        // A narrow upper glint and a softer lower reflection.
        val bandHeight = (height * .14f).coerceAtLeast(2f)
        refractionPaint.shader = upperRefractionShader
        applyPaint(refractionPaint)
        canvas.drawRoundRect(
            rect.left + 1f, rect.top + 1f, rect.right - 1f,
            rect.top + bandHeight, r, r, refractionPaint
        )
        refractionPaint.shader = null

        refractionPaint.shader = lowerRefractionShader
        applyPaint(refractionPaint)
        canvas.drawRect(
            rect.left, rect.bottom - bandHeight * 1.8f,
            rect.right, rect.bottom, refractionPaint
        )
        refractionPaint.shader = null

        // AGSL computes the rounded bevel normal, Fresnel edge light and
        // multiple specular points. The gradient fallback keeps API 23–32
        // visually consistent without requiring a WebView or WebGL context.
        if (!drawAdvancedLighting(canvas, width, height, r, materialStrength)) {
            drawFallbackLighting(canvas, width, height, r, materialStrength)
        }

        canvas.restore()

        // Bright outer rim: the slight color shift suggests light dispersion
        // without making the whole panel look like a neon border.
        rimPaint.shader = outerRimShader
        rimPaint.strokeWidth = 1.15f
        applyPaint(rimPaint)
        canvas.drawRoundRect(
            rect.left + .6f, rect.top + .6f,
            rect.right - .6f, rect.bottom - .6f,
            r, r, rimPaint
        )
        rimPaint.shader = null

        // Fine inner stroke gives the material a glass-sheet boundary.
        innerPaint.shader = innerRimShader
        innerPaint.strokeWidth = .8f
        applyPaint(innerPaint)
        canvas.drawRoundRect(
            rect.left + 2f, rect.top + 2f,
            rect.right - 2f, rect.bottom - 2f,
            maxOf(0f, r - 1.2f), maxOf(0f, r - 1.2f), innerPaint
        )
        innerPaint.shader = null
    }

    private fun drawAdvancedLighting(
        canvas: Canvas,
        width: Float,
        height: Float,
        cornerRadius: Float,
        materialStrength: Float
    ): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val shader = LiquidGlassShader.runtime ?: return false

        return try {
            shader.setFloatUniform("u_size", width, height)
            shader.setFloatUniform("u_origin", rect.left, rect.top)
            shader.setFloatUniform("u_radius", cornerRadius)
            shader.setFloatUniform("u_bevel", maxOf(5f, minOf(width, height) * .16f))
            shader.setFloatUniform("u_strength", .58f + materialStrength * .42f)
            shader.setColorUniform("u_accent", accent)

            shaderPaint.shader = shader
            shaderPaint.alpha = drawableAlpha
            shaderPaint.colorFilter = colorFilter
            canvas.drawRect(rect, shaderPaint)
            shaderPaint.shader = null
            shaderPaint.colorFilter = null
            true
        } catch (_: Throwable) {
            shaderPaint.shader = null
            shaderPaint.colorFilter = null
            false
        }
    }

    /** Canvas-only equivalent used on Android 6–12 and as an AGSL fallback. */
    private fun drawFallbackLighting(
        canvas: Canvas,
        width: Float,
        height: Float,
        cornerRadius: Float,
        materialStrength: Float
    ) {
        val edgeAlpha = (32f + materialStrength * 34f).toInt()
        val softWhite = Color.argb(edgeAlpha, 255, 255, 255)

        // Cached Fresnel-like edge glow.
        glowPaint.shader = fallbackEdgeShader
        applyPaint(glowPaint)
        canvas.drawRect(rect, glowPaint)
        glowPaint.shader = null

        // Multi-light specular spots; deliberately broad and low contrast.
        shinePaint.shader = fallbackSpecularOneShader
        applyPaint(shinePaint)
        canvas.drawRect(rect, shinePaint)
        shinePaint.shader = null

        shinePaint.shader = fallbackSpecularTwoShader
        applyPaint(shinePaint)
        canvas.drawRect(rect, shinePaint)
        shinePaint.shader = null

        // A narrow bright line follows the upper bevel.
        refractionPaint.shader = fallbackBevelShader
        applyPaint(refractionPaint)
        canvas.drawRoundRect(
            rect.left + cornerRadius * .45f, rect.top + 1f,
            rect.right - cornerRadius * .45f, rect.top + height * .09f,
            cornerRadius, cornerRadius, refractionPaint
        )
        refractionPaint.shader = null

        innerPaint.color = softWhite
        innerPaint.strokeWidth = .7f
        applyPaint(innerPaint)
        canvas.drawRoundRect(
            rect.left + 2.8f, rect.top + 2.8f,
            rect.right - 2.8f, rect.bottom - 2.8f,
            maxOf(0f, cornerRadius - 2f), maxOf(0f, cornerRadius - 2f), innerPaint
        )
        innerPaint.shader = null
    }

    private fun applyPaint(paint: Paint) {
        paint.alpha = drawableAlpha
        paint.colorFilter = colorFilter
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        colorFilter = filter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private object LiquidGlassShader {
        private const val SOURCE = """
            uniform float2 u_size;
            uniform float2 u_origin;
            uniform float u_radius;
            uniform float u_bevel;
            uniform float u_strength;
            uniform float4 u_accent;

            float roundedRectDistance(float2 p, float2 halfSize, float radius) {
                float2 q = abs(p) - (halfSize - float2(radius));
                return length(max(q, float2(0.0))) +
                       min(max(q.x, q.y), 0.0) - radius;
            }

            half4 main(float2 coord) {
                float2 local = coord - u_origin;
                float2 halfSize = u_size * 0.5;
                float radius = min(u_radius, min(halfSize.x, halfSize.y));
                float distance = roundedRectDistance(local - halfSize, halfSize, radius);
                float inside = max(-distance, 0.0);

                // Estimate the surface normal from the signed-distance field.
                float e = 1.5;
                float dx = roundedRectDistance(local + float2(e, 0.0) - halfSize, halfSize, radius)
                         - roundedRectDistance(local - float2(e, 0.0) - halfSize, halfSize, radius);
                float dy = roundedRectDistance(local + float2(0.0, e) - halfSize, halfSize, radius)
                         - roundedRectDistance(local - float2(0.0, e) - halfSize, halfSize, radius);
                float2 gradient = normalize(float2(dx, dy) + float2(0.0001, 0.0001));
                float bevelSlope = exp(-inside / max(u_bevel, 1.0));
                float3 normal = normalize(float3(gradient * bevelSlope * 1.45, 1.0));

                // Fresnel reflection intensifies toward the curved glass rim.
                float fresnel = pow(1.0 - clamp(normal.z, 0.0, 1.0), 3.2);
                float edge = 1.0 - smoothstep(0.0, 10.0, inside);
                float2 uv = local / max(u_size, float2(1.0));

                // Two broad specular light sources, plus a thin upper glint.
                float3 lightA = normalize(float3(-0.42, -0.62, 0.78));
                float3 lightB = normalize(float3(0.38, 0.48, 0.82));
                float specA = pow(max(dot(normal, lightA), 0.0), 34.0) * 0.26;
                float specB = pow(max(dot(normal, lightB), 0.0), 58.0) * 0.18;
                float topBand = exp(-pow((uv.y - 0.035) / 0.025, 2.0)) *
                                smoothstep(0.03, 0.16, uv.x) *
                                (1.0 - smoothstep(0.84, 0.98, uv.x));
                float broadGlow = exp(-pow((uv.y - 0.13) / 0.19, 2.0)) * 0.055;
                float lowerGlow = exp(-pow((uv.y - 0.96) / 0.035, 2.0)) * 0.075;

                float rim = edge * (0.12 + fresnel * 0.54);
                float alpha = clamp((rim + specA + specB + topBand * 0.24 +
                                     broadGlow + lowerGlow) * u_strength, 0.0, 0.42);
                float3 whiteGlass = float3(0.96, 0.985, 1.0);
                float3 accentLight = mix(whiteGlass, u_accent.rgb, 0.24);
                float3 color = mix(whiteGlass, accentLight, edge * 0.52);
                color += float3(topBand * 0.10 + specA * 0.4);
                return half4(half3(color * alpha), half(alpha));
            }
        """

        val runtime: RuntimeShader? by lazy(LazyThreadSafetyMode.NONE) {
            if (Build.VERSION.SDK_INT < 33) null
            else runCatching { RuntimeShader(SOURCE) }.getOrNull()
        }
    }
}
