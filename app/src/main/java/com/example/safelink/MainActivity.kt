package com.example.safelink

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.UUID

class MainActivity : AppCompatActivity() {

    // --- UI Variables ---
    private lateinit var tvMeshStatus: TextView
    private lateinit var etDisplayName: EditText
    private lateinit var etMessageInput: EditText
    private lateinit var rvMessageList: RecyclerView
    private lateinit var ivBluetoothIcon: ImageView

    // --- Chat List ---
    private val chatMessages = mutableListOf<Message>()
    private lateinit var messageAdapter: MessageAdapter

    // --- Bluetooth Variables ---
    private lateinit var bluetoothAdapter: BluetoothAdapter
    private var bleAdvertiser: BluetoothLeAdvertiser? = null
    private var bleScanner: BluetoothLeScanner? = null
    private val processedMessageIds = mutableSetOf<String>()

    private val SAFELINK_SERVICE_UUID = ParcelUuid.fromString("0000180F-0000-1000-8000-00805f9b34fb")

    // --- REAL-TIME BLUETOOTH LISTENER ---
    // This listens for the user toggling Bluetooth from their phone settings while the app is open
    private val bluetoothStateReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                    BluetoothAdapter.STATE_OFF -> {
                        // Bluetooth was turned OFF. Update UI and stop radios.
                        tvMeshStatus.text = "🔴 Bluetooth is OFF! Please turn it on."
                        tvMeshStatus.setTextColor(android.graphics.Color.RED)
                        ivBluetoothIcon.visibility = android.view.View.GONE

                        bleScanner?.stopScan(scanCallback)
                        bleAdvertiser?.stopAdvertising(advertiseCallback)
                    }
                    BluetoothAdapter.STATE_ON -> {
                        // Bluetooth was turned ON. Automatically reconnect!
                        activateMeshInterface()
                    }
                }
            }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.entries.all { it.value }) {
            activateMeshInterface()
        } else {
            tvMeshStatus.text = "🔴 Permissions Denied. Mesh Offline."
            tvMeshStatus.setTextColor(android.graphics.Color.RED)
            ivBluetoothIcon.visibility = android.view.View.GONE
            Toast.makeText(this, "Location/Bluetooth permissions required!", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMeshStatus = findViewById(R.id.tvMeshStatus)
        etDisplayName = findViewById(R.id.etDisplayName)
        etMessageInput = findViewById(R.id.etMessageInput)
        rvMessageList = findViewById(R.id.rvMessageList)
        ivBluetoothIcon = findViewById(R.id.ivBluetoothIcon)

        val btnSendBroadcast: ImageButton = findViewById(R.id.btnSendBroadcast)
        val btnSendSos: Button = findViewById(R.id.btnSendSos)

        messageAdapter = MessageAdapter(chatMessages)
        rvMessageList.layoutManager = LinearLayoutManager(this)
        rvMessageList.adapter = messageAdapter

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter

        btnSendBroadcast.setOnClickListener {
            val msg = etMessageInput.text.toString()
            if (msg.isNotEmpty()) {
                startBleBroadcast(msg, "N")
                etMessageInput.text.clear()
            }
        }

        btnSendSos.setOnClickListener {
            val msg = etMessageInput.text.toString()
            if (msg.isNotEmpty()) {
                startBleBroadcast(msg, "S")
                etMessageInput.text.clear()
            } else {
                startBleBroadcast("SOS!", "S")
            }
        }

        // Register the real-time listener when the app starts
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        registerReceiver(bluetoothStateReceiver, filter)

        checkAndRequestPermissions()
    }

    // Safely unregister the listener when the app is completely closed to save battery
    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(bluetoothStateReceiver)
    }

    private fun checkAndRequestPermissions() {
        val permissionsNeeded = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionsNeeded.add(Manifest.permission.BLUETOOTH_SCAN)
            permissionsNeeded.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            permissionsNeeded.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val missing = permissionsNeeded.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }

        if (missing.isNotEmpty()) {
            requestPermissionLauncher.launch(missing.toTypedArray())
        } else {
            activateMeshInterface()
        }
    }

    private fun activateMeshInterface() {
        if (!bluetoothAdapter.isEnabled) {
            tvMeshStatus.text = "🔴 Bluetooth is OFF! Please turn it on."
            tvMeshStatus.setTextColor(android.graphics.Color.RED)
            ivBluetoothIcon.visibility = android.view.View.GONE
            return
        }

        if (!bluetoothAdapter.isMultipleAdvertisementSupported) {
            tvMeshStatus.text = "🔴 Hardware Not Supported"
            tvMeshStatus.setTextColor(android.graphics.Color.RED)
            ivBluetoothIcon.visibility = android.view.View.GONE
            return
        }

        tvMeshStatus.text = "🟢 Mesh Active & Listening"
        tvMeshStatus.setTextColor(android.graphics.Color.parseColor("#4CAF50"))

        ivBluetoothIcon.visibility = android.view.View.VISIBLE
        ivBluetoothIcon.setColorFilter(android.graphics.Color.parseColor("#4FC3F7"))

        startBleScanning()
    }

    @SuppressLint("MissingPermission")
    private fun startBleBroadcast(message: String, type: String, ttl: Int = 3, existingId: String? = null, relaySenderName: String? = null) {
        bleAdvertiser = bluetoothAdapter.bluetoothLeAdvertiser
        val messageId = existingId ?: UUID.randomUUID().toString().substring(0, 2)
        processedMessageIds.add(messageId)

        var myName = etDisplayName.text.toString()
        if (myName.isEmpty()) myName = "User"

        val senderToBroadcast = relaySenderName ?: myName

        var finalMessage = message
        var payloadString = "$messageId|$ttl|$type|$senderToBroadcast|$finalMessage"
        var payloadBytes = payloadString.toByteArray(Charsets.UTF_8)

        while (payloadBytes.size > 26 && finalMessage.isNotEmpty()) {
            finalMessage = finalMessage.dropLast(1)
            payloadString = "$messageId|$ttl|$type|$senderToBroadcast|$finalMessage"
            payloadBytes = payloadString.toByteArray(Charsets.UTF_8)
        }

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(false)
            .build()

        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(SAFELINK_SERVICE_UUID)
            .addServiceData(SAFELINK_SERVICE_UUID, payloadBytes)
            .build()

        bleAdvertiser?.stopAdvertising(advertiseCallback)
        bleAdvertiser?.startAdvertising(settings, data, advertiseCallback)

        Handler(Looper.getMainLooper()).postDelayed({
            bleAdvertiser?.stopAdvertising(advertiseCallback)
        }, 1500)

        if (existingId == null) {
            addMessageToChat(myName, finalMessage, isMine = true, isSos = (type == "S"))
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {}
        override fun onStartFailure(errorCode: Int) {}
    }

    @SuppressLint("MissingPermission")
    private fun startBleScanning() {
        bleScanner = bluetoothAdapter.bluetoothLeScanner
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        val filter = ScanFilter.Builder().setServiceUuid(SAFELINK_SERVICE_UUID).build()
        bleScanner?.startScan(listOf(filter), settings, scanCallback)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            super.onScanResult(callbackType, result)

            val serviceData = result.scanRecord?.getServiceData(SAFELINK_SERVICE_UUID) ?: return
            val payloadString = String(serviceData, Charsets.UTF_8)

            val parts = payloadString.split("|")
            if (parts.size >= 5) {
                val messageId = parts[0]
                val currentTtl = parts[1].toIntOrNull() ?: 0
                val msgType = parts[2]
                val senderName = parts[3]
                val messageText = parts[4]

                if (!processedMessageIds.contains(messageId)) {
                    processedMessageIds.add(messageId)

                    runOnUiThread {
                        addMessageToChat(senderName, messageText, isMine = false, isSos = (msgType == "S"))
                    }

                    if (currentTtl > 1) {
                        Thread.sleep(150)
                        startBleBroadcast(messageText, msgType, currentTtl - 1, messageId, senderName)
                    }
                }
            }
        }
    }

    private fun addMessageToChat(sender: String, message: String, isMine: Boolean, isSos: Boolean) {
        chatMessages.add(Message(sender, message, isMine, isSos))
        messageAdapter.notifyItemInserted(chatMessages.size - 1)
        rvMessageList.scrollToPosition(chatMessages.size - 1)
    }
}