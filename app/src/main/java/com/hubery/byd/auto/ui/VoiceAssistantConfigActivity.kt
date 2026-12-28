package com.hubery.byd.auto.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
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
import com.google.android.material.switchmaterial.SwitchMaterial
import com.hubery.byd.auto.R
import com.hubery.byd.auto.voice.DoubaoVoiceEngineManager
import com.hubery.byd.auto.voice.FloatVoiceAssistantManager
import com.hubery.byd.auto.voice.FloatVoiceBallManager
import com.hubery.byd.auto.voice.VoiceAssistantConfig
import com.hubery.byd.auto.voice.VoiceAssistantConfigStore
import com.hubery.byd.auto.voice.VoiceEngineManager
import com.hubery.byd.auto.voice.VoiceProvider
import com.hubery.byd.auto.voice.VoicePreset
import com.hubery.byd.auto.voice.VoiceSessionState
import com.hubery.byd.auto.voice.VoiceUiSnapshot
import com.hubery.byd.auto.voice.VoiceWaveStyle
import com.hubery.byd.auto.voice.VoiceWaveView
import com.hubery.byd.auto.voice.StepFunPreset

class VoiceAssistantConfigActivity : BaseActivity() {

    private lateinit var tvEnvStatus: TextView
    private lateinit var tvMicStatus: TextView
    private lateinit var tvAecStatus: TextView
    private lateinit var tvSessionDiag: TextView
    private lateinit var btnRequestMic: MaterialButton

    private lateinit var etApiKey: EditText
    private lateinit var btnToggleKeyVis: TextView
    private lateinit var spProvider: Spinner
    private lateinit var tvApiKeyLabel: TextView
    private lateinit var rowStepFunPreset: View
    private lateinit var spStepFunPreset: Spinner
    private lateinit var tvStepFunPresetHint: TextView
    private lateinit var rowQuic: View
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
    private var ignoreProviderCallback = false
    private var ignoreStepFunPresetCallback = false
    private val idleTimeoutOptions = listOf(30, 60, 120, 180)

    private val voiceStateListener = VoiceEngineManager.StateListener { snapshot ->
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
        VoiceEngineManager.addListener(voiceStateListener)
    }

