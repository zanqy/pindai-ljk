package com.sman3pb.pindailjk

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Point
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

object LjkSpec {
    const val W = 1241
    const val H = 1754
    const val PX_PER_MM = 150f / 25.4f
    const val TEMPLATE_ID = "LJK35-V1"

    val blockX = floatArrayOf(15f, 77.5f, 140f)
    const val noW = 9f
    const val blockW = 55f
    const val rowTop = 75.5f
    const val rowPitch = 9.25f
    val numRows = intArrayOf(15, 15, 5)

    // Bounding box of the actual black QR symbol inside the 20 mm QR widget
    // on the template PNG (1241 x 1754 px at 150 dpi).
    val qrCorners = floatArrayOf(1067f, 87f, 1152f, 87f, 1152f, 172f, 1067f, 172f)

    // Outer box of the 20 mm QR widget (including its quiet zone). ML Kit can
    // report corners at either the symbol edge or the widget edge depending on
    // the detector, so the reader scores both mappings against the template.
    val qrWidgetCorners = floatArrayOf(
        178f * PX_PER_MM, 12f * PX_PER_MM,
        198f * PX_PER_MM, 12f * PX_PER_MM,
        198f * PX_PER_MM, 32f * PX_PER_MM,
        178f * PX_PER_MM, 32f * PX_PER_MM,
    )

    fun blockOf(q: Int) = when {
        q <= 15 -> 0
        q <= 30 -> 1
        else -> 2
    }

    fun rowInBlock(q: Int) = when (blockOf(q)) {
        0 -> q - 1
        1 -> q - 16
        else -> q - 31
    }

    fun cellCenterMm(q: Int, option: Int): Pair<Float, Float> {
        val b = blockOf(q)
        val optW = (blockW - noW) / 5f
        val cx = blockX[b] + noW + (option + 0.5f) * optW
        val cy = rowTop + (rowInBlock(q) + 0.5f) * rowPitch
        return cx to cy
    }
}

sealed class ReadOutcome {
    data class Ok(
        val answers: List<Int?>,
        val pending: List<Int>,
        val crops: Map<Int, Bitmap>,
        val canonical: Bitmap,
    ) : ReadOutcome()

    data class Error(val message: String) : ReadOutcome()
}

object LjkReader {
    private const val STRONG = 0.018f
    private const val WEAK = 0.007f

