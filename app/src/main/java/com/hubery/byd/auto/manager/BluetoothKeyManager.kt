package com.hubery.byd.auto.manager

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.util.FileLogger
import java.util.concurrent.ConcurrentHashMap

object BluetoothKeyManager {
    private const val TAG = "BluetoothKeyManager"
    private const val PREFS_NAME = "BluetoothKeyMappings"
    const val CMD_NAVIGATE_HOME = 160
    const val CMD_NAVIGATE_COMPANY = 161
    const val CMD_MINIMAL_AC_PANEL = 151
    const val CMD_VOICE_ASSISTANT = 152
    
    // In-memory mapping from (DeviceName_KeyCode) -> CommandId
    private val keyMappings = ConcurrentHashMap<String, Int>()
    
    // Listening state for configuration UI
    @Volatile
    var isListeningMode = false
        set(value) {
            if (field != value) {
                FileLogger.i(TAG, "Listening mode changed old=$field new=$value")
            }
            field = value
            if (value) {
                hasCapturedListeningKey = false
                lastCapturedDeviceName = null
                lastCapturedKeyCode = -1
            }
        }
    var lastCapturedDeviceName: String? = null
    var lastCapturedKeyCode: Int = -1
    @Volatile
    private var hasCapturedListeningKey = false
    
    // Callback for UI updates
    var onKeyCapturedListener: ((String, Int) -> Unit)? = null

    private var currentMappingKey: String? = null
    private var clickCount = 0
    private var isLongPressTriggered = false
    private var isKeyDown = false
    
    private val DOUBLE_CLICK_TIMEOUT = 300L
    private val LONG_PRESS_TIMEOUT = 500L
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    
    private val clickTimeoutRunnable = Runnable {
        handleTimeout()
    }