    override fun onPause() {
        VoiceEngineManager.removeListener(voiceStateListener)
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
        spProvider = findViewById(R.id.sp_voice_provider)
        tvApiKeyLabel = findViewById(R.id.tv_voice_api_key_label)
        rowStepFunPreset = findViewById(R.id.row_stepfun_preset)
        spStepFunPreset = findViewById(R.id.sp_stepfun_preset)
        tvStepFunPresetHint = findViewById(R.id.tv_stepfun_preset_hint)
        rowQuic = findViewById(R.id.row_voice_quic)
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
        spProvider.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            VoiceProvider.entries.map { it.label }
        )
        spProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignoreProviderCallback) return
                val provider = VoiceProvider.entries.getOrNull(position) ?: return
                loadConfigToUi(VoiceAssistantConfigStore.load(this@VoiceAssistantConfigActivity).copy(provider = provider))
                refreshStatuses()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        spStepFunPreset.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            StepFunPreset.entries.map { it.label }
        )
        spStepFunPreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignoreStepFunPresetCallback) return
                val preset = StepFunPreset.entries.getOrNull(position) ?: return
                applyStepFunPresetToUi(preset)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        spVoicePreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignorePresetCallback) return
                val preset = voicePresets().getOrNull(position) ?: return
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
        ignoreProviderCallback = true
        spProvider.setSelection(config.provider.ordinal)
        ignoreProviderCallback = false

        val isStepFun = config.provider == VoiceProvider.STEPFUN
        rowStepFunPreset.visibility = if (isStepFun) View.VISIBLE else View.GONE
        ignoreStepFunPresetCallback = true
        spStepFunPreset.setSelection(config.stepFunPreset.ordinal)
        ignoreStepFunPresetCallback = false
        tvStepFunPresetHint.text = config.stepFunPreset.hint
        val presets = if (isStepFun) config.stepFunPreset.voicePresets else VoiceAssistantConfig.VOICE_PRESETS
        val voiceId = if (isStepFun) config.stepFunVoiceId else config.voiceId
        etApiKey.setText(if (isStepFun) config.stepFunApiKey else config.apiKey)
        tvApiKeyLabel.text = if (isStepFun) {
            "StepFun API Key（留空则使用构建时 local.properties）"
        } else {
            "火山引擎 API Key（留空则使用构建时 local.properties）"
        }
        setVoicePresetList(voiceId, presets)

        switchQuic.isChecked = config.useQuicTransport
        rowQuic.visibility = if (isStepFun) View.GONE else View.VISIBLE
        etFrontierUrl.visibility = if (isStepFun) View.GONE else View.VISIBLE
        switchFloatingBall.isChecked = config.showFloatingBall
        spWaveStyle.setSelection(config.waveStyle.ordinal)
        previewWaveView.setWaveStyle(config.waveStyle)
        etModel.setText(if (isStepFun) config.stepFunModel else config.modelVersion)
        etModel.hint = if (isStepFun) VoiceAssistantConfig.DEFAULT_STEPFUN_MODEL else VoiceAssistantConfig.DEFAULT_MODEL_VERSION
        etAddress.setText(if (isStepFun) config.stepFunUrl else config.dialogAddress)
        etAddress.hint = if (isStepFun) VoiceAssistantConfig.DEFAULT_STEPFUN_URL else VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS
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
        val stored = VoiceAssistantConfigStore.load(this)
        val provider = VoiceProvider.entries.getOrNull(spProvider.selectedItemPosition) ?: VoiceProvider.DOUBAO
        val common = stored.copy(
            provider = provider,
            showFloatingBall = switchFloatingBall.isChecked,
            waveStyle = VoiceWaveStyle.entries.getOrElse(spWaveStyle.selectedItemPosition) {
                VoiceWaveStyle.AURORA_RIBBON
            },
            enableVehicleTools = switchTools.isChecked,
            allowDoorLockTool = switchDoorLock.isChecked,
            enableGreeting = switchGreeting.isChecked,
            greetingText = etGreeting.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_GREETING_TEXT },
            idleTimeoutSeconds = timeout,
            customInstructions = etInstructions.text.toString().trim()
        )
        return if (provider == VoiceProvider.STEPFUN) {
            val selectedPreset = selectedStepFunPreset()
            val model = etModel.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_STEPFUN_MODEL }
            val url = etAddress.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_STEPFUN_URL }
            val voiceId = etVoiceId.text.toString().trim().ifEmpty {
                selectedPreset.defaultVoiceId.ifBlank { VoiceAssistantConfig.DEFAULT_STEPFUN_VOICE_ID }
            }
            val effectivePreset = when {
                selectedPreset == StepFunPreset.CUSTOM -> StepFunPreset.CUSTOM
                selectedPreset.matches(model, url) -> selectedPreset
                else -> StepFunPreset.infer(model, url)
            }
            ignoreStepFunPresetCallback = true
            spStepFunPreset.setSelection(effectivePreset.ordinal)
            ignoreStepFunPresetCallback = false
            tvStepFunPresetHint.text = effectivePreset.hint
            setVoicePresetList(voiceId, effectivePreset.voicePresets)
            common.copy(
                stepFunApiKey = etApiKey.text.toString().trim(),
                stepFunPreset = effectivePreset,
                stepFunUrl = url,
                stepFunModel = model,
                stepFunVoiceId = voiceId
            )
        } else {
            common.copy(
                apiKey = etApiKey.text.toString().trim(),
                dialogAddress = etAddress.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS },
                frontierUrl = etFrontierUrl.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_FRONTIER_URL },
                useQuicTransport = switchQuic.isChecked,
                modelVersion = etModel.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_MODEL_VERSION },
                voiceId = etVoiceId.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_VOICE_ID }
            )
        }
    }

    private fun voicePresets(): List<VoicePreset> {
        return if (selectedProvider() == VoiceProvider.STEPFUN) {
            selectedStepFunPreset().voicePresets
        } else {
            VoiceAssistantConfig.VOICE_PRESETS
        }
    }

    private fun selectedProvider(): VoiceProvider {
        return VoiceProvider.entries.getOrNull(spProvider.selectedItemPosition) ?: VoiceProvider.DOUBAO
    }

    private fun selectedStepFunPreset(): StepFunPreset {
        return StepFunPreset.entries.getOrNull(spStepFunPreset.selectedItemPosition)
            ?: StepFunPreset.AUDIO_3_PAYG
    }

    private fun applyStepFunPresetToUi(preset: StepFunPreset) {
        tvStepFunPresetHint.text = preset.hint
        if (preset != StepFunPreset.CUSTOM) {
            etModel.setText(preset.model)
            etAddress.setText(preset.url)
            etVoiceId.setText(preset.defaultVoiceId)
        }
        setVoicePresetList(etVoiceId.text.toString().trim(), preset.voicePresets)
    }

    private fun setVoicePresetList(voiceId: String, presets: List<VoicePreset>) {
        spVoicePreset.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            presets.map { it.label } + "自定义音色"
        )
        ignorePresetCallback = true
        val presetIndex = presets.indexOfFirst { it.id == voiceId }
        spVoicePreset.setSelection(if (presetIndex >= 0) presetIndex else presets.size)
        ignorePresetCallback = false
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
            val apiKey = if (cfg.provider == VoiceProvider.STEPFUN) {
                cfg.effectiveStepFunApiKey()
            } else {
                cfg.effectiveApiKey()
            }
            if (apiKey.isEmpty()) {
                Toast.makeText(this, R.string.voice_cfg_need_key_toast, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FloatVoiceAssistantManager.showAndStart(this)
        }
    }

    private fun refreshStatuses() {
        val provider = selectedProvider()
        if (provider == VoiceProvider.STEPFUN) {
            tvEnvStatus.text = "● ${selectedStepFunPreset().shortLabel}"
            applyBadgeStyle(tvEnvStatus, true)
        } else {
            val envOk = DoubaoVoiceEngineManager.environmentPrepared
            tvEnvStatus.text = if (envOk) {
                "● Frontier 已就绪"
            } else {
                "● Frontier 未就绪(${DoubaoVoiceEngineManager.environmentErrorCode ?: "-"})"
            }
            applyBadgeStyle(tvEnvStatus, envOk)
        }

        val micOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        tvMicStatus.text = if (micOk) "● 麦克风已授权" else "● 缺少麦克风权限"
        applyBadgeStyle(tvMicStatus, micOk)
        btnRequestMic.visibility = if (micOk) View.GONE else View.VISIBLE

        val aecOk = VoiceEngineManager.isAecModelReady(this)
        tvAecStatus.text = if (aecOk) {
            if (provider == VoiceProvider.STEPFUN) "● 系统 AEC 已就绪" else "● AEC 模型已就绪"
        } else {
            if (provider == VoiceProvider.STEPFUN) "● 系统 AEC 不可用" else "● AEC 模型缺失"
        }
        applyBadgeStyle(tvAecStatus, aecOk)

        renderSessionDiag(VoiceEngineManager.currentSnapshot)
    }

    private fun renderSessionDiag(snapshot: VoiceUiSnapshot) {
        val fallbackLogId = if (selectedProvider() == VoiceProvider.DOUBAO) DoubaoVoiceEngineManager.lastLogId else ""
        val logId = snapshot.logId.ifBlank { fallbackLogId }.ifBlank { "暂无" }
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
    }
}
