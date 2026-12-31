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
import com.hubery.byd.auto.voice.BaiduPreset
import com.hubery.byd.auto.voice.DoubaoVoiceEngineManager
import com.hubery.byd.auto.voice.FloatVoiceAssistantManager
import com.hubery.byd.auto.voice.FloatVoiceBallManager
import com.hubery.byd.auto.voice.GlmPreset
import com.hubery.byd.auto.voice.PcmAudioIo
import com.hubery.byd.auto.voice.QwenPreset
import com.hubery.byd.auto.voice.RealtimePresetOption
import com.hubery.byd.auto.voice.StepFunPreset
import com.hubery.byd.auto.voice.VoiceAssistantConfig
import com.hubery.byd.auto.voice.VoiceAssistantConfigStore
import com.hubery.byd.auto.voice.VoiceEngineManager
import com.hubery.byd.auto.voice.VoicePreset
import com.hubery.byd.auto.voice.VoiceProvider
import com.hubery.byd.auto.voice.VoiceSessionState
import com.hubery.byd.auto.voice.VoiceUiSnapshot
import com.hubery.byd.auto.voice.VoiceWaveStyle
import com.hubery.byd.auto.voice.VoiceWaveView

class VoiceAssistantConfigActivity : BaseActivity() {

    private data class PresetDescriptor(
        val id: String,
        val label: String,
        val shortLabel: String,
        val model: String,
        val url: String,
        val defaultVoiceId: String,
        val voicePresets: List<VoicePreset>,
        val hint: String,
        val isCustom: Boolean
    )

    private lateinit var tvEnvStatus: TextView
    private lateinit var tvMicStatus: TextView
    private lateinit var tvAecStatus: TextView
    private lateinit var tvSessionDiag: TextView
    private lateinit var btnRequestMic: MaterialButton

    private lateinit var etApiKey: EditText
    private lateinit var btnToggleKeyVis: TextView
    private lateinit var rowQwenWorkspace: View
    private lateinit var etQwenWorkspace: EditText
    private lateinit var spProvider: Spinner
    private lateinit var tvApiKeyLabel: TextView
    private lateinit var rowStepFunPreset: View
    private lateinit var tvPresetLabel: TextView
    private lateinit var spStepFunPreset: Spinner
    private lateinit var tvStepFunPresetHint: TextView
    private lateinit var btnToggleAdvanced: TextView
    private lateinit var sectionAdvanced: View
    private lateinit var rowVoiceAddress: View
    private lateinit var rowQuic: View
    private lateinit var tvFrontierLabel: View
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
    private var advancedExpanded = false
    private var ignorePresetCallback = false
    private var ignoreProviderCallback = false
    private var ignoreRealtimePresetCallback = false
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
        rowQwenWorkspace = findViewById(R.id.row_qwen_workspace)
        etQwenWorkspace = findViewById(R.id.et_qwen_workspace)
        spProvider = findViewById(R.id.sp_voice_provider)
        tvApiKeyLabel = findViewById(R.id.tv_voice_api_key_label)
        rowStepFunPreset = findViewById(R.id.row_stepfun_preset)
        tvPresetLabel = findViewById(R.id.tv_stepfun_preset_label)
        spStepFunPreset = findViewById(R.id.sp_stepfun_preset)
        tvStepFunPresetHint = findViewById(R.id.tv_stepfun_preset_hint)
        btnToggleAdvanced = findViewById(R.id.btn_voice_toggle_advanced)
        sectionAdvanced = findViewById(R.id.section_voice_advanced)
        rowVoiceAddress = findViewById(R.id.row_voice_address)
        rowQuic = findViewById(R.id.row_voice_quic)
        tvFrontierLabel = findViewById(R.id.tv_voice_frontier_label)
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

    private fun createCockpitSpinnerAdapter(items: List<String>): ArrayAdapter<String> {
        return ArrayAdapter(this, R.layout.item_cockpit_spinner_selected, items).apply {
            setDropDownViewResource(R.layout.item_cockpit_spinner_dropdown)
        }
    }