    private val longPressRunnable = Runnable {
        handleLongPress()
    }

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        keyMappings.clear()
        prefs.all.forEach { (key, value) ->
            if (value is Int) {
                keyMappings[key] = value
            } else if (!key.endsWith("_pkg")) {
                FileLogger.w(
                    TAG,
                    "Ignored incompatible mapping preference key=$key" +
                        " type=${value?.javaClass?.name ?: "null"}"
                )
            }
        }
        FileLogger.i(
            TAG,
            "Loaded ${keyMappings.size} key mappings" +
                " prefsEntries=${prefs.all.size} context=${context.javaClass.simpleName}"
        )
    }

    fun saveMapping(context: Context, deviceName: String, keyCode: Int, clickType: Int, cmdId: Int) {
        val mappingKey = "${deviceName}_${keyCode}_${clickType}"
        persistMapping(context, mappingKey, cmdId, packageName = null)
    }

    fun saveAppMapping(context: Context, deviceName: String, keyCode: Int, clickType: Int, packageName: String) {
        val mappingKey = "${deviceName}_${keyCode}_${clickType}"
        persistMapping(context, mappingKey, 100, packageName)
    }

    private fun persistMapping(
        context: Context,
        mappingKey: String,
        cmdId: Int,
        packageName: String?
    ) {
        FileLogger.i(
            TAG,
            "Save mapping started key=$mappingKey cmdId=$cmdId" +
                " existing=${keyMappings.containsKey(mappingKey)}" +
                " appMapping=${packageName != null}"
        )
        keyMappings[mappingKey] = cmdId

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(mappingKey, cmdId)
            .apply {
                if (packageName == null) {
                    remove("${mappingKey}_pkg")
                } else {
                    putString("${mappingKey}_pkg", packageName)
                }
            }
            .apply()
        FileLogger.i(
            TAG,
            "Save mapping completed key=$mappingKey cmdId=$cmdId" +
                " inMemoryCount=${keyMappings.size}"
        )
    }
    
    fun getMappedPackage(context: Context, mappingKey: String): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString("${mappingKey}_pkg", "") ?: ""
    }
    
    fun removeMapping(context: Context, mappingKey: String) {
        keyMappings.remove(mappingKey)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(mappingKey)
            .remove("${mappingKey}_pkg")
            .apply()
        FileLogger.i(TAG, "Removed mapping: $mappingKey")
    }

    fun getMappings(): Map<String, Int> {
        return keyMappings.toMap()
    }

    fun getMappingCount(): Int = keyMappings.size

    fun hasMapping(deviceName: String, keyCode: Int): Boolean {
        val mappingPrefix = "${deviceName}_${keyCode}_"
        return keyMappings.keys.any { it.startsWith(mappingPrefix) }
    }

    private fun handleTimeout() {
        val key = currentMappingKey ?: return
        if (!isLongPressTriggered) {
            if (clickCount == 1) {
                executeMapping("${key}_0") // Single click
            } else if (clickCount >= 2) {
                executeMapping("${key}_1") // Double click
            }
        }
        resetState()
    }

    private fun handleLongPress() {
        isLongPressTriggered = true
        val key = currentMappingKey ?: return
        executeMapping("${key}_2") // Long press
    }

    private fun resetState() {
        clickCount = 0
        isLongPressTriggered = false
        currentMappingKey = null
        isKeyDown = false
    }

    private fun executeMapping(fullKey: String) {
        val cmdId = keyMappings[fullKey]
        if (cmdId != null) {
            FileLogger.i(TAG, "Executing mapped CMD: $cmdId for Key: $fullKey")
            executeCommand(fullKey, cmdId)
        }
    }

    /**
     * Intercepts key event. Returns true if the key was intercepted and should be suppressed.
     */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val deviceName = event.device?.name ?: "Unknown"
        val keyCode = event.keyCode
        val baseKey = "${deviceName}_${keyCode}"

        // Always intercept BOTH DOWN and UP events if mapped or in listening mode,
        // so the system doesn't perform the original action.
        val isMapped = hasMapping(deviceName, keyCode)
        val shouldIntercept = isListeningMode || isMapped
        
        if (!shouldIntercept) {
            return false // Let the system handle it
        }

        if (isListeningMode) {
            if (event.action == KeyEvent.ACTION_DOWN && !hasCapturedListeningKey) {
                hasCapturedListeningKey = true
                lastCapturedDeviceName = deviceName
                lastCapturedKeyCode = keyCode
                FileLogger.i(TAG, "Captured key: device=$deviceName, keyCode=$keyCode")
                try {
                    onKeyCapturedListener?.invoke(deviceName, keyCode)
                    FileLogger.i(TAG, "Captured key callback completed keyCode=$keyCode")
                } catch (error: Exception) {
                    FileLogger.e(TAG, "Captured key callback failed keyCode=$keyCode", error)
                }
            }
            return true // Always intercept to suppress native actions while listening
        }

        if (!isListeningMode) {
            FileLogger.d(
                TAG,
                "Mapped key event device=$deviceName keyCode=$keyCode" +
                    " action=${event.action} repeat=${event.repeatCount}"
            )
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (!isKeyDown) {
                    isKeyDown = true
                    if (currentMappingKey != baseKey) {
                        resetState()
                        currentMappingKey = baseKey
                        isKeyDown = true
                    }
                    clickCount++
                    handler.removeCallbacks(clickTimeoutRunnable)
                    handler.postDelayed(longPressRunnable, LONG_PRESS_TIMEOUT)
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                isKeyDown = false
                handler.removeCallbacks(longPressRunnable)
                if (!isLongPressTriggered) {
                    val pressDuration = event.eventTime - event.downTime
                    if (pressDuration >= LONG_PRESS_TIMEOUT) {
                        handleLongPress()
                        resetState()
                    } else {
                        handler.postDelayed(clickTimeoutRunnable, DOUBLE_CLICK_TIMEOUT)
                    }
                } else {
                    resetState()
                }
            }
        }
        
        return true // Suppress original function
    }

    private fun executeCommand(fullKey: String, cmdId: Int) {
        val ac = BYDCoreService.acDevice
        val door = BYDCoreService.doorLockDevice

        try {
            if (BodyworkActionManager.execute(cmdId, BYDCoreService.bodyworkDevice)) {
                return
            }

            when (cmdId) {
                1 -> ac?.start()
                2 -> ac?.stop()
                3 -> ac?.startRearAc()
                4 -> ac?.stopRearAc()
                5 -> ac?.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_INLOOP)
                6 -> ac?.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP)
                7 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, 1)
                8 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, 0)
                9 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 1)
                10 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 0)
                11 -> ac?.let { it.setAcWindLevel(minOf(it.getAcWindLevel() + 1, 8)) }
                12 -> ac?.let { it.setAcWindLevel(maxOf(it.getAcWindLevel() - 1, 1)) }
                13 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACE)
                14 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FOOT)
                15 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACEFOOT)
                16 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_DEFROST)
                17 -> ac?.let { it.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, it.getTemprature(BYDAutoAcDevice.AREA_DRIVER) + 5, 0, 0) }
                18 -> ac?.let { it.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, it.getTemprature(BYDAutoAcDevice.AREA_DRIVER) - 5, 0, 0) }
                19 -> ac?.let { it.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, it.getTemprature(BYDAutoAcDevice.AREA_PASSENGER) + 5, 0, 0) }
                20 -> ac?.let { it.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, it.getTemprature(BYDAutoAcDevice.AREA_PASSENGER) - 5, 0, 0) }
                21 -> ac?.setAcControlMode(BYDAutoAcDevice.AC_CTRLMODE_AUTO)
                22 -> ac?.setAcControlMode(BYDAutoAcDevice.AC_CTRLMODE_MANUAL)
                23 -> ac?.setAcCompressorMode(BYDAutoAcDevice.AC_COMPRESSOR_ON)
                24 -> ac?.setAcCompressorMode(BYDAutoAcDevice.AC_COMPRESSOR_OFF)
                25 -> ac?.setAcVentilationState(1)
                26 -> ac?.setAcVentilationState(0)
                30 -> door?.lockDoors()
                31 -> door?.unlockDoors()
                40 -> appContext?.let { RotationManager.forceLandscape(it) }
                41 -> appContext?.let { RotationManager.removeForceLandscape(it) }
                50 -> {
                    if (FloatNavBarManager.isShowing) {
                        FloatNavBarManager.hide()
                    } else {
                        appContext?.let { FloatNavBarManager.show(it) }
                    }
                }
                60 -> {
                    val intent = android.content.Intent("com.hubery.byd.auto.ACTION_PERFORM_SPLIT_SCREEN")
                    intent.setPackage("com.hubery.byd.auto")
                    appContext?.sendBroadcast(intent)
                }
                150 -> {
                    appContext?.let { com.hubery.byd.auto.manager.FloatAcWindowManager.toggle(it) }
                }
                CMD_MINIMAL_AC_PANEL -> {
                    appContext?.let { FloatMinimalAcWindowManager.toggle(it) }
                }
                CMD_VOICE_ASSISTANT -> {
                    appContext?.let { com.hubery.byd.auto.voice.FloatVoiceAssistantManager.toggle(it) }
                }
                CMD_NAVIGATE_HOME -> {
                    appContext?.let { MapNavigationManager.navigateHome(it) }
                }
                CMD_NAVIGATE_COMPANY -> {
                    appContext?.let { MapNavigationManager.navigateToCompany(it) }
                }
                100 -> {
                    val context = appContext ?: return
                    val pkg = getMappedPackage(context, fullKey)
                    if (pkg.isNotEmpty()) {
                        try {
                            val intent = context.packageManager.getLaunchIntentForPackage(pkg)
                            if (intent != null) {
                                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            } else {
                                FileLogger.w(TAG, "Cannot find launch intent for $pkg")
                            }
                        } catch (e: Exception) {
                            FileLogger.e(TAG, "Error launching app: $pkg", e)
                        }
                    }
                }
                else -> FileLogger.w(TAG, "Unknown mapped action ID: $cmdId")
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Error executing mapped command", e)
        }
    }
}
