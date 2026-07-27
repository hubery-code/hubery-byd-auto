package com.hubery.byd.auto.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.util.FileLogger

data class AppItem(val name: String, val packageName: String, val icon: Drawable, var isImmersive: Boolean)

class ImmersiveConfigActivity : BaseActivity() {

    private lateinit var rvAppList: RecyclerView
    private lateinit var btnApply: Button
    private lateinit var switchGlobal: Switch
    private lateinit var adapter: AppListAdapter
    private val appList = mutableListOf<AppItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_immersive_config)

        rvAppList = findViewById(R.id.rv_app_list)
        btnApply = findViewById(R.id.btn_apply)
        switchGlobal = findViewById(R.id.switch_global)

        rvAppList.layoutManager = LinearLayoutManager(this)
        adapter = AppListAdapter(appList)
        rvAppList.adapter = adapter

        switchGlobal.setOnCheckedChangeListener { _, isChecked ->
            rvAppList.alpha = if (isChecked) 0.5f else 1.0f
        }

        btnApply.setOnClickListener {
            applyImmersiveSettings()
        }

        loadApps()
    }

    private fun loadApps() {
        Thread {
            val pm = packageManager
            val packages = pm.getInstalledPackages(PackageManager.GET_META_DATA)
            val currentImmersivePkgs = getCurrentImmersivePackages()
            val isGlobal = currentImmersivePkgs.contains("*")

            val list = packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val name = pm.getApplicationLabel(appInfo).toString()
                val pkgName = pkgInfo.packageName
                val icon = pm.getApplicationIcon(appInfo)
                val isImmersive = isGlobal || currentImmersivePkgs.contains(pkgName)

                AppItem(name, pkgName, icon, isImmersive)
            }.sortedBy { it.name }

            runOnUiThread {
                switchGlobal.isChecked = isGlobal
                rvAppList.alpha = if (isGlobal) 0.5f else 1.0f
                appList.clear()
                appList.addAll(list)
                adapter.notifyDataSetChanged()
            }
        }.start()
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
            FileLogger.e("ImmersiveConfig", "Failed to read policy_control", e)
            emptySet()
        }
    }

    private fun applyImmersiveSettings() {
        val value = if (switchGlobal.isChecked) {
            "immersive.navigation=*"
        } else {
            val selectedPkgs = appList.filter { it.isImmersive }.map { it.packageName }
            if (selectedPkgs.isEmpty()) "null" else "immersive.navigation=" + selectedPkgs.joinToString(",")
        }

        try {
            Settings.Global.putString(contentResolver, "policy_control", value)
            
            // 先隐藏，强制使用最新的 Context 重建
            FloatNavBarManager.hide()
            
            // 尝试通过无障碍服务唤起高层级悬浮窗
            val intent = android.content.Intent("com.hubery.byd.auto.ACTION_SHOW_NAV_BAR")
            intent.setPackage("com.hubery.byd.auto")
            sendBroadcast(intent)
            
            // 延迟一点时间如果没显示，就降级用普通 Context 显示
            window.decorView.postDelayed({
                if (!FloatNavBarManager.isShowing) {
                    FloatNavBarManager.show(this)
                }
            }, 500)
            
            // 请求悬浮窗权限
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "设置成功，请授权悬浮窗权限", Toast.LENGTH_SHORT).show()
                startActivity(android.content.Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "设置成功！", Toast.LENGTH_SHORT).show()
            }
            
        } catch (e: SecurityException) {
            FileLogger.e("ImmersiveConfig", "SecurityException when writing policy_control", e)
            Toast.makeText(this, "缺少权限！请在电脑或车机执行：\nadb shell pm grant com.hubery.byd.auto android.permission.WRITE_SECURE_SETTINGS", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            FileLogger.e("ImmersiveConfig", "Error writing policy_control", e)
            Toast.makeText(this, "设置失败: \${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}

class AppListAdapter(private val items: List<AppItem>) : RecyclerView.Adapter<AppListAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.iv_app_icon)
        val tvName: TextView = view.findViewById(R.id.tv_app_name)
        val tvPkg: TextView = view.findViewById(R.id.tv_app_pkg)
        val switchImmersive: Switch = view.findViewById(R.id.switch_immersive)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app_list, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.ivIcon.setImageDrawable(item.icon)
        holder.tvName.text = item.name
        holder.tvPkg.text = item.packageName
        holder.switchImmersive.isChecked = item.isImmersive

        holder.switchImmersive.setOnCheckedChangeListener { _, isChecked ->
            item.isImmersive = isChecked
        }
    }

    override fun getItemCount() = items.size
}
