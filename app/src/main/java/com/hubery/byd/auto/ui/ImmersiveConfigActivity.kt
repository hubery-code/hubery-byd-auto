package com.hubery.byd.auto.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.switchmaterial.SwitchMaterial
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.manager.LockScreenManager
import com.hubery.byd.auto.manager.RotationManager
import com.hubery.byd.auto.util.FileLogger

data class AppItem(
    val name: String,
    val packageName: String,
    val icon: Drawable,
    var isImmersive: Boolean
)

class ImmersiveConfigActivity : BaseActivity() {

    private lateinit var rvAppList: RecyclerView
    private lateinit var btnApply: MaterialButton
    private lateinit var switchGlobal: SwitchMaterial
    private lateinit var switchNavBar: SwitchMaterial
    private lateinit var switchForceLandscape: SwitchMaterial
    private lateinit var switchRealSleep: SwitchMaterial
    private lateinit var permissionStatus: TextView
    private lateinit var permissionDetail: TextView
    private lateinit var appCount: TextView
    private lateinit var listHint: TextView
    private lateinit var adapter: AppListAdapter
    private val appList = mutableListOf<AppItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_immersive_config)
        CockpitNavRailHelper.bind(this, CockpitTab.NAVBAR)

        bindViews()
        bindActions()
        configureAppList()
        refreshPermissionState()
        loadApps()
    }

    private fun bindViews() {
        rvAppList = findViewById(R.id.rv_app_list)
        btnApply = findViewById(R.id.btn_apply)
        switchGlobal = findViewById(R.id.switch_global)
        switchNavBar = findViewById(R.id.switch_nav_bar)
        switchForceLandscape = findViewById(R.id.switch_force_landscape)
        switchRealSleep = findViewById(R.id.switch_real_sleep)
        permissionStatus = findViewById(R.id.tv_permission_status)
        permissionDetail = findViewById(R.id.tv_permission_detail)
        appCount = findViewById(R.id.tv_app_count)
        listHint = findViewById(R.id.tv_list_hint)
    }

    private fun bindActions() {
        findViewById<View>(R.id.tab_navbar_layout).setOnClickListener {
            CockpitNavRailHelper.switchNavBarTab(this, NavBarLayoutActivity::class.java)
        }

        switchNavBar.isChecked = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("nav_bar_enabled", true)

        switchForceLandscape.isChecked = RotationManager.isForceLandscapeEnabled(this)
        switchForceLandscape.setOnCheckedChangeListener { _, isChecked ->
            RotationManager.setForceLandscapeEnabled(this, isChecked)
        }

        switchRealSleep.isChecked = LockScreenManager.isRealSleepEnabled(this)
        switchRealSleep.setOnCheckedChangeListener { _, isChecked ->
            LockScreenManager.setRealSleepEnabled(this, isChecked)
        }

        switchGlobal.setOnCheckedChangeListener { _, isChecked ->
            updateAppListState(isChecked)
        }

        btnApply.setOnClickListener {
            applyImmersiveSettings()
        }
    }

    private fun configureAppList() {
        rvAppList.layoutManager = GridLayoutManager(this, 2)
        adapter = AppListAdapter(appList) {
            updateAppSummary()
        }
        rvAppList.adapter = adapter
        updateAppListState(switchGlobal.isChecked)
    }

    private fun loadApps() {
        Thread {
            try {
                val pm = packageManager
                val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)
                val currentImmersivePkgs = getCurrentImmersivePackages()
                val isGlobal = currentImmersivePkgs.contains("*")

                val list = packages.mapNotNull { pkgInfo ->
                    val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                    val name = pm.getApplicationLabel(appInfo).toString()
                    val packageName = pkgInfo.packageName
                    val icon = pm.getApplicationIcon(appInfo)
                    val isImmersive = !isGlobal && currentImmersivePkgs.contains(packageName)

                    AppItem(name, packageName, icon, isImmersive)
                }.sortedBy { it.name }

                runOnUiThread {
                    switchGlobal.isChecked = isGlobal
                    appList.clear()
                    appList.addAll(list)
                    adapter.notifyDataSetChanged()
                    updateAppListState(isGlobal)
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Failed to load installed apps", e)
                runOnUiThread {
                    appCount.text = getString(R.string.immersive_apps_load_failed)
                }
            }
        }.start()
    }

    private fun updateAppListState(isGlobal: Boolean) {
        rvAppList.alpha = if (isGlobal) 0.42f else 1.0f
        adapter.setSelectionEnabled(!isGlobal)
        listHint.text = getString(
            if (isGlobal) {
                R.string.immersive_apps_global_hint
            } else {
                R.string.immersive_apps_select_hint
            }
        )
        updateAppSummary()
    }

    private fun updateAppSummary() {
        appCount.text = if (switchGlobal.isChecked) {
            getString(R.string.immersive_app_count_all, appList.size)
        } else {
            val selected = appList.count { it.isImmersive }
            getString(R.string.immersive_app_count_selected, selected, appList.size)
        }
    }

    private fun refreshPermissionState() {
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        permissionStatus.text = getString(
            if (granted) {
                R.string.immersive_permission_ready
            } else {
                R.string.immersive_permission_missing
            }
        )
        permissionStatus.setBackgroundResource(
            if (granted) R.drawable.bg_cockpit_pill_mint else R.drawable.bg_cockpit_pill_amber
        )
        permissionStatus.setTextColor(
            Color.parseColor(if (granted) "#7CEAC7" else "#FFC66D")
        )
        permissionDetail.text = getString(
            if (granted) {
                R.string.immersive_permission_description_ready
            } else {
                R.string.immersive_permission_description_missing
            }
        )
    }

    private fun getCurrentImmersivePackages(): Set<String> {
        return try {
            val policy = Settings.Global.getString(contentResolver, "policy_control") ?: ""
            if (policy.startsWith("immersive.navigation=") || policy.startsWith("immersive.full=")) {
                policy.substringAfter("=").split(",").toSet()
            } else {
                emptySet()
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to read policy_control", e)
            emptySet()
        }
    }

    private fun applyImmersiveSettings() {
        val value = if (switchGlobal.isChecked) {
            "immersive.navigation=*"
        } else {
            val selectedPackages = appList.filter { it.isImmersive }.map { it.packageName }
            if (selectedPackages.isEmpty()) {
                "null"
            } else {
                "immersive.navigation=" + selectedPackages.joinToString(",")
            }
        }
        val navBarEnabled = switchNavBar.isChecked

        try {
            Settings.Global.putString(contentResolver, "policy_control", value)
            getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("nav_bar_enabled", navBarEnabled)
                .apply()

            FloatNavBarManager.hide()
            if (navBarEnabled) {
                val intent = Intent("com.hubery.byd.auto.ACTION_SHOW_NAV_BAR")
                    .setPackage(packageName)
                sendBroadcast(intent)

                window.decorView.postDelayed({
                    if (!FloatNavBarManager.isShowing) {
                        FloatNavBarManager.show(this)
                    }
                }, 500)
            }

            if (
                navBarEnabled &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                !Settings.canDrawOverlays(this)
            ) {
                Toast.makeText(
                    this,
                    R.string.immersive_overlay_permission,
                    Toast.LENGTH_SHORT
                ).show()
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            } else {
                Toast.makeText(
                    this,
                    R.string.immersive_apply_success,
                    Toast.LENGTH_SHORT
                ).show()
            }
        } catch (e: SecurityException) {
            FileLogger.e(TAG, "SecurityException when writing policy_control", e)
            Toast.makeText(
                this,
                R.string.immersive_secure_permission_error,
                Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            FileLogger.e(TAG, "Error writing policy_control", e)
            Toast.makeText(
                this,
                getString(R.string.immersive_apply_failed, e.message ?: "unknown"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    companion object {
        private const val TAG = "ImmersiveConfig"
    }
}

class AppListAdapter(
    private val items: List<AppItem>,
    private val onSelectionChanged: () -> Unit
) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    private var selectionEnabled = true

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.iv_app_icon)
        val name: TextView = view.findViewById(R.id.tv_app_name)
        val packageName: TextView = view.findViewById(R.id.tv_app_pkg)
        val immersiveSwitch: SwitchMaterial = view.findViewById(R.id.switch_immersive)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app_list, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.icon.setImageDrawable(item.icon)
        holder.name.text = item.name
        holder.packageName.text = item.packageName

        holder.immersiveSwitch.setOnCheckedChangeListener(null)
        holder.immersiveSwitch.isChecked = item.isImmersive
        holder.immersiveSwitch.isEnabled = selectionEnabled
        holder.immersiveSwitch.setOnCheckedChangeListener { _, isChecked ->
            item.isImmersive = isChecked
            onSelectionChanged()
        }

        holder.itemView.isClickable = selectionEnabled
        holder.itemView.setOnClickListener {
            if (selectionEnabled) {
                holder.immersiveSwitch.isChecked = !holder.immersiveSwitch.isChecked
            }
        }
    }

    override fun getItemCount() = items.size

    fun setSelectionEnabled(enabled: Boolean) {
        if (selectionEnabled == enabled) return
        selectionEnabled = enabled
        notifyDataSetChanged()
    }
}
