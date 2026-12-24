# Hubery BYD Auto

比亚迪 DiLink 车机控制 App，包名 `com.hubery.byd.auto`。通过 BYD 系统 SDK 反射接口控制空调、车窗、天窗、门锁、座椅等硬件，并提供自定义导航栏、按键映射、BLE 外设控制、360 全景按键、升级与诊断能力。

## 车辆基本信息

> 采集日期：2026-12-12；来源：当前 ADB 连接车机的系统属性与显示信息。车辆名称取自系统默认名称，未读取或记录 VIN 等敏感标识。

| 项目 | 当前值 |
|---|---|
| 车辆品牌 | 比亚迪（BYD AUTO） |
| 车辆名称 | 唐 |
| 车机系统 | DiLink 4.0 |
| 车机型号 | DiLink4.0 For BYD AUTO |
| Android 版本 | 10（API 29） |
| Build ID | `QKQ1.210218.001` |
| 固件构建时间 | 2024-06-13 19:13:59 CST |
| 安全补丁日期 | 2023-02-05 |
| 硬件平台 | Qualcomm `lito`（`qcom`） |
| 车机硬件版本 | `V31.E34.00.32` |
| 屏幕 | 1920 × 1080，240 dpi |
| CPU ABI | `arm64-v8a` |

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

历史逆向材料位于 [source](source/README.md)，只用于理解原版实现，不代表当前 App 的指令表和架构。

## 安全说明

- 不要在日志或文档中输出诊断 token、密码、私钥。
- 升级和诊断接口当前使用 HTTP，正式发布建议尽快切换 HTTPS。
- 车控功能必须在安全车辆状态下由专业人员验证。
