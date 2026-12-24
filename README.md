# Hubery BYD Auto

比亚迪 DiLink 车机控制 App，包名 `com.hubery.byd.auto`。通过 BYD 系统 SDK 反射接口控制空调、车窗、天窗、门锁、座椅等硬件，并提供自定义导航栏、按键映射、BLE 外设控制、360 全景按键、升级与诊断能力。

## 兼容环境

- 目标平台：比亚迪 DiLink 车机（Android 10 及以上，`arm64-v8a` / `armeabi-v7a`）
- 开发验证环境：DiLink 4.0 车机（Android 10 / API 29，1920×1080）
- 车机需开启本地 ADB（或按首次安装向导手动授权）后才能使用完整能力

## 快速信息

| 项目 | 值 |
|---|---|
| 语言 | Kotlin / Java |
| compileSdk / targetSdk | 34 |
| minSdk | 26 |
| Gradle / AGP | 8.5 / 8.2.0 |
| 当前版本 | 1.7.18 (26) |
| Debug APK | `app/build/outputs/apk/debug/hubery-byd-auto-1.7.18-26-debug.apk` |

APK 命名规则：`hubery-byd-auto-<versionName>-<versionCode>-<buildType>.apk`，版本值读取自 `gradle.properties`。

## 构建与测试

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
adb install -r app/build/outputs/apk/debug/hubery-byd-auto-1.7.18-26-debug.apk
```

## 车机安装

优先使用 `adb install -r`。如果车机 ADB 直连安装中断或失败，先拷贝到 `/data/local/tmp`，再在车机本地执行安装：

```powershell
adb push app/build/outputs/apk/debug/hubery-byd-auto-1.7.18-26-debug.apk /data/local/tmp/hubery-byd-auto.apk
adb shell pm install -r /data/local/tmp/hubery-byd-auto.apk
```

## 首次安装初始化

全新车机安装后，首次打开 App 会自动进入“首次安装向导”，按三步完成初始化：

1. **开启车机 ADB**：点击“打开 BYD ADB 开关”，优先跳转 `com.byd.byddevelopmenttools/.ADBSettingsActivity`；找不到时回退到 Android 开发者选项。DiLink 4.0 也可在“车辆设置 → DiLink → 版本管理”连续点击“恢复出厂设置”文字约 10 次进入调试页，只开启 USB 调试和无线 ADB。
2. **一键自动授权**：通过本地 ADB（`127.0.0.1:<service.adb.tcp.port>`，默认 5555）授予运行时权限、系统设置权限、悬浮窗、未知来源安装、后台白名单，并写入无障碍服务。结果以回读到的真实状态为准。
3. **无法开启 ADB 时手动兜底**：向导提供无障碍、悬浮窗、自启动管理、运行时权限等系统设置入口；核心功能只需“悬浮窗 + 无障碍 + 定位与蓝牙”即可使用，静默安装/应用冻结/全局沉浸等高级能力才依赖 ADB。

首页在核心授权未完成时会保留“首次安装初始化”横幅，车机工具箱也有“初始化向导”入口。详细流程与排查见 [首次安装与初始化引导](.agents/skills/byd-auto-context/references/onboarding.md)。

## 文档入口

AI 协作和后续开发优先阅读：

- [项目知识库](.agents/skills/byd-auto-context/SKILL.md)
- [项目结构](.agents/skills/byd-auto-context/references/project-structure.md)
- [BYD SDK](.agents/skills/byd-auto-context/references/byd-sdk-api.md)
- [构建部署](.agents/skills/byd-auto-context/references/build-deploy.md)
- [车机测试](.agents/skills/byd-auto-context/references/car-testing.md)
- [已知问题](.agents/skills/byd-auto-context/references/known-issues.md)
- [无障碍现状](.agents/skills/byd-auto-context/references/accessibility-plan.md)
- [首次安装与初始化引导](.agents/skills/byd-auto-context/references/onboarding.md)

## 本地配置

`local.properties` 已被 `.gitignore` 忽略，不会随仓库分发。按需填写：

```properties
# 豆包语音默认 API Key（可选）
doubao.api.key=
# 诊断日志上传地址与 token（可选，留空则禁用上传）
diagnostic.upload.url=http://<your-host>/api/v1/diagnostics
diagnostic.upload.token=
# 版本检查与 APK 下载服务器（可选，留空则禁用在线升级）
update.base.url=http://<your-host>
```

对应地址或 Key 留空时，诊断上传和在线升级会返回“未配置”提示，不影响其他功能。

## 安全说明

- 不要在日志、文档或提交中输出诊断 token、密码、私钥。
- 升级和诊断接口建议使用 HTTPS，正式发布前应配置可信域名与证书。
- 车控功能必须在安全车辆状态下由专业人员验证。
