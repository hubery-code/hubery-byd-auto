package com.hubery.byd.auto.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.switchmaterial.SwitchMaterial
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.R
import com.hubery.byd.auto.voice.DoubaoVoiceEngineManager
import com.hubery.byd.auto.voice.FloatVoiceAssistantManager
import com.hubery.byd.auto.voice.FloatVoiceBallManager
import com.hubery.byd.auto.voice.VoiceAssistantConfig
import com.hubery.byd.auto.voice.VoiceAssistantConfigStore
import com.hubery.byd.auto.voice.VoiceSessionState
import com.hubery.byd.auto.voice.VoiceUiSnapshot
import com.hubery.byd.auto.voice.VoiceWaveStyle
import com.hubery.byd.auto.voice.VoiceWaveView

class VoiceAssistantConfigActivity : BaseActivity() {

    private lateinit var tvEnvStatus: TextView
    private lateinit var tvMicStatus: TextView
    private lateinit var tvAecStatus: TextView
    private lateinit var tvSessionDiag: TextView
    private lateinit var btnRequestMic: MaterialButton

    private lateinit var etApiKey: EditText
    private lateinit var btnToggleKeyVis: TextView
    private lateinit var tvKeyLabel: TextView
    private lateinit var tvKeyCheck: TextView
    private lateinit var btnKeyConsole: TextView
    private lateinit var btnKeyCopyLink: TextView
    private lateinit var btnKeyHelp: TextView
    private lateinit var spVoicePreset: Spinner
    private lateinit var etVoiceId: EditText
    private lateinit var switchQuic: SwitchMaterial
    private lateinit var switchFloatingBall: SwitchMaterial
    private lateinit var spWaveStyle: Spinner
    private lateinit var previewWaveView: VoiceWaveView
    private lateinit var etModel: EditText
    private lateinit var etAddress: EditText
    private lateinit var etFrontierUrl: EditText

    private lateinit var switchTools: SwitchMaterial
    private lateinit var switchDoorLock: SwitchMaterial
    private lateinit var switchGreeting: SwitchMaterial
    private lateinit var etGreeting: EditText
    private lateinit var spIdleTimeout: Spinner
    private lateinit var etInstructions: EditText

    private lateinit var btnReset: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnTest: MaterialButton

    private var keyVisible = false
    private var ignorePresetCallback = false
    private val idleTimeoutOptions = listOf(30, 60, 120, 180)

    private val voiceStateListener = DoubaoVoiceEngineManager.StateListener { snapshot ->
        renderSessionDiag(snapshot)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voice_assistant_config)
        CockpitNavRailHelper.bind(this, CockpitTab.VOICE)

