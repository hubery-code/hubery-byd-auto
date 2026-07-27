package com.hubery.byd.auto.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.*
import com.hubery.byd.auto.manager.BluetoothKeyManager
import com.hubery.byd.auto.service.BleDeviceService

class BleConfigActivity : BaseActivity() {

    private lateinit var layout: LinearLayout
    private lateinit var mappingListContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(layout)
        setContentView(scroll)

        val title = TextView(this).apply {
            text = "方向盘/蓝牙 按键映射配置"
            textSize = 20f
        }
        layout.addView(title)

        val info = TextView(this).apply {
            text = "原理：无论是原车方向盘按键 (simulate-keys)，还是蓝牙遥控器，按键都会被系统识别为键盘 (InputDevice)。我们通过无障碍服务拦截它的按键事件，即可屏蔽原生功能并执行自定义功能。\n\n" +
                   "操作说明：点击“添加按键映射”，然后在你的原车方向盘或蓝牙外设上按下按键，接着选择你要映射的车机功能即可。"
            setPadding(0, 16, 0, 32)
        }
        layout.addView(info)

        addButton("添加按键映射 (点击后请按遥控器按键)") {
            startListeningForKey()
        }

        mappingListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 32, 0, 0)
        }
        layout.addView(mappingListContainer)

        refreshMappingsList()

        val divider = TextView(this).apply {
            text = "\n----------------------------\n高级：作为 BLE 服务端接收指令"
            setPadding(0, 32, 0, 16)
        }
        layout.addView(divider)

        addButton("启动 BLE 服务端 (被动接收连接)") {
            startService(Intent(this, BleDeviceService::class.java))
            Toast.makeText(this, "BLE 服务端已启动", Toast.LENGTH_SHORT).show()
        }
    }

    private var listeningDialog: AlertDialog? = null
    private var capturedDeviceName: String? = null
    private var capturedKeyCode: Int? = null

    private fun startListeningForKey() {
        BluetoothKeyManager.isListeningMode = true
        capturedDeviceName = null
        capturedKeyCode = null

        val dialogView = TextView(this).apply {
            text = "请在方向盘或遥控器上按下按键...\n\n如果您的按键长按会发出不同的 KeyCode，请一直长按直到下方数值改变为止。\n\n当前捕捉到：无"
            setPadding(48, 48, 48, 48)
            textSize = 16f
        }

        listeningDialog = AlertDialog.Builder(this)
            .setTitle("实时监听按键中...")
            .setView(dialogView)
            .setPositiveButton("下一步") { _, _ ->
                BluetoothKeyManager.isListeningMode = false
                BluetoothKeyManager.onKeyCapturedListener = null
                if (capturedDeviceName != null && capturedKeyCode != null) {
                    showMappingDialog(capturedDeviceName!!, capturedKeyCode!!)
                } else {
                    Toast.makeText(this, "未捕捉到任何按键", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("取消") { _, _ ->
                BluetoothKeyManager.isListeningMode = false
                BluetoothKeyManager.onKeyCapturedListener = null
            }
            .setCancelable(false)
            .show()

        // 初始时禁用“下一步”按钮
        listeningDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = false

        BluetoothKeyManager.onKeyCapturedListener = { deviceName, keyCode ->
            runOnUiThread {
                capturedDeviceName = deviceName
                capturedKeyCode = keyCode
                dialogView.text = "请在方向盘或遥控器上按下按键...\n\n如果您的按键长按会发出不同的 KeyCode，请一直长按直到下方数值改变为止。\n\n当前捕捉到：\n[设备]: $deviceName\n[KeyCode]: $keyCode"
                listeningDialog?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
            }
        }
    }

    private fun showMappingDialog(deviceName: String, keyCode: Int) {
        val actions = mapOf(
            "开启空调" to 1,
            "关闭空调" to 2,
            "开启后排空调" to 3,
            "关闭后排空调" to 4,
            "内循环" to 5,
            "外循环" to 6,
            "风量 +1" to 11,
            "风量 -1" to 12,
            "主驾温度 +5度" to 17,
            "主驾温度 -5度" to 18,
            "副驾温度 +5度" to 19,
            "副驾温度 -5度" to 20,
            "开启通风" to 25,
            "关闭通风" to 26,
            "锁车" to 30,
            "解锁" to 31,
            "强制横屏" to 40,
            "取消强制横屏" to 41,
            "显示/隐藏底部导航栏" to 50,
            "打开/关闭空调悬浮窗" to 150,
            "分屏" to 60,
            "打开三方应用" to 100
        )
        val actionNames = actions.keys.toTypedArray()

        val clickTypes = arrayOf("单击", "双击", "长按")
        AlertDialog.Builder(this)
            .setTitle("捕捉到按键 [设备: $deviceName, KeyCode: $keyCode]\n请选择触发模式:")
            .setItems(clickTypes) { _, modeWhich ->
                val clickType = modeWhich
                
                AlertDialog.Builder(this)
                    .setTitle("请选择要映射的功能:")
                    .setItems(actionNames) { _, actionWhich ->
                        val selectedName = actionNames[actionWhich]
                        val cmdId = actions[selectedName] ?: return@setItems
                        
                        if (cmdId == 100) {
                            showAppSelectionDialog(deviceName, keyCode, clickType)
                        } else {
                            BluetoothKeyManager.saveMapping(this@BleConfigActivity, deviceName, keyCode, clickType, cmdId)
                            Toast.makeText(this@BleConfigActivity, "映射成功！", Toast.LENGTH_SHORT).show()
                            refreshMappingsList()
                        }
                    }
                    .setNegativeButton("取消") { _, _ -> }
                    .show()
            }
            .setNegativeButton("取消") { _, _ -> }
            .show()
    }

    private fun refreshMappingsList() {
        mappingListContainer.removeAllViews()
        val title = TextView(this).apply {
            text = "已保存的映射列表："
            textSize = 16f
            setPadding(0, 0, 0, 16)
        }
        mappingListContainer.addView(title)

        val mappings = BluetoothKeyManager.getMappings()
        if (mappings.isEmpty()) {
            val empty = TextView(this).apply { text = "暂无映射" }
            mappingListContainer.addView(empty)
            return
        }

        mappings.forEach { (keyStr, cmdId) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 8, 0, 8)
            }
            
            val tvText = TextView(this).apply {
                val typeStr = when {
                    keyStr.endsWith("_0") -> " (单击)"
                    keyStr.endsWith("_1") -> " (双击)"
                    keyStr.endsWith("_2") -> " (长按)"
                    else -> " (单击)" // For backward compatibility
                }
                val baseKey = if (keyStr.contains("_")) keyStr.substringBeforeLast("_") else keyStr
                
                var cmdText = "CMD: $cmdId"
                if (cmdId == 100) {
                    val pkg = BluetoothKeyManager.getMappedPackage(this@BleConfigActivity, keyStr)
                    cmdText = "打开应用: $pkg"
                } else if (cmdId == 60) {
                    cmdText = "分屏"
                }
                
                this.text = "按键: $baseKey$typeStr -> $cmdText"
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(tvText)

            val delBtn = Button(this).apply {
                this.text = "删除"
                setOnClickListener {
                    BluetoothKeyManager.removeMapping(this@BleConfigActivity, keyStr)
                    refreshMappingsList()
                }
            }
            row.addView(delBtn)

            mappingListContainer.addView(row)
        }
    }

    private fun addButton(text: String, action: Runnable) {
        val btn = Button(this).apply {
            this.text = text
            setOnClickListener { action.run() }
        }
        layout.addView(btn)
    }

    private fun showAppSelectionDialog(deviceName: String, keyCode: Int, clickType: Int) {
        val pm = packageManager
        val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)
        val appList = packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val launchIntent = pm.getLaunchIntentForPackage(pkgInfo.packageName)
            if (launchIntent != null) {
                val name = pm.getApplicationLabel(appInfo).toString()
                Pair<String, String>(name, pkgInfo.packageName)
            } else {
                null
            }
        }.sortedBy { it.first }

        val appNames: Array<CharSequence> = appList.map { it.first as CharSequence }.toTypedArray()
        
        android.app.AlertDialog.Builder(this)
            .setTitle("请选择要打开的应用:")
            .setItems(appNames) { _, which ->
                val selectedApp = appList[which]
                BluetoothKeyManager.saveAppMapping(this, deviceName, keyCode, clickType, selectedApp.second)
                android.widget.Toast.makeText(this, "映射应用 [${selectedApp.first}] 成功！", android.widget.Toast.LENGTH_SHORT).show()
                refreshMappingsList()
            }
            .setNegativeButton("取消") { _, _ -> }
            .show()
    }
}
