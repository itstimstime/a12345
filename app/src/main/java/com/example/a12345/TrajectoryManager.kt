package com.example.a12345 // ⚠️ 務必確認這個 package 名稱正確！

import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class TrajectoryManager {
    companion object {
        private const val BIAS_COMPENSATION = 0.907f // 依據你報告的長度修正係數
    }

    private val trajectoryPoints = mutableListOf<PointF>()
    private var currentX = 0f
    private var currentY = 0f
    var totalDistance = 0f

    init {
        reset()
    }

    fun updatePosition(stepLength: Float, azimuth: Float) {
        val correctedL = stepLength * BIAS_COMPENSATION
        val deltaX = (correctedL * cos(azimuth)).toFloat()
        val deltaY = (correctedL * sin(azimuth)).toFloat()

        currentX += deltaX
        currentY += deltaY
        totalDistance += correctedL

        trajectoryPoints.add(PointF(currentX, currentY))
    }

    // 計算起點到終點的閉合誤差距離 (長度精度)
    fun getClosureErrorDistance(): Float {
        if (trajectoryPoints.size < 2) return 0f
        val first = trajectoryPoints.first()
        val last = trajectoryPoints.last()
        val dx = last.x - first.x
        val dy = last.y - first.y
        return sqrt((dx * dx + dy * dy).toDouble()).toFloat()
    }

    fun getPoints(): List<PointF> {
        return trajectoryPoints
    }

    fun reset() {
        trajectoryPoints.clear()
        currentX = 0f
        currentY = 0f
        totalDistance = 0f
        trajectoryPoints.add(PointF(0f, 0f))
    }
}