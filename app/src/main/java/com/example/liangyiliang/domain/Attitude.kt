package com.example.liangyiliang.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * 姿态解算：不依赖 SensorManager.getRotationMatrix，由加速度计与磁力计直接求解。
 *
 * 思路：加速度计给出「天顶」方向，磁力计与天顶叉乘得到「东」，再叉乘回「北」，
 * 于是得到设备坐标系下的东-北-天正交基；把设备自身的朝向投影到该基上即可读出方位角。
 */
object Attitude {

    /** 双轴倾角：返回 [横向倾角, 纵向倾角]，单位度。设备平放时为 0。 */
    fun tiltDegrees(accel: FloatArray): FloatArray {
        val ax = accel[0].toDouble()
        val ay = accel[1].toDouble()
        val az = accel[2].toDouble()
        val tiltX = Math.toDegrees(atan2(ax, sqrt(ay * ay + az * az)))
        val tiltY = Math.toDegrees(atan2(ay, sqrt(ax * ax + az * az)))
        return floatArrayOf(tiltX.toFloat(), tiltY.toFloat())
    }

    /**
     * 方位角，0 度为北、90 度为东。手机接近竖直时自动改用背面朝向作为参考方向。
     * 磁场与重力方向共线时返回 NaN（此时无法解算，应提示校准）。
     */
    fun headingDegrees(accel: FloatArray, mag: FloatArray): Float {
        val g = normalize(accel) ?: return Float.NaN
        val m = normalize(mag) ?: return Float.NaN

        // 东 = 磁北 × 天顶
        var ex = m[1] * g[2] - m[2] * g[1]
        var ey = m[2] * g[0] - m[0] * g[2]
        var ez = m[0] * g[1] - m[1] * g[0]
        val eLen = sqrt(ex * ex + ey * ey + ez * ez)
        if (eLen < 1e-3) return Float.NaN
        ex /= eLen; ey /= eLen; ez /= eLen

        // 北 = 天顶 × 东
        val nx = g[1] * ez - g[2] * ey
        val ny = g[2] * ex - g[0] * ez
        val nz = g[0] * ey - g[1] * ex

        // 设备朝向：平放时取手机顶端（+Y），接近竖直时取背面（-Z）
        val upDotY = g[1].toDouble()
        var fx: Double
        var fy: Double
        var fz: Double
        if (abs(upDotY) > 0.94) {
            val d = -g[2].toDouble()
            fx = -d * g[0]; fy = -d * g[1]; fz = -1.0 - d * g[2]
        } else {
            fx = -upDotY * g[0]; fy = 1.0 - upDotY * g[1]; fz = -upDotY * g[2]
        }
        val fLen = sqrt(fx * fx + fy * fy + fz * fz)
        if (fLen < 1e-3) return Float.NaN
        fx /= fLen; fy /= fLen; fz /= fLen

        val east = fx * ex + fy * ey + fz * ez
        val north = fx * nx + fy * ny + fz * nz
        var azimuth = Math.toDegrees(atan2(east, north))
        if (azimuth < 0) azimuth += 360.0
        return azimuth.toFloat()
    }

    /** 磁场总强度，单位微特斯拉。地球表面通常在 25 至 65 之间。 */
    fun fieldStrength(mag: FloatArray): Float =
        sqrt(mag[0] * mag[0] + mag[1] * mag[1] + mag[2] * mag[2])

    /** 圆形滤波：避免 359 度与 1 度之间跳变，用 sin/cos 加权后回算角度。 */
    fun smoothHeading(previous: Float, current: Float, factor: Float = 0.18f): Float {
        if (previous.isNaN()) return current
        if (current.isNaN()) return previous
        val p = Math.toRadians(previous.toDouble())
        val c = Math.toRadians(current.toDouble())
        val sx = (1 - factor) * kotlin.math.sin(p) + factor * kotlin.math.sin(c)
        val cx = (1 - factor) * kotlin.math.cos(p) + factor * kotlin.math.cos(c)
        var deg = Math.toDegrees(atan2(sx, cx))
        if (deg < 0) deg += 360.0
        return deg.toFloat()
    }

    private fun normalize(v: FloatArray): DoubleArray? {
        val x = v[0].toDouble()
        val y = v[1].toDouble()
        val z = v[2].toDouble()
        val len = sqrt(x * x + y * y + z * z)
        if (len < 1e-6) return null
        return doubleArrayOf(x / len, y / len, z / len)
    }
}