    private fun setupSpinners() {
        spProvider.adapter = createCockpitSpinnerAdapter(VoiceProvider.visibleEntries.map { it.label })
        spProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignoreProviderCallback) return
                val provider = VoiceProvider.visibleEntries.getOrNull(position) ?: return
                loadConfigToUi(VoiceAssistantConfigStore.load(this@VoiceAssistantConfigActivity).copy(provider = provider))
                refreshStatuses()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        spStepFunPreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignoreRealtimePresetCallback) return
                val provider = selectedProvider()
                val preset = presetDescriptorsFor(provider).getOrNull(position) ?: return
                applyPresetToUi(preset)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        spVoicePreset.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (ignorePresetCallback) return
                val presets = voicePresets()
                val preset = presets.getOrNull(position)
                if (preset != null) {
                    etVoiceId.setText(preset.id)
                    etVoiceId.visibility = View.GONE
                } else {
                    etVoiceId.visibility = View.VISIBLE
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }

        val timeoutLabels = idleTimeoutOptions.map { "${it} 秒" }
        spIdleTimeout.adapter = createCockpitSpinnerAdapter(timeoutLabels)

        val styleLabels = VoiceWaveStyle.entries.map { it.label }
        spWaveStyle.adapter = createCockpitSpinnerAdapter(styleLabels)
        spWaveStyle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val style = VoiceWaveStyle.entries.getOrElse(position) { VoiceWaveStyle.AURORA_RIBBON }
                previewWaveView.setWaveStyle(style)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun loadConfigToUi(config: VoiceAssistantConfig) {
        val provider = if (config.provider.isVisibleInUi) config.provider else VoiceProvider.DOUBAO
        ignoreProviderCallback = true
        spProvider.setSelection(VoiceProvider.visibleEntries.indexOf(provider).coerceAtLeast(0))
        ignoreProviderCallback = false

        val isQwen = provider == VoiceProvider.QWEN
        val isDoubao = provider == VoiceProvider.DOUBAO
        val hasPreset = !isDoubao
        rowStepFunPreset.visibility = if (hasPreset) View.VISIBLE else View.GONE
        rowQwenWorkspace.visibility = if (isQwen) View.VISIBLE else View.GONE
        rowVoiceAddress.visibility = if (isQwen) View.GONE else View.VISIBLE
        rowQuic.visibility = if (isDoubao) View.VISIBLE else View.GONE
        tvFrontierLabel.visibility = if (isDoubao) View.VISIBLE else View.GONE
        etFrontierUrl.visibility = if (isDoubao) View.VISIBLE else View.GONE

        tvApiKeyLabel.text = apiKeyLabel(provider)
        etApiKey.hint = apiKeyHint(provider)

        if (hasPreset) {
            val descriptors = presetDescriptorsFor(provider)
            val selectedIndex = presetIndexFor(config)
            val selectedPreset = descriptors[selectedIndex]
            tvPresetLabel.text = presetSectionLabel(provider)
            ignoreRealtimePresetCallback = true
            spStepFunPreset.adapter = createCockpitSpinnerAdapter(descriptors.map { it.label })
            spStepFunPreset.setSelection(selectedIndex)
            ignoreRealtimePresetCallback = false
            tvStepFunPresetHint.text = selectedPreset.hint

            val (apiKey, model, url, voiceId) = when (provider) {
                VoiceProvider.STEPFUN -> Quad(config.stepFunApiKey, config.stepFunModel, config.stepFunUrl, config.stepFunVoiceId)
                VoiceProvider.QWEN -> Quad(config.qwenApiKey, config.qwenModel, config.qwenUrl, config.qwenVoiceId)
                VoiceProvider.GLM -> Quad(config.glmApiKey, config.glmModel, config.glmUrl, config.glmVoiceId)
                VoiceProvider.BAIDU -> Quad(config.baiduApiKey, config.baiduModel, config.baiduUrl, config.baiduVoiceId)
                VoiceProvider.DOUBAO -> Quad(config.apiKey, config.modelVersion, config.dialogAddress, config.voiceId)
            }
            etApiKey.setText(apiKey)
            if (isQwen) {
                etQwenWorkspace.setText(url)
            }
            etModel.setText(model)
            etModel.hint = defaultModelFor(provider)
            etAddress.setText(url)
            etAddress.hint = defaultUrlFor(provider)
            setVoicePresetList(voiceId, selectedPreset.voicePresets)
            setAdvancedExpanded(selectedPreset.isCustom)
        } else {
            etApiKey.setText(config.apiKey)
            etModel.setText(config.modelVersion)
            etModel.hint = VoiceAssistantConfig.DEFAULT_MODEL_VERSION
            etAddress.setText(config.dialogAddress)
            etAddress.hint = VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS
            setVoicePresetList(config.voiceId, VoiceAssistantConfig.VOICE_PRESETS)
            setAdvancedExpanded(false)
        }

        switchQuic.isChecked = config.useQuicTransport
        etFrontierUrl.setText(config.frontierUrl)
        switchFloatingBall.isChecked = config.showFloatingBall
        spWaveStyle.setSelection(config.waveStyle.ordinal)
        previewWaveView.setWaveStyle(config.waveStyle)

        switchTools.isChecked = config.enableVehicleTools
        switchDoorLock.isChecked = config.allowDoorLockTool
        switchGreeting.isChecked = config.enableGreeting
        etGreeting.setText(config.greetingText)
        val timeoutIndex = idleTimeoutOptions.indexOf(config.idleTimeoutSeconds).let {
            if (it >= 0) it else 1
        }
        spIdleTimeout.setSelection(timeoutIndex)
        etInstructions.setText(config.customInstructions)
        updateDoubaoKeyWarning(config)
    }

    private fun readConfigFromUi(): VoiceAssistantConfig {
        val timeout = idleTimeoutOptions.getOrElse(spIdleTimeout.selectedItemPosition) {
            VoiceAssistantConfig.DEFAULT_IDLE_TIMEOUT_SECONDS
        }
        val stored = VoiceAssistantConfigStore.load(this)
        val provider = selectedProvider()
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
        if (provider == VoiceProvider.DOUBAO) {
            return common.copy(
                apiKey = etApiKey.text.toString().trim(),
                dialogAddress = etAddress.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS },
                frontierUrl = etFrontierUrl.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_FRONTIER_URL },
                useQuicTransport = switchQuic.isChecked,
                modelVersion = etModel.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_MODEL_VERSION },
                voiceId = etVoiceId.text.toString().trim().ifEmpty { VoiceAssistantConfig.DEFAULT_VOICE_ID }
            )
        }

        val apiKey = etApiKey.text.toString().trim()
        val model = etModel.text.toString().trim().ifEmpty { defaultModelFor(provider) }
        val url = if (provider == VoiceProvider.QWEN) {
            etQwenWorkspace.text.toString().trim().ifEmpty { defaultUrlFor(provider) }
        } else {
            etAddress.text.toString().trim().ifEmpty { defaultUrlFor(provider) }
        }
        val selectedPreset = selectedRealtimePreset(provider)
        val voiceId = etVoiceId.text.toString().trim().ifEmpty {
            selectedPreset.defaultVoiceId.ifBlank { defaultVoiceIdFor(provider) }
        }

        val updated = when (provider) {
            VoiceProvider.STEPFUN -> {
                val chosen = StepFunPreset.entries.getOrNull(spStepFunPreset.selectedItemPosition)
                    ?: StepFunPreset.AUDIO_3_PAYG
                val effective = when {
                    chosen == StepFunPreset.CUSTOM -> StepFunPreset.CUSTOM
                    chosen.matches(model, url) -> chosen
                    else -> StepFunPreset.infer(model, url)
                }
                syncPresetUi(effective.ordinal, effective.hint, voiceId, effective.voicePresets)
                common.copy(
                    stepFunApiKey = apiKey,
                    stepFunPreset = effective,
                    stepFunUrl = url,
                    stepFunModel = model,
                    stepFunVoiceId = voiceId
                )
            }
            VoiceProvider.QWEN -> {
                val chosen = QwenPreset.entries.getOrNull(spStepFunPreset.selectedItemPosition)
                    ?: QwenPreset.AUDIO_31_FLASH
                val effective = when {
                    chosen == QwenPreset.CUSTOM -> QwenPreset.CUSTOM
                    chosen.matches(model, url) -> chosen
                    else -> QwenPreset.infer(model, url)
                }
                syncPresetUi(effective.ordinal, effective.hint, voiceId, effective.voicePresets)
                common.copy(
                    qwenApiKey = apiKey,
                    qwenPreset = effective,
                    qwenUrl = url,
                    qwenModel = model,
                    qwenVoiceId = voiceId
                )
            }
            VoiceProvider.GLM -> {
                val chosen = GlmPreset.entries.getOrNull(spStepFunPreset.selectedItemPosition)
                    ?: GlmPreset.REALTIME_FLASH
                val effective = when {
                    chosen == GlmPreset.CUSTOM -> GlmPreset.CUSTOM
                    chosen.matches(model, url) -> chosen
                    else -> GlmPreset.infer(model, url)
                }
                syncPresetUi(effective.ordinal, effective.hint, voiceId, effective.voicePresets)
                common.copy(
                    glmApiKey = apiKey,
                    glmPreset = effective,
                    glmUrl = url,
                    glmModel = model,
                    glmVoiceId = voiceId
                )
            }
            VoiceProvider.BAIDU -> {
                val chosen = BaiduPreset.entries.getOrNull(spStepFunPreset.selectedItemPosition)
                    ?: BaiduPreset.FLEX_V1
                val effective = when {
                    chosen == BaiduPreset.CUSTOM -> BaiduPreset.CUSTOM
                    chosen.matches(model, url) -> chosen
                    else -> BaiduPreset.infer(model, url)
                }
                syncPresetUi(effective.ordinal, effective.hint, voiceId, effective.voicePresets)
                common.copy(
                    baiduApiKey = apiKey,
                    baiduPreset = effective,
                    baiduUrl = url,
                    baiduModel = model,
                    baiduVoiceId = voiceId
                )
            }
            VoiceProvider.DOUBAO -> common
        }
        return updated
    }

    private fun syncPresetUi(index: Int, hint: String, voiceId: String, presets: List<VoicePreset>) {
        ignoreRealtimePresetCallback = true
        spStepFunPreset.setSelection(index)
        ignoreRealtimePresetCallback = false
        tvStepFunPresetHint.text = hint
        setVoicePresetList(voiceId, presets)
    }

    private fun voicePresets(): List<VoicePreset> {
        val provider = selectedProvider()
        return if (provider != VoiceProvider.DOUBAO) {
            selectedRealtimePreset(provider).voicePresets
        } else {
            VoiceAssistantConfig.VOICE_PRESETS
        }
    }

    private fun selectedProvider(): VoiceProvider {
        return VoiceProvider.visibleEntries.getOrNull(spProvider.selectedItemPosition) ?: VoiceProvider.DOUBAO
    }

    private fun selectedRealtimePreset(provider: VoiceProvider): PresetDescriptor {
        val descriptors = presetDescriptorsFor(provider)
        return descriptors.getOrNull(spStepFunPreset.selectedItemPosition) ?: descriptors.first()
    }

    private fun applyPresetToUi(preset: PresetDescriptor) {
        tvStepFunPresetHint.text = preset.hint
        if (!preset.isCustom) {
            etModel.setText(preset.model)
            if (selectedProvider() == VoiceProvider.QWEN) {
                val existing = etQwenWorkspace.text.toString().trim()
                val targetUrl = existing.ifEmpty { preset.url }
                etQwenWorkspace.setText(targetUrl)
                etAddress.setText(targetUrl)
            } else {
                etAddress.setText(preset.url)
            }
            etVoiceId.setText(preset.defaultVoiceId)
        }
        setVoicePresetList(etVoiceId.text.toString().trim(), preset.voicePresets)
        setAdvancedExpanded(preset.isCustom)
    }

    private fun setAdvancedExpanded(expanded: Boolean) {
        advancedExpanded = expanded
        sectionAdvanced.visibility = if (expanded) View.VISIBLE else View.GONE
        btnToggleAdvanced.text = if (expanded) {
            "高级连接设置（模型 / 地址） ▾"
        } else {
            "高级连接设置（模型 / 地址） ▸"
        }
    }

    private fun setVoicePresetList(voiceId: String, presets: List<VoicePreset>) {
        spVoicePreset.adapter = createCockpitSpinnerAdapter(presets.map { it.label } + "自定义音色")
        ignorePresetCallback = true
        val presetIndex = presets.indexOfFirst { it.id == voiceId }
        spVoicePreset.setSelection(if (presetIndex >= 0) presetIndex else presets.size)
        etVoiceId.visibility = if (presetIndex >= 0) View.GONE else View.VISIBLE
        ignorePresetCallback = false
    }

    private fun bindActions() {
        btnToggleAdvanced.setOnClickListener {
            setAdvancedExpanded(!advancedExpanded)
        }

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
            updateDoubaoKeyWarning(cfg)
            VoiceAssistantConfigStore.save(this, cfg)
            FloatVoiceBallManager.setEnabled(this, cfg.showFloatingBall)
            FloatVoiceAssistantManager.applyWaveStyle(cfg.waveStyle)
            Toast.makeText(this, R.string.voice_cfg_saved, Toast.LENGTH_SHORT).show()
            refreshStatuses()
        }

        btnTest.setOnClickListener {
            val cfg = readConfigFromUi()
            updateDoubaoKeyWarning(cfg)
            VoiceAssistantConfigStore.save(this, cfg)
            FloatVoiceBallManager.setEnabled(this, cfg.showFloatingBall)
            FloatVoiceAssistantManager.applyWaveStyle(cfg.waveStyle)
            val apiKey = cfg.effectiveApiKeyForProvider()
            if (apiKey.isEmpty()) {
                Toast.makeText(this, R.string.voice_cfg_need_key_toast, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FloatVoiceAssistantManager.showAndStart(this)
        }
    }

    private fun refreshStatuses() {
        val provider = selectedProvider()
        if (provider != VoiceProvider.DOUBAO) {
            tvEnvStatus.text = "● ${selectedRealtimePreset(provider).shortLabel}"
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

        val aecOk = VoiceEngineManager.isAecModelReady(this, provider)
        tvAecStatus.text = when (provider) {
            VoiceProvider.QWEN -> if (aecOk) "● AOQ SDK 内置 3A/AEC" else "● AOQ SDK 未就绪"
            VoiceProvider.DOUBAO -> if (aecOk) "● AEC 模型已就绪" else "● AEC 模型缺失"
            VoiceProvider.STEPFUN, VoiceProvider.GLM, VoiceProvider.BAIDU ->
                "● ${PcmAudioIo.aecModeLabel()}"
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

    private fun presetDescriptorsFor(provider: VoiceProvider): List<PresetDescriptor> {
        return when (provider) {
            VoiceProvider.STEPFUN -> StepFunPreset.entries.map {
                PresetDescriptor(
                    id = it.id,
                    label = it.label,
                    shortLabel = it.shortLabel,
                    model = it.model,
                    url = it.url,
                    defaultVoiceId = it.defaultVoiceId,
                    voicePresets = it.voicePresets,
                    hint = it.hint,
                    isCustom = it == StepFunPreset.CUSTOM
                )
            }
            VoiceProvider.QWEN -> QwenPreset.entries.map { it.toDescriptor() }
            VoiceProvider.GLM -> GlmPreset.entries.map { it.toDescriptor() }
            VoiceProvider.BAIDU -> BaiduPreset.entries.map { it.toDescriptor() }
            VoiceProvider.DOUBAO -> emptyList()
        }
    }

    private fun RealtimePresetOption.toDescriptor(): PresetDescriptor {
        return PresetDescriptor(
            id = id,
            label = label,
            shortLabel = shortLabel,
            model = model,
            url = url,
            defaultVoiceId = defaultVoiceId,
            voicePresets = voicePresets,
            hint = hint,
            isCustom = isCustom
        )
    }

    private fun presetIndexFor(config: VoiceAssistantConfig): Int {
        return when (config.provider) {
            VoiceProvider.STEPFUN -> config.stepFunPreset.ordinal
            VoiceProvider.QWEN -> config.qwenPreset.ordinal
            VoiceProvider.GLM -> config.glmPreset.ordinal
            VoiceProvider.BAIDU -> config.baiduPreset.ordinal
            VoiceProvider.DOUBAO -> 0
        }
    }

    private fun presetSectionLabel(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.STEPFUN -> "StepFun 接入预设"
            VoiceProvider.QWEN -> "阿里云 Qwen-Audio 3.1 接入预设（AOQ SDK）"
            VoiceProvider.GLM -> "智谱接入预设"
            VoiceProvider.BAIDU -> "百度接入预设"
            VoiceProvider.DOUBAO -> ""
        }
    }

    private fun apiKeyLabel(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.DOUBAO -> "豆包语音引擎 API Key（通常为 UUID，留空则使用构建时 local.properties）"
            VoiceProvider.STEPFUN -> "StepFun API Key（留空则使用构建时 local.properties）"
            VoiceProvider.QWEN -> "阿里云百炼 API Key（留空则使用构建时 local.properties）"
            VoiceProvider.GLM -> "智谱 BigModel API Key（留空则使用构建时 local.properties）"
            VoiceProvider.BAIDU -> "百度 API Key / access_token（留空则使用构建时 local.properties）"
        }
    }

    private fun apiKeyHint(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.DOUBAO -> "请输入语音引擎 API Key（UUID 格式），不是火山方舟 ark- Key"
            VoiceProvider.STEPFUN -> "请输入 StepFun API Key"
            VoiceProvider.QWEN -> "请输入 sk- 开头的百炼 API Key"
            VoiceProvider.GLM -> "请输入智谱 API Key（id.secret）"
            VoiceProvider.BAIDU -> "请输入千帆 bce-v3/... 或 24.xxx access_token"
        }
    }

    private fun updateDoubaoKeyWarning(config: VoiceAssistantConfig) {
        val isArkKey = config.provider == VoiceProvider.DOUBAO &&
            config.effectiveApiKey().startsWith("ark-", ignoreCase = true)
        etApiKey.error = if (isArkKey) {
            "豆包语音需要语音引擎 API Key（通常为 UUID），不是火山方舟 ark- Key"
        } else {
            null
        }
    }

    private fun defaultModelFor(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.STEPFUN -> VoiceAssistantConfig.DEFAULT_STEPFUN_MODEL
            VoiceProvider.QWEN -> VoiceAssistantConfig.DEFAULT_QWEN_MODEL
            VoiceProvider.GLM -> VoiceAssistantConfig.DEFAULT_GLM_MODEL
            VoiceProvider.BAIDU -> VoiceAssistantConfig.DEFAULT_BAIDU_MODEL
            VoiceProvider.DOUBAO -> VoiceAssistantConfig.DEFAULT_MODEL_VERSION
        }
    }

    private fun defaultUrlFor(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.STEPFUN -> VoiceAssistantConfig.DEFAULT_STEPFUN_URL
            VoiceProvider.QWEN -> VoiceAssistantConfig.DEFAULT_QWEN_URL
            VoiceProvider.GLM -> VoiceAssistantConfig.DEFAULT_GLM_URL
            VoiceProvider.BAIDU -> VoiceAssistantConfig.DEFAULT_BAIDU_URL
            VoiceProvider.DOUBAO -> VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS
        }
    }

    private fun defaultVoiceIdFor(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.STEPFUN -> VoiceAssistantConfig.DEFAULT_STEPFUN_VOICE_ID
            VoiceProvider.QWEN -> VoiceAssistantConfig.DEFAULT_QWEN_VOICE_ID
            VoiceProvider.GLM -> VoiceAssistantConfig.DEFAULT_GLM_VOICE_ID
            VoiceProvider.BAIDU -> VoiceAssistantConfig.DEFAULT_BAIDU_VOICE_ID
            VoiceProvider.DOUBAO -> VoiceAssistantConfig.DEFAULT_VOICE_ID
        }
    }

    private data class Quad(val a: String, val b: String, val c: String, val d: String)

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
