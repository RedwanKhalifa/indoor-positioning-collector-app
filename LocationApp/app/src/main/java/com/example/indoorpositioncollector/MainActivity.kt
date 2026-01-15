package com.example.indoorpositioncollector

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.android.volley.toolbox.Volley
import com.google.android.gms.location.LocationServices
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var editBaseUrl: EditText
    private lateinit var editPhoneId: EditText
    private lateinit var editX: EditText
    private lateinit var editY: EditText
    private lateinit var editFloor: EditText
    private lateinit var editLabel: EditText
    private lateinit var textStatus: TextView

    private val tag = "PositionCollector"

    private val requestQueue by lazy { Volley.newRequestQueue(this) }

    // Sensors
    private lateinit var sensorManager: SensorManager
    private var accelSamples = mutableListOf<FloatArray>()
    private var gyroSamples = mutableListOf<FloatArray>()
    private var magSamples = mutableListOf<FloatArray>()
    private var baroSamples = mutableListOf<Float>()
    private var rotVecSamples = mutableListOf<FloatArray>()

    // BLE
    private var bleScanner: BluetoothLeScanner? = null
    private val bleResults = mutableMapOf<String, MutableList<ScanResult>>() // MAC → list of results

    // GPS
    private val fusedLocationClient by lazy {
        LocationServices.getFusedLocationProviderClient(this)
    }
    private var lastLocation: Location? = null

    private var captureStartTime: Long = 0L

    private val permissionsToRequest = mutableListOf<String>()

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val allGranted = result.values.all { it }
            if (allGranted) {
                startSnapshotCapture()
            } else {
                textStatus.text = "Status: Permissions denied."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        editBaseUrl = findViewById(R.id.editBaseUrl)
        editPhoneId = findViewById(R.id.editPhoneId)
        editX = findViewById(R.id.editX)
        editY = findViewById(R.id.editY)
        editFloor = findViewById(R.id.editFloor)
        editLabel = findViewById(R.id.editLabel)
        textStatus = findViewById(R.id.textStatus)

        // default URL – change to your own laptop IP
        editBaseUrl.setText("http://172.20.10.3:8000")

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val btManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bleScanner = btManager.adapter?.bluetoothLeScanner

        findViewById<Button>(R.id.btnSendPosition).setOnClickListener {
            prepareAndStartSnapshot()
        }
    }

    // ---- Permissions / Flow ----

    private fun prepareAndStartSnapshot() {
        textStatus.text = "Status: Preparing to capture..."
        permissionsToRequest.clear()

        // Location needed for BLE + GPS
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionsToRequest.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.BLUETOOTH_SCAN
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                permissionsToRequest.add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                permissionsToRequest.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }

        if (permissionsToRequest.isNotEmpty()) {
            permissionLauncher.launch(permissionsToRequest.toTypedArray())
        } else {
            startSnapshotCapture()
        }
    }

    // ---- Capture sensors + BLE for a short window ----

    @SuppressLint("MissingPermission")
    private fun startSnapshotCapture() {
        val baseUrl = editBaseUrl.text.toString().trim().removeSuffix("/")
        val phoneId = editPhoneId.text.toString().trim()
        val xStr = editX.text.toString().trim()
        val yStr = editY.text.toString().trim()

        if (baseUrl.isEmpty() || phoneId.isEmpty() || xStr.isEmpty() || yStr.isEmpty()) {
            textStatus.text = "Status: Fill in base URL, phone ID, X, Y."
            return
        }

        // Clear previous samples
        accelSamples.clear()
        gyroSamples.clear()
        magSamples.clear()
        baroSamples.clear()
        rotVecSamples.clear()
        bleResults.clear()
        lastLocation = null

        // Register sensors
        registerSensors()

        // Start BLE scan
        bleScanner?.startScan(bleScanCallback)

        // Start GPS (best effort)
        tryGetLastLocation()

        captureStartTime = System.currentTimeMillis()
        textStatus.text = "Status: Capturing sensors + BLE..."

        // Stop capture after ~3 seconds
        textStatus.postDelayed({
            stopSnapshotCaptureAndSend()
        }, 3000)
    }

    private fun registerSensors() {
        fun reg(type: Int) {
            sensorManager.getDefaultSensor(type)?.also {
                sensorManager.registerListener(
                    this,
                    it,
                    SensorManager.SENSOR_DELAY_GAME
                )
            }
        }

        reg(Sensor.TYPE_ACCELEROMETER)
        reg(Sensor.TYPE_GYROSCOPE)
        reg(Sensor.TYPE_MAGNETIC_FIELD)
        reg(Sensor.TYPE_PRESSURE)
        reg(Sensor.TYPE_ROTATION_VECTOR)
    }

    private fun unregisterSensors() {
        sensorManager.unregisterListener(this)
    }

    @SuppressLint("MissingPermission")
    private fun tryGetLastLocation() {
        fusedLocationClient.lastLocation
            .addOnSuccessListener { loc ->
                if (loc != null) {
                    lastLocation = loc
                }
            }
    }

    // ---- SensorEventListener ----

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                accelSamples.add(event.values.clone())
            }
            Sensor.TYPE_GYROSCOPE -> {
                gyroSamples.add(event.values.clone())
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magSamples.add(event.values.clone())
            }
            Sensor.TYPE_PRESSURE -> {
                baroSamples.add(event.values[0])
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                rotVecSamples.add(event.values.clone())
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // not used
    }

    // ---- BLE Scan Callback ----

    private val bleScanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val key = result.device.address ?: return
            val list = bleResults.getOrPut(key) { mutableListOf() }
            list.add(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (res in results) {
                val key = res.device.address ?: continue
                val list = bleResults.getOrPut(key) { mutableListOf() }
                list.add(res)
            }
        }
    }

    // ---- Stop capture and send to backend ----

    @SuppressLint("MissingPermission")
    private fun stopSnapshotCaptureAndSend() {
        unregisterSensors()
        bleScanner?.stopScan(bleScanCallback)

        val captureEndTime = System.currentTimeMillis()
        val durationSec = (captureEndTime - captureStartTime) / 1000f
        val totalAccelSamples = accelSamples.size

        val samplingRateHz =
            if (durationSec > 0 && totalAccelSamples > 0)
                (totalAccelSamples / durationSec.toDouble())
            else 0.0

        val baseUrl = editBaseUrl.text.toString().trim().removeSuffix("/")
        val phoneId = editPhoneId.text.toString().trim()
        val x = editX.text.toString().trim().toDouble()
        val y = editY.text.toString().trim().toDouble()
        val floor = editFloor.text.toString().trim().toIntOrNull()
        val label = editLabel.text.toString().trim()

        val snapshotJson = buildSnapshotJson(
            baseUrl,
            phoneId,
            x,
            y,
            floor,
            label,
            samplingRateHz
        )

        textStatus.text = "Status: Sending snapshot..."
        Log.d(tag, "Snapshot JSON: $snapshotJson")

        // 1) Send snapshot with all sensors/ble to /api/snapshot
        val snapshotUrl = "$baseUrl/api/snapshot"
        val snapshotReq = JsonObjectRequest(
            Request.Method.POST,
            snapshotUrl,
            snapshotJson,
            { resp ->
                Log.d(tag, "Snapshot success: $resp")
                textStatus.text = "Status: Snapshot saved."

                // 2) Also send simple /api/position
                sendPositionOnly(baseUrl, phoneId, x, y, floor, label)
            },
            { err ->
                Log.e(tag, "Snapshot error", err)
                textStatus.text = "Status: Snapshot error: ${err.message}"
            }
        )

        requestQueue.add(snapshotReq)
    }

    // Build JSON with everything you requested
    private fun buildSnapshotJson(
        baseUrl: String,
        phoneId: String,
        x: Double,
        y: Double,
        floor: Int?,
        label: String,
        samplingRateHz: Double
    ): JSONObject {
        val json = JSONObject()

        json.put("phone_id", phoneId)
        json.put("x", x)
        json.put("y", y)
        if (floor != null) json.put("floor", floor)
        if (label.isNotEmpty()) json.put("label", label)

        json.put("timestamp", System.currentTimeMillis())
        json.put("sampling_rate_hz", (samplingRateHz * 10.0).roundToInt() / 10.0)

        // Device / OS
        json.put("device_model", Build.MODEL ?: "unknown")
        json.put("os_version", Build.VERSION.RELEASE ?: "unknown")

        // Inertial
        val inertial = JSONObject()
        inertial.put("accelerometer", avgVector(accelSamples))
        inertial.put("gyroscope", avgVector(gyroSamples))
        inertial.put("magnetometer", avgVector(magSamples))
        inertial.put("barometer", avgScalar(baroSamples))
        json.put("inertial", inertial)

        // Orientation
        json.put("phone_orientation", buildOrientationJson())

        // GPS (best effort)
        json.put("gps", buildGpsJson())

        // Radio / BLE
        json.put("radio", buildRadioJson())

        return json
    }

    private fun avgVector(samples: List<FloatArray>): JSONObject? {
        if (samples.isEmpty()) return null
        val sum = FloatArray(3) { 0f }
        for (v in samples) {
            for (i in 0..2) {
                sum[i] += v.getOrNull(i) ?: 0f
            }
        }
        val n = samples.size.toFloat()
        val obj = JSONObject()
        obj.put("x", sum[0] / n)
        obj.put("y", sum[1] / n)
        obj.put("z", sum[2] / n)
        return obj
    }

    private fun avgScalar(samples: List<Float>): Double? {
        if (samples.isEmpty()) return null
        val sum = samples.sum()
        return sum / samples.size.toDouble()
    }

    private fun buildGpsJson(): JSONObject? {
        val loc = lastLocation ?: return null
        val obj = JSONObject()
        obj.put("lat", loc.latitude)
        obj.put("lon", loc.longitude)
        obj.put("accuracy", loc.accuracy.toDouble())
        return obj
    }

    private fun buildRadioJson(): JSONObject {
        val obj = JSONObject()
        val bleArray = JSONArray()

        for ((mac, results) in bleResults) {
            if (results.isEmpty()) continue

            val avgRssi =
                results.map { it.rssi }.average()

            // txPower if available from scanRecord
            val txPower = results
                .mapNotNull { it.scanRecord?.txPowerLevel }
                .ifEmpty { null }
                ?.average()

            val beaconObj = JSONObject()
            beaconObj.put("beacon_id", mac)
            beaconObj.put("rssi", avgRssi)
            if (txPower != null) {
                beaconObj.put("txPower", txPower)
            }

            bleArray.put(beaconObj)
        }

        obj.put("ble", bleArray)
        return obj
    }

    private fun buildOrientationJson(): JSONObject? {
        if (rotVecSamples.isEmpty()) return null

        // Use the last rotation vector sample
        val rv = rotVecSamples.last()
        val rotationMatrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(rotationMatrix, rv)

        val orientations = FloatArray(3)
        SensorManager.getOrientation(rotationMatrix, orientations)
        // azimuth, pitch, roll in radians
        val az = Math.toDegrees(orientations[0].toDouble())
        val pitch = Math.toDegrees(orientations[1].toDouble())
        val roll = Math.toDegrees(orientations[2].toDouble())

        val obj = JSONObject()
        obj.put("azimuth_deg", az)
        obj.put("pitch_deg", pitch)
        obj.put("roll_deg", roll)

        val matArray = JSONArray()
        for (v in rotationMatrix) {
            matArray.put(v)
        }
        obj.put("rotation_matrix", matArray)

        return obj
    }

    private fun sendPositionOnly(
        baseUrl: String,
        phoneId: String,
        x: Double,
        y: Double,
        floor: Int?,
        label: String
    ) {
        val url = "$baseUrl/api/position"

        val json = JSONObject().apply {
            put("phone_id", phoneId)
            put("x", x)
            put("y", y)
            if (floor != null) put("floor", floor)
            if (label.isNotEmpty()) put("label", label)
            put("timestamp", System.currentTimeMillis())
        }

        val req = JsonObjectRequest(
            Request.Method.POST,
            url,
            json,
            { resp ->
                Log.d(tag, "Position saved: $resp")
                textStatus.text = "Status: Snapshot + position saved."
            },
            { err ->
                Log.e(tag, "Position error", err)
                textStatus.text = "Status: Position error: ${err.message}"
            }
        )

        requestQueue.add(req)
    }
}
