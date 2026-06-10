package com.example.a12345 // ⚠️ 請務必確認這裡的 package 名稱與你原本的一致！

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class PointD(val x: Double, val y: Double)

class MainActivity : ComponentActivity(), SensorEventListener {

    private lateinit var sensorManager: SensorManager
    // 改用線性加速度計來自己算步數
    private var linearAccelSensor: Sensor? = null
    private var rotationVectorSensor: Sensor? = null

    private var isTracking by mutableStateOf(false)
    private var currentArea by mutableStateOf(0.0)
    private var stepCount by mutableStateOf(0)
    private var debugStatus by mutableStateOf("正在檢查感測器...")

    private val pathPoints = mutableListOf<PointD>()
    private var currentX = 0.0
    private var currentY = 0.0
    private var currentAzimuth = 0f

    private val stepLength = 0.7

    // --- 自定義計步器參數 ---
    private var lastStepTime: Long = 0
    private val stepCooldownMs = 400 // 每步之間至少間隔 0.4 秒 (避免震動誤判)
    private val accelThreshold = 2.5 // 加速度判定閾值 (數值越小越敏感，可依實際狀況微調)

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            setupSensors()
        } else {
            debugStatus = "❌ 錯誤：沒有權限"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            } else {
                setupSensors()
            }
        } else {
            setupSensors()
        }

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TrackingScreen(
                        isTracking = isTracking,
                        stepCount = stepCount,
                        area = currentArea,
                        debugStatus = debugStatus,
                        onToggleTracking = { toggleTracking() }
                    )
                }
            }
        }
    }

    private fun setupSensors() {
        // 改抓 TYPE_LINEAR_ACCELERATION
        linearAccelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        rotationVectorSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)

        if (linearAccelSensor == null) {
            debugStatus = "❌ 錯誤：手機連線性加速度計都沒有"
        } else if (rotationVectorSensor == null) {
            debugStatus = "❌ 錯誤：手機缺乏旋轉向量感測器"
        } else {
            debugStatus = "✅ 感測器就緒 (使用線性加速度計步)"
        }
    }

    private fun toggleTracking() {
        if (linearAccelSensor == null || rotationVectorSensor == null) return

        if (isTracking) {
            sensorManager.unregisterListener(this)
            isTracking = false
            currentArea = calculateShoelaceArea(pathPoints)
            debugStatus = "✅ 測量結束"
        } else {
            pathPoints.clear()
            currentX = 0.0
            currentY = 0.0
            stepCount = 0
            currentArea = 0.0
            lastStepTime = System.currentTimeMillis()
            pathPoints.add(PointD(currentX, currentY))

            sensorManager.registerListener(this, linearAccelSensor, SensorManager.SENSOR_DELAY_GAME)
            sensorManager.registerListener(this, rotationVectorSensor, SensorManager.SENSOR_DELAY_GAME)

            isTracking = true
            debugStatus = "🏃 測量中... 請手持平穩並走動"
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!isTracking || event == null) return

        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                val rotationMatrix = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                val orientationValues = FloatArray(3)
                SensorManager.getOrientation(rotationMatrix, orientationValues)
                currentAzimuth = orientationValues[0]
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                // 自定義計步邏輯：計算三軸加速度向量長度
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                val magnitude = sqrt((x * x + y * y + z * z).toDouble())

                val currentTime = System.currentTimeMillis()

                // 如果加速度大於閾值，且距離上一步已經過了冷卻時間，就判定為走了一步
                if (magnitude > accelThreshold && (currentTime - lastStepTime) > stepCooldownMs) {
                    lastStepTime = currentTime
                    stepCount++

                    // 利用當前航向角推算新座標
                    currentX += stepLength * sin(currentAzimuth.toDouble())
                    currentY += stepLength * cos(currentAzimuth.toDouble())
                    pathPoints.add(PointD(currentX, currentY))

                    debugStatus = "📍 記錄點: (${String.format("%.1f", currentX)}, ${String.format("%.1f", currentY)})"
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun calculateShoelaceArea(points: List<PointD>): Double {
        val n = points.size
        if (n < 3) return 0.0

        var area = 0.0
        for (i in 0 until n) {
            val j = (i + 1) % n
            area += points[i].x * points[j].y
            area -= points[j].x * points[i].y
        }
        // 強制閉合：把最後一個點跟原點(0,0)連起來算
        area += points[n - 1].x * points[0].y
        area -= points[0].x * points[n - 1].y

        return abs(area) / 2.0
    }

    override fun onPause() {
        super.onPause()
        if (isTracking) {
            sensorManager.unregisterListener(this)
            isTracking = false
        }
    }
}

@Composable
fun TrackingScreen(
    isTracking: Boolean,
    stepCount: Int,
    area: Double,
    debugStatus: String,
    onToggleTracking: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = debugStatus,
            fontSize = 16.sp,
            color = if (debugStatus.contains("❌")) Color.Red else Color.DarkGray,
            modifier = Modifier.padding(bottom = 32.dp)
        )

        Text(text = "已走步數: $stepCount", fontSize = 24.sp)
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = String.format("預估面積: %.2f ㎡", area),
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(48.dp))

        Button(
            onClick = onToggleTracking,
            modifier = Modifier.fillMaxWidth(0.8f).height(56.dp)
        ) {
            Text(
                text = if (isTracking) "結束測量並計算面積" else "開始測量",
                fontSize = 18.sp
            )
        }
    }
}