        bindViews()
        setupSpinners()
        loadConfigToUi(VoiceAssistantConfigStore.load(this))
        bindActions()
        refreshStatuses()
    }

    override fun onResume() {
        super.onResume()
        refreshStatuses()
        DoubaoVoiceEngineManager.addListener(voiceStateListener)
    }

    override fun onPause() {
        DoubaoVoiceEngineManager.removeListener(voiceStateListener)
        super.onPause()
    }

    private fun bindViews() {
        tvEnvStatus = findViewById(R.id.tv_voice_env_status)
        tvMicStatus = findViewById(R.id.tv_voice_mic_status)
        tvAecStatus = findViewById(R.id.tv_voice_aec_status)
        tvSessionDiag = findViewById(R.id.tv_voice_session_diag)
        btnRequestMic = findViewById(R.id.btn_voice_request_mic)

        etApiKey = findViewById(R.id.et_voice_api_key)
        btnToggleKeyVis = findViewById(R.id.btn_voice_toggle_key_vis)
        tvKeyLabel = findViewById(R.id.tv_voice_key_label)
        tvKeyCheck = findViewById(R.id.tv_voice_key_check)
        btnKeyConsole = findViewById(R.id.btn_voice_key_console)
        btnKeyCopyLink = findViewById(R.id.btn_voice_key_copy_link)
        btnKeyHelp = findViewById(R.id.btn_voice_key_help)
        // 只有内置了 Key 的渠道（official）才有“留空兜底”，社区版不显示这句免得误导
        if (BuildConfig.DOUBAO_DEFAULT_API_KEY.isNotBlank()) {
            tvKeyLabel.append(getString(R.string.voice_cfg_key_builtin_note))
        }
        spVoicePreset = findViewById(R.id.sp_voice_preset)
        etVoiceId = findViewById(R.id.et_voice_id)
        switchQuic = findViewById(R.id.switch_voice_quic)
        switchFloatingBall = findViewById(R.id.switch_voice_floating_ball)
        spWaveStyle = findViewById(R.id.sp_voice_wave_style)
        previewWaveView = findViewById(R.id.preview_voice_wave)
        previewWaveView.setPreviewMode(true)
        previewWaveView.setSessionState(VoiceSessionState.LISTENING)
        etModel = findViewById(R.id.et_voice_model)
        etAddress = findViewById(R.id.et_voice_address)
        etFrontierUrl = findViewById(R.id.et_voice_frontier_url)

        switchTools = findViewById(R.id.switch_voice_tools)
        switchDoorLock = findViewById(R.id.switch_voice_door_lock)
        switchGreeting = findViewById(R.id.switch_voice_greeting)
        etGreeting = findViewById(R.id.et_voice_greeting)
        spIdleTimeout = findViewById(R.id.sp_voice_idle_timeout)
        etInstructions = findViewById(R.id.et_voice_instructions)

        btnReset = findViewById(R.id.btn_voice_cfg_reset)
        btnSave = findViewById(R.id.btn_voice_cfg_save)
        btnTest = findViewById(R.id.btn_voice_cfg_test)
    }

    private fun setupSpinners() {
        val presetLabels = VoiceAssistantConfig.VOICE_PRESETS.map { it.label } + "自定义音色"
        spVoicePreset.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            presetLabels
        )
        spVoicePreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignorePresetCallback) return
                val preset = VoiceAssistantConfig.VOICE_PRESETS.getOrNull(position) ?: return
                etVoiceId.setText(preset.id)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val timeoutLabels = idleTimeoutOptions.map { "${it} 秒" }
        spIdleTimeout.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            timeoutLabels
        )

        val styleLabels = VoiceWaveStyle.entries.map { it.label }
        spWaveStyle.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            styleLabels
        )
        spWaveStyle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val style = VoiceWaveStyle.entries.getOrElse(position) { VoiceWaveStyle.AURORA_RIBBON }
                previewWaveView.setWaveStyle(style)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun loadConfigToUi(config: VoiceAssistantConfig) {
        etApiKey.setText(config.apiKey)
        etVoiceId.setText(config.voiceId)
        ignorePresetCallback = true
        val presetIndex = VoiceAssistantConfig.VOICE_PRESETS.indexOfFirst { it.id == config.voiceId }
        spVoicePreset.setSelection(
            if (presetIndex >= 0) presetIndex else VoiceAssistantConfig.VOICE_PRESETS.size
        )
        ignorePresetCallback = false

        switchQuic.isChecked = config.useQuicTransport
        switchFloatingBall.isChecked = config.showFloatingBall
        spWaveStyle.setSelection(config.waveStyle.ordinal)
        previewWaveView.setWaveStyle(config.waveStyle)
        etModel.setText(config.modelVersion)
        etAddress.setText(config.dialogAddress)
        etFrontierUrl.setText(config.frontierUrl)

        switchTools.isChecked = config.enableVehicleTools
        switchDoorLock.isChecked = config.allowDoorLockTool
        switchGreeting.isChecked = config.enableGreeting
        etGreeting.setText(config.greetingText)
        val timeoutIndex = idleTimeoutOptions.indexOf(config.idleTimeoutSeconds).let {
            if (it >= 0) it else 1
        }
        spIdleTimeout.setSelection(timeoutIndex)
        etInstructions.setText(config.customInstructions)
    }

    private fun readConfigFromUi(): VoiceAssistantConfig {
        val timeout = idleTimeoutOptions.getOrElse(spIdleTimeout.selectedItemPosition) {
            VoiceAssistantConfig.DEFAULT_IDLE_TIMEOUT_SECONDS
        }
        return VoiceAssistantConfig(
            apiKey = etApiKey.text.toString().trim(),
            dialogAddress = etAddress.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS },
            dialogUri = VoiceAssistantConfig.DEFAULT_DIALOG_URI,
            frontierUrl = etFrontierUrl.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_FRONTIER_URL },
            useQuicTransport = switchQuic.isChecked,
            showFloatingBall = switchFloatingBall.isChecked,
            waveStyle = VoiceWaveStyle.entries.getOrElse(spWaveStyle.selectedItemPosition) {
                VoiceWaveStyle.AURORA_RIBBON
            },
            modelVersion = etModel.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_MODEL_VERSION },
            voiceId = etVoiceId.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_VOICE_ID },
            enableVehicleTools = switchTools.isChecked,
            allowDoorLockTool = switchDoorLock.isChecked,
            enableGreeting = switchGreeting.isChecked,
            greetingText = etGreeting.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_GREETING_TEXT },
            idleTimeoutSeconds = timeout,
            customInstructions = etInstructions.text.toString().trim()
        )
    }

    private fun bindActions() {
        btnToggleKeyVis.setOnClickListener {
            keyVisible = !keyVisible
            etApiKey.inputType = if (keyVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            etApiKey.setSelection(etApiKey.text?.length ?: 0)
            btnToggleKeyVis.text = if (keyVisible) "隐藏" else "显示"
        }

        etApiKey.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = renderKeyCheck()
        })

        btnKeyConsole.setOnClickListener { openKeyConsole() }
        btnKeyCopyLink.setOnClickListener { copyConsoleLink(showToast = true) }
        btnKeyHelp.setOnClickListener { showKeyHelpDialog() }

        btnRequestMic.setOnClickListener {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                REQ_MIC_PERMISSION
            )
        }

        btnReset.setOnClickListener {
            val defaults = VoiceAssistantConfigStore.reset(this)
            loadConfigToUi(defaults)
            Toast.makeText(this, R.string.voice_cfg_reset_done, Toast.LENGTH_SHORT).show()
        }

        btnSave.setOnClickListener {
            val cfg = readConfigFromUi()
            VoiceAssistantConfigStore.save(this, cfg)
            FloatVoiceBallManager.setEnabled(this, cfg.showFloatingBall)
            FloatVoiceAssistantManager.applyWaveStyle(cfg.waveStyle)
            Toast.makeText(this, R.string.voice_cfg_saved, Toast.LENGTH_SHORT).show()
            refreshStatuses()
        }

        btnTest.setOnClickListener {
            val cfg = readConfigFromUi()
            VoiceAssistantConfigStore.save(this, cfg)
            FloatVoiceBallManager.setEnabled(this, cfg.showFloatingBall)
            FloatVoiceAssistantManager.applyWaveStyle(cfg.waveStyle)
            if (cfg.effectiveApiKey().isEmpty()) {
                Toast.makeText(this, R.string.voice_cfg_need_key_toast, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FloatVoiceAssistantManager.showAndStart(this)
        }

        // 首次加载时 TextWatcher 尚未挂上（loadConfigToUi 先于 bindActions），这里补一次体检
        renderKeyCheck()
    }

    /** 输入框实时体检：把“填错类型”的 Key（方舟 ark-、旧版三段 Token）在保存前就指出来 */
    private fun renderKeyCheck() {
        val key = etApiKey.text?.toString()?.trim().orEmpty()
        if (key.isEmpty()) {
            tvKeyCheck.visibility = View.GONE
            return
        }
        tvKeyCheck.visibility = View.VISIBLE
        val (textRes, ok) = when {
            UUID_KEY_REGEX.matches(key) -> R.string.voice_key_check_ok to true
            key.startsWith("ark-", ignoreCase = true) -> R.string.voice_key_check_ark to false
            key.count { it == '.' } >= 2 -> R.string.voice_key_check_legacy to false
            else -> R.string.voice_key_check_unknown to false
        }
        tvKeyCheck.text = getString(textRes)
        applyBadgeStyle(tvKeyCheck, ok)
    }

    /** 打开豆包语音控制台 API Key 管理页；车机没有浏览器时退化为复制链接 */
    private fun openKeyConsole() {
        val uri = Uri.parse(getString(R.string.voice_key_console_url))
        val scheme = uri.scheme?.lowercase()
        if (scheme != "https" && scheme != "http") {
            copyConsoleLink(showToast = true)
            return
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            copyConsoleLink(showToast = false)
            Toast.makeText(this, R.string.voice_key_no_browser, Toast.LENGTH_LONG).show()
        }
    }

    private fun copyConsoleLink(showToast: Boolean) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText("DoubaoSpeechConsole", getString(R.string.voice_key_console_url))
        )
        if (showToast) {
            Toast.makeText(this, R.string.voice_key_link_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showKeyHelpDialog() {
        // 字符串资源不解析嵌套的 @string/ 引用，控制台 URL 用 %1$s 在这里填入
        val helpMessage = getString(
            R.string.voice_key_help_message,
            getString(R.string.voice_key_console_url)
        )
        MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Hubery_BindingDialog)
            .setTitle(R.string.voice_key_help_title)
            .setMessage(helpMessage)
            .setPositiveButton(R.string.voice_key_open_console) { _, _ -> openKeyConsole() }
            .setNegativeButton(R.string.voice_key_copy_link) { _, _ -> copyConsoleLink(showToast = true) }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshStatuses() {
        val envOk = DoubaoVoiceEngineManager.environmentPrepared
        tvEnvStatus.text = if (envOk) {
            "● Frontier 已就绪"
        } else {
            "● Frontier 未就绪(${DoubaoVoiceEngineManager.environmentErrorCode ?: "-"})"
        }
        applyBadgeStyle(tvEnvStatus, envOk)

        val micOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        tvMicStatus.text = if (micOk) "● 麦克风已授权" else "● 缺少麦克风权限"
        applyBadgeStyle(tvMicStatus, micOk)
        btnRequestMic.visibility = if (micOk) View.GONE else View.VISIBLE

        val aecOk = DoubaoVoiceEngineManager.isAecModelReady(this)
        tvAecStatus.text = if (aecOk) "● AEC 模型已就绪" else "● AEC 模型缺失"
        applyBadgeStyle(tvAecStatus, aecOk)

        renderSessionDiag(DoubaoVoiceEngineManager.currentSnapshot)
    }

    private fun renderSessionDiag(snapshot: VoiceUiSnapshot) {
        val logId = snapshot.logId.ifEmpty { DoubaoVoiceEngineManager.lastLogId }.ifEmpty { "暂无" }
        val detail = snapshot.statusDetail.ifEmpty { "无" }
        tvSessionDiag.text = "当前状态：${snapshot.state} · 详情：$detail · 最近 log_id：$logId"
    }

    private fun applyBadgeStyle(view: TextView, ok: Boolean) {
        view.setBackgroundResource(if (ok) R.drawable.bg_cockpit_pill_mint else R.drawable.bg_cockpit_pill_amber)
        view.setTextColor(Color.parseColor(if (ok) "#7CEAC7" else "#FFC66D"))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC_PERMISSION) {
            refreshStatuses()
        }
    }

    companion object {
        private const val REQ_MIC_PERMISSION = 2001

        /** 豆包语音控制台 API Key 的形态：8-4-4-4-12 的 UUID */
        private val UUID_KEY_REGEX =
            Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
