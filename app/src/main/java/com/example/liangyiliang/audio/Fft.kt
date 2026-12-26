package com.example.liangyiliang.audio

import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * 快速傅里叶变换：自实现的基二原地算法（不引入第三方库）。
 */
object Fft {

    /** 原地计算，长度必须为 2 的幂。 */
    fun transform(re: FloatArray, im: FloatArray) {
        val n = re.size
        if (n <= 1 || n and (n - 1) != 0) throw IllegalArgumentException("长度必须是 2 的幂")
        if (im.size != n) throw IllegalArgumentException("实部与虚部长度不一致")

        // 位反转置换
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }

        // 蝶形运算
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wRe = cos(angle)
            val wIm = kotlin.math.sin(angle)
            var start = 0
            while (start < n) {
                var curRe = 1.0
                var curIm = 0.0
                for (k in 0 until len / 2) {
                    val i0 = start + k
                    val i1 = i0 + len / 2
                    val uRe = re[i0].toDouble()
                    val uIm = im[i0].toDouble()
                    val vRe = re[i1] * curRe - im[i1] * curIm
                    val vIm = re[i1] * curIm + im[i1] * curRe
                    re[i0] = (uRe + vRe).toFloat()
                    im[i0] = (uIm + vIm).toFloat()
                    re[i1] = (uRe - vRe).toFloat()
                    im[i1] = (uIm - vIm).toFloat()

                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                start += len
            }
            len = len shl 1
        }
    }

    /** 汉宁窗 */
    fun hannWindow(size: Int): FloatArray = FloatArray(size) { i ->
        (0.5 - 0.5 * cos(2.0 * PI * i / (size - 1))).toFloat()
    }

    /** 归一化幅度谱，长度 n/2。 */
    fun magnitudes(re: FloatArray, im: FloatArray, out: FloatArray) {
        val half = re.size / 2
        for (i in 0 until half) {
            out[i] = (2.0 * sqrt((re[i] * re[i] + im[i] * im[i]).toDouble()) / re.size).toFloat()
        }
    }
}
