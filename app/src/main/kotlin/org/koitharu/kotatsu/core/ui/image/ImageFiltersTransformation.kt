package org.koitharu.kotatsu.core.ui.image

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Coil3 [Transformation] used **only for the before/after preview bitmap** in
 * [ColorFilterConfigActivity]. It is NOT used for reader tile decoding — actual tile
 * post-processing is done by the GPU shaders in [GpuTileRenderer].
 *
 * The preview is a CPU port of the GPU chain, run in the same order: deband → denoise / line darken
 * → sharpen (generic USM, stands in for RCAS / adaptive sharpen) → vibrance → binarize. Every pass
 * follows its shader (`deband.frag`, `manga_enhance.frag`, `binarize.frag`) with the same constants and
 * clamp-to-edge borders; only the sharpener is an approximation. The preview bitmap is loaded at
 * screen scale, so the passes stay cheap, and each pass writes a fresh buffer (no read-after-write
 * hazards between neighbours).
 */
class ImageFiltersTransformation(
    private val sharpening: Float,
    private val vibrance: Float = 0f,
    private val deband: Float = 0f,
    private val denoise: Float = 0f,
    private val lineDarken: Boolean = false,
    private val binarize: Float = 0f,
    private val lineThin: Boolean = false,
) : Transformation() {

    override val cacheKey: String =
        "img_filters_s${sharpening}_v${vibrance}_db${deband}_dn${denoise}_ld${lineDarken}_lt${lineThin}_bw${binarize}_v12"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val doSharpen = sharpening > ON
        val doVibrance = vibrance != 0f
        val doDeband = deband > ON
        val doDenoise = denoise > ON
        val doBinarize = binarize > ON
        if (!doSharpen && !doVibrance && !doDeband && !doDenoise && !lineDarken && !lineThin && !doBinarize) return input
        return cpuSemaphore.withPermit {
            process(input, doSharpen, doVibrance, doDeband, doDenoise, doBinarize)
        }
    }

    /**
     * Always copies [input] — even when it is already ARGB_8888 and mutable. Coil
     * deliberately hands transformations mutable bitmaps for in-place editing, but here
     * [input] is *also* the same object held by the caller and bound directly to an
     * ImageView (see [ColorFilterConfigActivity]'s `sourceBitmap`). Mutating it in place
     * would race the main thread's concurrent rendering of that exact Bitmap and corrupt
     * it permanently for every subsequent preview render. A copy is the only safe option.
     */
    private fun process(
        input: Bitmap,
        doSharpen: Boolean,
        doVibrance: Boolean,
        doDeband: Boolean,
        doDenoise: Boolean,
        doBinarize: Boolean,
    ): Bitmap {
        val w = input.width
        val h = input.height
        if (w < 3 || h < 3) return input

        val working = input.copy(Bitmap.Config.ARGB_8888, true)
        var px = IntArray(w * h)
        working.getPixels(px, 0, w, 0, 0, w, h)

        if (doDeband) px = debandPass(px, w, h, deband.coerceIn(0f, 1f))
        if (doDenoise || lineDarken || lineThin) px = enhancePass(px, w, h, doDenoise, denoise.coerceIn(0f, 1f), lineDarken, lineThin)
        if (doSharpen || doVibrance) px = sharpenVibrancePass(px, w, h, doSharpen, doVibrance)
        if (doBinarize) px = binarizePass(px, w, h, binarize.coerceIn(0f, 1f))

        working.setPixels(px, 0, w, 0, 0, w, h)
        return working
    }

    // ── Deband (deband.frag) ────────────────────────────────────────────────────

    private fun debandPass(src: IntArray, w: Int, h: Int, intensity: Float): IntArray {
        val out = IntArray(w * h)
        val range = 1f + intensity * 3f
        val threshold = intensity * 64f / 255f
        val grain = intensity * 32f / 255f
        val spread = max(range - 1f, 0f)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = src[idx]
                val dist = floor(1f + hash(x.toFloat(), y.toFloat()) * spread + 0.5f).toInt()
                val xl = max(x - dist, 0)
                val xr = min(x + dist, w - 1)
                val yt = max(y - dist, 0)
                val yb = min(y + dist, h - 1)
                val p0 = src[yt * w + xl]
                val p1 = src[yt * w + xr]
                val p2 = src[yb * w + xl]
                val p3 = src[yb * w + xr]
                val cr = red(c)
                val cg = green(c)
                val cb = blue(c)
                val ar = (red(p0) + red(p1) + red(p2) + red(p3)) * 0.25f
                val ag = (green(p0) + green(p1) + green(p2) + green(p3)) * 0.25f
                val ab = (blue(p0) + blue(p1) + blue(p2) + blue(p3)) * 0.25f
                val maxDiff = max(abs(cr - ar), max(abs(cg - ag), abs(cb - ab)))
                var r = cr
                var g = cg
                var b = cb
                if (maxDiff <= threshold) {
                    r = ar
                    g = ag
                    b = ab
                }
                val fx = x.toFloat()
                val fy = y.toFloat()
                r += (hash(fx + 0.37f, fy + 17.1f) - 0.5f) * grain
                g += (hash(fx + 91.7f, fy + 53.9f) - 0.5f) * grain
                b += (hash(fx + 173.3f, fy + 7.7f) - 0.5f) * grain
                out[idx] = pack(c, r, g, b)
            }
        }
        return out
    }

    // ── Denoise (3x3 bilateral) + line darken (manga_enhance.frag) ───────────────

    private fun enhancePass(
        src: IntArray,
        w: Int,
        h: Int,
        doDenoise: Boolean,
        strength: Float,
        doDarken: Boolean,
        doThin: Boolean,
    ): IntArray {
        val out = IntArray(w * h)
        val warped = FloatArray(3)
        // Neighbour slots 0..8 in raster order (4 is the centre), reused for every pixel.
        val nr = FloatArray(9)
        val ng = FloatArray(9)
        val nb = FloatArray(9)
        val nl = FloatArray(9)
        val sigmaR = 0.03f + (0.25f - 0.03f) * strength
        val invTwoSigmaR2 = 1f / (2f * sigmaR * sigmaR)
        for (y in 0 until h) {
            val y0 = max(y - 1, 0) * w
            val y1 = y * w
            val y2 = min(y + 1, h - 1) * w
            for (x in 0 until w) {
                val x0 = max(x - 1, 0)
                val x2 = min(x + 1, w - 1)
                loadNeighbour(src[y0 + x0], 0, nr, ng, nb, nl)
                loadNeighbour(src[y0 + x], 1, nr, ng, nb, nl)
                loadNeighbour(src[y0 + x2], 2, nr, ng, nb, nl)
                loadNeighbour(src[y1 + x0], 3, nr, ng, nb, nl)
                loadNeighbour(src[y1 + x], 4, nr, ng, nb, nl)
                loadNeighbour(src[y1 + x2], 5, nr, ng, nb, nl)
                loadNeighbour(src[y2 + x0], 6, nr, ng, nb, nl)
                loadNeighbour(src[y2 + x], 7, nr, ng, nb, nl)
                loadNeighbour(src[y2 + x2], 8, nr, ng, nb, nl)

                var r = nr[4]
                var g = ng[4]
                var b = nb[4]
                if (doDenoise) {
                    var aR = r
                    var aG = g
                    var aB = b
                    var wSum = 1f
                    for (i in 0 until 9) {
                        if (i == 4) continue
                        val spatial = if (i % 2 == 1) SPATIAL_W_ORTHO else SPATIAL_W_DIAG
                        val d = nl[i] - nl[4]
                        val wt = spatial * exp(-(d * d) * invTwoSigmaR2)
                        aR += nr[i] * wt
                        aG += ng[i] * wt
                        aB += nb[i] * wt
                        wSum += wt
                    }
                    r = aR / wSum
                    g = aG / wSum
                    b = aB / wSum
                }
                if (doDarken) {
                    val lumaC = LUMA_R * r + LUMA_G * g + LUMA_B * b
                    var minLuma = nl[0]
                    for (i in 1 until 9) {
                        if (i != 4) minLuma = min(minLuma, nl[i])
                    }
                    // The centre is included: an isolated dark pixel must not be brightened.
                    val target = min(minLuma, lumaC)
                    if (lumaC < 0.6f) {
                        val darkenFactor = smoothstep(0f, 0.6f, lumaC)
                        val mixAmount = (1f - darkenFactor) * 0.35f
                        val scale = 1f + (target / (lumaC + 0.001f) - 1f) * mixAmount
                        r *= scale
                        g *= scale
                        b *= scale
                    }
                }
                if (doThin) {
                    // Same as the shader: the Sobel gradient of the 3x3 luma points from a dark line to the paper;
                    // the pixel takes the colour 0.6 px further that way (Anime4K "Thin"), weighted by edge strength.
                    val gx = (nl[2] + 2f * nl[5] + nl[8]) - (nl[0] + 2f * nl[3] + nl[6])
                    val gy = (nl[6] + 2f * nl[7] + nl[8]) - (nl[0] + 2f * nl[1] + nl[2])
                    val mag = sqrt(gx * gx + gy * gy)
                    val edge = smoothstep(0.3f, 1.5f, mag)
                    if (edge > 0f) {
                        sampleBilinear(src, w, h, x + gx / mag * 0.6f, y + gy / mag * 0.6f, warped)
                        r += (warped[0] - r) * edge
                        g += (warped[1] - g) * edge
                        b += (warped[2] - b) * edge
                    }
                }
                out[y1 + x] = pack(src[y1 + x], r, g, b)
            }
        }
        return out
    }

    /** Bilinear read of [src] at pixel position ([fx], [fy]), edges clamped; writes r, g, b (0..1) into [out]. */
    private fun sampleBilinear(src: IntArray, w: Int, h: Int, fx: Float, fy: Float, out: FloatArray) {
        val cx = fx.coerceIn(0f, (w - 1).toFloat())
        val cy = fy.coerceIn(0f, (h - 1).toFloat())
        val x0 = cx.toInt()
        val y0 = cy.toInt()
        val x1 = min(x0 + 1, w - 1)
        val y1 = min(y0 + 1, h - 1)
        val tx = cx - x0
        val ty = cy - y0
        val p00 = src[y0 * w + x0]
        val p10 = src[y0 * w + x1]
        val p01 = src[y1 * w + x0]
        val p11 = src[y1 * w + x1]
        val w00 = (1f - tx) * (1f - ty)
        val w10 = tx * (1f - ty)
        val w01 = (1f - tx) * ty
        val w11 = tx * ty
        out[0] = red(p00) * w00 + red(p10) * w10 + red(p01) * w01 + red(p11) * w11
        out[1] = green(p00) * w00 + green(p10) * w10 + green(p01) * w01 + green(p11) * w11
        out[2] = blue(p00) * w00 + blue(p10) * w10 + blue(p01) * w01 + blue(p11) * w11
    }

    private fun loadNeighbour(p: Int, i: Int, nr: FloatArray, ng: FloatArray, nb: FloatArray, nl: FloatArray) {
        val r = red(p)
        val g = green(p)
        val b = blue(p)
        nr[i] = r
        ng[i] = g
        nb[i] = b
        nl[i] = LUMA_R * r + LUMA_G * g + LUMA_B * b
    }

    // ── Sharpen (generic USM stand-in) + vibrance ───────────────────────────────

    private fun sharpenVibrancePass(src: IntArray, w: Int, h: Int, doSharpen: Boolean, doVibrance: Boolean): IntArray {
        val k = if (doSharpen) kernelStrength(sharpening) else 0f
        // When sharpening is active, write to a separate buffer to avoid corrupt neighbours.
        val out = if (doSharpen) IntArray(w * h) else src

        for (y in 0 until h) {
            val rowStart = y * w
            val hasAbove = y > 0
            val hasBelow = y < h - 1
            for (x in 0 until w) {
                val idx = rowStart + x
                val px = src[idx]
                var r: Int
                var g: Int
                var b: Int

                if (doSharpen && x > 0 && x < w - 1 && hasAbove && hasBelow) {
                    val top = src[idx - w]
                    val bottom = src[idx + w]
                    val left = src[idx - 1]
                    val right = src[idx + 1]
                    val cr = (px shr 16) and 0xFF
                    val cg = (px shr 8) and 0xFF
                    val cb = px and 0xFF
                    val tr = (top shr 16) and 0xFF
                    val tg = (top shr 8) and 0xFF
                    val tb = top and 0xFF
                    val br = (bottom shr 16) and 0xFF
                    val bg = (bottom shr 8) and 0xFF
                    val bb = bottom and 0xFF
                    val lr = (left shr 16) and 0xFF
                    val lg = (left shr 8) and 0xFF
                    val lb = left and 0xFF
                    val rr = (right shr 16) and 0xFF
                    val rg = (right shr 8) and 0xFF
                    val rb = right and 0xFF
                    r = sharpenChannel(cr, tr, br, lr, rr, k)
                    g = sharpenChannel(cg, tg, bg, lg, rg, k)
                    b = sharpenChannel(cb, tb, bb, lb, rb, k)
                } else {
                    r = (px shr 16) and 0xFF
                    g = (px shr 8) and 0xFF
                    b = px and 0xFF
                }

                if (doVibrance) {
                    val factor = vibranceFactor(r, g, b, vibrance)
                    if (factor != 1f) {
                        val luma = 0.212656f * r + 0.715158f * g + 0.072186f * b
                        r = clamp255(luma + (r - luma) * factor)
                        g = clamp255(luma + (g - luma) * factor)
                        b = clamp255(luma + (b - luma) * factor)
                    }
                }

                out[idx] = (px and ALPHA_MASK) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    // ── Binarize (binarize.frag) ─────────────────────────────────────────────────

    private fun binarizePass(src: IntArray, w: Int, h: Int, strength: Float): IntArray {
        val out = IntArray(w * h)
        val radius = BINARIZE_RADIUS_PX
        for (y in 0 until h) {
            val yt = max(y - radius, 0) * w
            val ym = y * w
            val yb = min(y + radius, h - 1) * w
            for (x in 0 until w) {
                val xl = max(x - radius, 0)
                val xr = min(x + radius, w - 1)
                val c = src[ym + x]
                val l = binLuma(c)
                val l1 = binLuma(src[ym + xl])
                val l2 = binLuma(src[ym + xr])
                val l3 = binLuma(src[yt + x])
                val l4 = binLuma(src[yb + x])
                val l5 = binLuma(src[yt + xl])
                val l6 = binLuma(src[yt + xr])
                val l7 = binLuma(src[yb + xl])
                val l8 = binLuma(src[yb + xr])
                val mn = min(l, min(min(min(l1, l2), min(l3, l4)), min(min(l5, l6), min(l7, l8))))
                val mx = max(l, max(max(max(l1, l2), max(l3, l4)), max(max(l5, l6), max(l7, l8))))
                val mean = (l + l1 + l2 + l3 + l4 + l5 + l6 + l7 + l8) / 9f
                val threshold = FIXED_THRESHOLD +
                    (mean - FIXED_THRESHOLD) * smoothstep(LOW_CONTRAST, LOW_CONTRAST + 0.1f, mx - mn)
                val bw = smoothstep(threshold - SOFT, threshold + SOFT, l)
                out[ym + x] = pack(
                    c,
                    red(c) + (bw - red(c)) * strength,
                    green(c) + (bw - green(c)) * strength,
                    blue(c) + (bw - blue(c)) * strength,
                )
            }
        }
        return out
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is ImageFiltersTransformation &&
            sharpening == other.sharpening &&
            vibrance == other.vibrance &&
            deband == other.deband &&
            denoise == other.denoise &&
            lineDarken == other.lineDarken &&
            lineThin == other.lineThin &&
            binarize == other.binarize
    }

    override fun hashCode(): Int {
        var result = sharpening.hashCode()
        result = 31 * result + vibrance.hashCode()
        result = 31 * result + deband.hashCode()
        result = 31 * result + denoise.hashCode()
        result = 31 * result + lineDarken.hashCode()
        result = 31 * result + lineThin.hashCode()
        result = 31 * result + binarize.hashCode()
        return result
    }

    private companion object {
        private val cpuSemaphore = Semaphore(1)
        private const val ALPHA_MASK = 0xFF000000.toInt()

        /** Below this a filter counts as off (same threshold the reader uses). */
        private const val ON = 0.01f
        private const val SPATIAL_W_ORTHO = 0.4578334f // exp(-1 / (2 * 0.8^2))
        private const val SPATIAL_W_DIAG = 0.2096114f // exp(-2 / (2 * 0.8^2))
        private const val LUMA_R = 0.299f
        private const val LUMA_G = 0.587f
        private const val LUMA_B = 0.114f
        private const val BINARIZE_RADIUS_PX = 3
        private const val LOW_CONTRAST = 0.15f
        private const val FIXED_THRESHOLD = 0.5f
        private const val SOFT = 0.02f

        private fun red(p: Int): Float = ((p shr 16) and 0xFF) / 255f

        private fun green(p: Int): Float = ((p shr 8) and 0xFF) / 255f

        private fun blue(p: Int): Float = (p and 0xFF) / 255f

        private fun binLuma(p: Int): Float = 0.2126f * red(p) + 0.7152f * green(p) + 0.0722f * blue(p)

        private fun pack(original: Int, r: Float, g: Float, b: Float): Int = (original and ALPHA_MASK) or (clamp255(r * 255f) shl 16) or (clamp255(g * 255f) shl 8) or clamp255(b * 255f)

        private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun fract(v: Float): Float = v - floor(v)

        /** Same single-iteration hash as deband.frag (Dave Hoskins style), so the grain pattern matches. */
        private fun hash(x: Float, y: Float): Float {
            var a = fract(x * 0.1031f)
            var b = fract(y * 0.1031f)
            var c = a
            val d = a * (b + 33.33f) + b * (c + 33.33f) + c * (a + 33.33f)
            a += d
            b += d
            c += d
            return fract((a + b) * c)
        }

        private fun clamp255(v: Float): Int = when {
            v <= 0f -> 0
            v >= 255f -> 255
            else -> (v + 0.5f).toInt()
        }

        /** USM-style sharpening kernel strength mapped from [0,1] to [1.5, 4.0]. */
        private fun kernelStrength(s: Float): Float = 1.5f + s * 2.5f

        /** 5-tap cross USM: centre - (average of 4 orthogonal neighbours) * k. */
        private fun sharpenChannel(c: Int, t: Int, b: Int, l: Int, r: Int, k: Float): Int {
            val laplacian = (4 * c - t - b - l - r).toFloat()
            return clamp255(c + laplacian * k / 4f)
        }

        /**
         * Per-pixel vibrance factor: boosts muted colors (low saturation) more than vivid ones.
         * Returns 1.0 when color is perfectly neutral (no-op branch in the hot loop). Same shape
         * as the real SweetFX/CeeJay.dk formula used by the GPU shader — `1 + coeff*(1-sat)` for
         * coeff >= 0, which is the only range this UI's slider allows (0..1).
         */
        private fun vibranceFactor(r: Int, g: Int, b: Int, vibrance: Float): Float {
            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC
            return 1f + vibrance * (1f - sat)
        }
    }
}