    suspend fun read(source: Bitmap, templateIn: Bitmap): ReadOutcome = withContext(Dispatchers.Default) {
        val template = if (templateIn.width == LjkSpec.W && templateIn.height == LjkSpec.H) {
            templateIn
        } else {
            Bitmap.createScaledBitmap(templateIn, LjkSpec.W, LjkSpec.H, true)
        }

        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        val hit = try {
            findQr(scanner, source)
        } catch (_: Exception) {
            null
        } finally {
            scanner.close()
        }
        if (hit == null) {
            return@withContext ReadOutcome.Error("QR posisi tidak terbaca. Pastikan QR di kanan atas terlihat jelas dan memakai template LJK35-V1.")
        }

        val points: Array<Point> = hit.points
        if (points.size < 4) {
            return@withContext ReadOutcome.Error("Sudut QR tidak lengkap. Potret ulang dengan seluruh lembar terlihat.")
        }

        val src = FloatArray(8)
        for (i in 0 until 4) {
            src[i * 2] = points[i].x.toFloat()
            src[i * 2 + 1] = points[i].y.toFloat()
        }

        val bestDest = findBestTransform(source, src, template)
            ?: return@withContext ReadOutcome.Error("Lembar tidak bisa diluruskan. Coba potret ulang dengan lembar lebih tegak.")

        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, bestDest, 0, 4)) {
            return@withContext ReadOutcome.Error("Lembar tidak bisa diluruskan. Coba potret ulang.")
        }

        val canonical = Bitmap.createBitmap(LjkSpec.W, LjkSpec.H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canonical)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

        val capGray = gray(canonical)
        val tplGray = gray(template)
        val tplDark = BooleanArray(LjkSpec.W * LjkSpec.H) { tplGray[it] < 150 }
        val tplDilated = dilate(tplDark, LjkSpec.W, LjkSpec.H, 2)

        val answers = MutableList<Int?>(35) { null }
        val pending = mutableListOf<Int>()
        val crops = mutableMapOf<Int, Bitmap>()

        val half = (4.0f * LjkSpec.PX_PER_MM).roundToInt()
        val side = half * 2

        for (q in 1..35) {
            val ratios = FloatArray(5)
            for (opt in 0 until 5) {
                val (cxMm, cyMm) = LjkSpec.cellCenterMm(q, opt)
                val cx = (cxMm * LjkSpec.PX_PER_MM).roundToInt()
                val cy = (cyMm * LjkSpec.PX_PER_MM).roundToInt()
                val x0 = cx - half
                val y0 = cy - half

                val hist = IntArray(256)
                for (yy in 0 until side) {
                    val row = (y0 + yy) * LjkSpec.W
                    for (xx in 0 until side) {
                        val v = capGray[row + x0 + xx]
                        hist[v]++
                    }
                }
                val threshold = otsu(hist, side * side)
                val capDark = BooleanArray(side * side)
                for (yy in 0 until side) {
                    val row = (y0 + yy) * LjkSpec.W
                    for (xx in 0 until side) {
                        capDark[yy * side + xx] = capGray[row + x0 + xx] < threshold
                    }
                }

                var bestOverlap = -1
                var bestDx = 0
                var bestDy = 0
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        var overlap = 0
                        for (yy in 0 until side) {
                            val row = (y0 + yy + dy) * LjkSpec.W
                            for (xx in 0 until side) {
                                if (capDark[yy * side + xx] && tplDark[row + x0 + xx + dx]) overlap++
                            }
                        }
                        if (overlap > bestOverlap) {
                            bestOverlap = overlap
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }

                var extra = 0
                for (yy in 0 until side) {
                    val row = (y0 + yy + bestDy) * LjkSpec.W
                    for (xx in 0 until side) {
                        if (capDark[yy * side + xx] && !tplDilated[row + x0 + xx + bestDx]) extra++
                    }
                }
                ratios[opt] = extra.toFloat() / (side * side)
            }

            val strong = (0 until 5).filter { ratios[it] >= STRONG }
            val weak = (0 until 5).filter { ratios[it] >= WEAK }

            val answer: Int?
            val flag: Boolean
            when {
                strong.size == 1 && weak.size == 1 -> {
                    answer = strong[0]
                    flag = false
                }
                strong.size == 1 && weak.size > 1 -> {
                    answer = strong[0]
                    flag = true
                }
                strong.size >= 2 -> {
                    answer = null
                    flag = true
                }
                strong.isEmpty() && weak.size == 1 -> {
                    answer = weak[0]
                    flag = true
                }
                weak.isEmpty() -> {
                    answer = null
                    flag = true
                }
                else -> {
                    answer = null
                    flag = true
                }
            }
            answers[q - 1] = answer
            if (flag) {
                pending.add(q)
                val b = LjkSpec.blockOf(q)
                val cyMm = LjkSpec.rowTop + (LjkSpec.rowInBlock(q) + 0.5f) * LjkSpec.rowPitch
                val left = ((LjkSpec.blockX[b] - 2f) * LjkSpec.PX_PER_MM).roundToInt().coerceIn(0, LjkSpec.W - 1)
                val top = ((cyMm - 5.5f) * LjkSpec.PX_PER_MM).roundToInt().coerceIn(0, LjkSpec.H - 1)
                val width = ((LjkSpec.blockW + 4f) * LjkSpec.PX_PER_MM).roundToInt().coerceAtMost(LjkSpec.W - left)
                val height = (11f * LjkSpec.PX_PER_MM).roundToInt().coerceAtMost(LjkSpec.H - top)
                crops[q] = Bitmap.createBitmap(canonical, left, top, width, height)
            }
        }

        ReadOutcome.Ok(answers, pending, crops, canonical)
    }

    private data class QrHit(val value: String, val points: Array<Point>)

    private suspend fun findQr(scanner: BarcodeScanner, source: Bitmap): QrHit? {
        scanMatching(scanner, source, 0f, 0f, 1f)?.let { return it }
        val w = source.width
        val h = source.height
        // QR ada di kanan atas lembar. Crop area itu lalu perbesar supaya QR kecil
        // masih punya cukup piksel untuk ML Kit.
        val x0 = (w * 0.42f).toInt().coerceIn(0, w - 1)
        val y0 = 0
        val cw = (w - x0).coerceAtLeast(1)
        val ch = (h * 0.68f).toInt().coerceAtLeast(1)
        val crop = Bitmap.createBitmap(source, x0, y0, cw, ch)
        val scale = if (maxOf(cw, ch) < 1300) 2 else 1
        val scanBitmap = if (scale > 1) Bitmap.createScaledBitmap(crop, cw * scale, ch * scale, true) else crop
        scanMatching(scanner, scanBitmap, x0.toFloat(), y0.toFloat(), scale.toFloat())?.let { return it }
        return null
    }

    private suspend fun scanMatching(
        scanner: BarcodeScanner,
        bitmap: Bitmap,
        ox: Float,
        oy: Float,
        scale: Float,
    ): QrHit? {
        val barcodes = try {
            Tasks.await(scanner.process(InputImage.fromBitmap(bitmap, 0)))
        } catch (_: Exception) {
            return null
        }
        val matching = barcodes.filter { it.rawValue?.startsWith(LjkSpec.TEMPLATE_ID) == true }
        val preferred = matching.firstOrNull {
            it.rawValue == "LJK35-V1|POS" || it.rawValue?.endsWith("|TR") == true
        } ?: matching.firstOrNull() ?: return null
        val pts = preferred.cornerPoints ?: return null
        if (pts.size < 4) return null
        val mapped = Array(4) { i ->
            Point(
                (pts[i].x.toFloat() / scale + ox).toInt(),
                (pts[i].y.toFloat() / scale + oy).toInt(),
            )
        }
        return QrHit(preferred.rawValue ?: "", mapped)
    }

    private fun findBestTransform(source: Bitmap, src: FloatArray, template: Bitmap): FloatArray? {
        val sw = 310
        val sh = 438
        val tplSmall = Bitmap.createScaledBitmap(template, sw, sh, true)
        val tplGray = gray(tplSmall)
        val sx = sw.toFloat() / LjkSpec.W
        val sy = sh.toFloat() / LjkSpec.H
        val bases = listOf(LjkSpec.qrCorners, LjkSpec.qrWidgetCorners)
        var bestScore = -Float.MAX_VALUE
        var bestDest: FloatArray? = null
        for (base in bases) {
            // ML Kit returns corners clockwise from top-left; allow cyclic
            // rotation for a sheet photographed sideways, but do not allow
            // mirror/crossed corner orders that can win on tiny QR codes.
            for (rot in 0..3) {
                val dstSmall = FloatArray(8)
                val dstFull = FloatArray(8)
                for (i in 0..3) {
                    val j = (i + rot) % 4
                    dstFull[i * 2] = base[j * 2]
                    dstFull[i * 2 + 1] = base[j * 2 + 1]
                    dstSmall[i * 2] = base[j * 2] * sx
                    dstSmall[i * 2 + 1] = base[j * 2 + 1] * sy
                }
                val m = Matrix()
                if (!m.setPolyToPoly(src, 0, dstSmall, 0, 4)) continue
                val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
                val cv = Canvas(small)
                cv.drawColor(Color.WHITE)
                cv.drawBitmap(source, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                val g = gray(small)
                var darkSum = 0L
                var darkN = 0L
                var lightSum = 0L
                var lightN = 0L
                for (i in g.indices) {
                    val darkness = 255 - g[i]
                    if (tplGray[i] < 160) {
                        darkSum += darkness
                        darkN++
                    } else if (tplGray[i] > 220) {
                        lightSum += darkness
                        lightN++
                    }
                }
                if (darkN == 0L || lightN == 0L) continue
                val score = darkSum.toFloat() / darkN - lightSum.toFloat() / lightN
                if (score > bestScore) {
                    bestScore = score
                    bestDest = dstFull
                }
            }
        }
        return bestDest
    }

    private fun gray(bitmap: Bitmap): IntArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xff
            val g = (c shr 8) and 0xff
            val b = c and 0xff
            out[i] = (r * 77 + g * 150 + b * 29) shr 8
        }
        return out
    }

    private fun dilate(mask: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            var last = -99999
            for (x in 0 until w) {
                if (mask[y * w + x]) last = x
                if (x - last <= r) tmp[y * w + x] = true
            }
            last = 99999
            for (x in w - 1 downTo 0) {
                if (mask[y * w + x]) last = x
                if (last - x <= r) tmp[y * w + x] = true
            }
        }
        for (x in 0 until w) {
            var last = -99999
            for (y in 0 until h) {
                if (tmp[y * w + x]) last = y
                if (y - last <= r) out[y * w + x] = true
            }
            last = 99999
            for (y in h - 1 downTo 0) {
                if (tmp[y * w + x]) last = y
                if (last - y <= r) out[y * w + x] = true
            }
        }
        return out
    }

    private fun otsu(hist: IntArray, total: Int): Int {
        var sum = 0.0
        for (i in 0..255) sum += i.toDouble() * hist[i]
        var sumB = 0.0
        var wB = 0
        var best = -1.0
        var threshold = 127
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                threshold = t
            }
        }
        return threshold.coerceIn(60, 210)
    }
}
