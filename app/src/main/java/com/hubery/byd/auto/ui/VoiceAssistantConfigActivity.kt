package com.hubery.byd.auto.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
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
import com.hubery.byd.auto.voice.VoiceSessionState
import com.hubery.byd.auto.voice.VoiceSubtitleAnchor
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
    private lateinit var spVoicePreset: Spinner
    private lateinit var etVoiceId: EditText
    private lateinit var switchQuic: SwitchMaterial
    private lateinit var switchFloatingBall: SwitchMaterial
    private lateinit var spWaveStyle: Spinner
    private lateinit var previewWaveView: VoiceWaveView
    private lateinit var gridSubtitlePos: GridLayout
    private lateinit var tvSubtitlePosHint: TextView
    private lateinit var previewSubtitle: TextView
    private val subtitlePosRings = mutableListOf<View>()
    private val subtitlePosPills = mutableListOf<View>()
    private var selectedSubtitleAnchor: VoiceSubtitleAnchor = VoiceSubtitleAnchor.BOTTOM_CENTER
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
        spVoicePreset = findViewById(R.id.sp_voice_preset)
        etVoiceId = findViewById(R.id.et_voice_id)
        switchQuic = findViewById(R.id.switch_voice_quic)
        switchFloatingBall = findViewById(R.id.switch_voice_floating_ball)
        spWaveStyle = findViewById(R.id.sp_voice_wave_style)
        previewWaveView = findViewById(R.id.preview_voice_wave)
        previewWaveView.setPreviewMode(true)
        previewWaveView.setSessionState(VoiceSessionState.LISTENING)
        gridSubtitlePos = findViewById(R.id.grid_voice_subtitle_pos)
        tvSubtitlePosHint = findViewById(R.id.tv_voice_subtitle_pos_hint)
        previewSubtitle = findViewById(R.id.preview_voice_subtitle)
        buildSubtitlePositionGrid()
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

    /** 九宫格格子：ripple 背景一层 + 选中描边一层 + 字幕药丸示意一层，按 Anchor 顺序 3×3 排列 */
    private fun buildSubtitlePositionGrid() {
        val density = resources.displayMetrics.density
        val cellMarginPx = (3 * density).toInt()
        // ripple 背景取主题属性；拿完立即 recycle，避免泄漏
        val rippleAttrs = theme.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        val rippleRes = rippleAttrs.getResourceId(0, 0)
        rippleAttrs.recycle()
        val cellSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
        val matchParent = ViewGroup.LayoutParams.MATCH_PARENT

        VoiceSubtitleAnchor.entries.forEach { anchor ->
            val ring = View(this).apply {
                setBackgroundResource(R.drawable.bg_voice_subtitle_pos_selected)
                visibility = View.GONE
            }
            val pill = View(this).apply {
                setBackgroundResource(R.drawable.bg_voice_subtitle_pill)
                alpha = 0.35f
            }
            val cell = FrameLayout(this).apply {
                if (rippleRes != 0) setBackgroundResource(rippleRes)
                isClickable = true
                isFocusable = true
                contentDescription = getString(R.string.voice_subtitle_pos_cell_desc, anchor.label)
                setOnClickListener {
                    selectedSubtitleAnchor = anchor
                    renderSubtitlePositionUi()
                }
                addView(ring, FrameLayout.LayoutParams(matchParent, matchParent))
                addView(
                    pill,
                    FrameLayout.LayoutParams(
                        (44 * density).toInt(), (10 * density).toInt(), android.view.Gravity.CENTER
                    )
                )
            }
            cell.layoutParams = GridLayout.LayoutParams(cellSpec, cellSpec).apply {
                width = 0
                height = 0
                setMargins(cellMarginPx, cellMarginPx, cellMarginPx, cellMarginPx)
            }
            gridSubtitlePos.addView(cell)
            subtitlePosRings.add(ring)
            subtitlePosPills.add(pill)
        }
    }

    /** 九宫格选中态 + 示例字幕预览位置；悬浮按钮开启时九宫格变灰并提示"跟随悬浮按钮" */
    private fun renderSubtitlePositionUi() {
        val followBall = switchFloatingBall.isChecked
        gridSubtitlePos.alpha = if (followBall) 0.45f else 1f
        tvSubtitlePosHint.setText(
            if (followBall) R.string.voice_subtitle_pos_hint_follow else R.string.voice_subtitle_pos_hint_fixed
        )
        VoiceSubtitleAnchor.entries.forEachIndexed { index, anchor ->
            val selected = anchor == selectedSubtitleAnchor
            subtitlePosRings[index].visibility = if (selected) View.VISIBLE else View.GONE
            subtitlePosPills[index].alpha = if (selected) 1f else 0.35f
        }

        val marginPx = (10 * resources.displayMetrics.density).toInt()
        previewSubtitle.layoutParams = (previewSubtitle.layoutParams as FrameLayout.LayoutParams).apply {
            gravity = selectedSubtitleAnchor.row.gravity or selectedSubtitleAnchor.column.gravity
            setMargins(marginPx, marginPx, marginPx, marginPx)
        }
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
        selectedSubtitleAnchor = config.subtitlePosition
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

        // 放在最后：上面给开关赋值会先触发监听，用旧锚点渲染一次，这里用最终配置再渲染一遍兜底
        renderSubtitlePositionUi()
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
            subtitlePosition = selectedSubtitleAnchor,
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
        // 开关变化只影响提示文案和九宫格置灰；字幕位置本身由 loadConfigToUi 末尾统一渲染
        switchFloatingBall.setOnCheckedChangeListener { _, _ -> renderSubtitlePositionUi() }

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
            if (cfg.effectiveApiKey().isEmpty()) {
                Toast.makeText(this, R.string.voice_cfg_need_key_toast, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            FloatVoiceAssistantManager.showAndStart(this)
        }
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
    }
}
