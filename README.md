# Hubery BYD Auto

[![CI](https://github.com/hubery-code/hubery-byd-auto/actions/workflows/ci.yml/badge.svg)](https://github.com/hubery-code/hubery-byd-auto/actions/workflows/ci.yml)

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
| 当前版本 | 2.0.0 (20000) |
| 社区版 Debug APK | `app/build/outputs/apk/community/debug/hubery-byd-auto-2.0.0-20000-communityDebug.apk` |

APK 命名规则：`hubery-byd-auto-<versionName>-<versionCode>-<variantName>.apk`，版本值读取自 `gradle.properties`。

## 构建与测试

```powershell
.\gradlew.bat test
.\gradlew.bat assembleCommunityDebug
adb install -r app/build/outputs/apk/community/debug/hubery-byd-auto-2.0.0-20000-communityDebug.apk
```

官方版使用 `.\gradlew.bat assembleOfficialRelease` 构建（需要先配置 release 签名，见下文）。

## 渠道与发布

项目按 `distribution` 维度分为两个 product flavor，共用包名 `com.hubery.byd.auto`：

| Flavor | 用途 | 默认行为 |
|---|---|---|
| `community` | 开源社区构建 | 升级服务器、诊断上传、豆包/StepFun Key 均默认留空，相关功能需用户自行配置 |
| `official` | 作者私有签名发布 | 通过本地 `local.properties` 或环境变量注入升级地址、诊断配置、豆包/StepFun Key |

- 两个渠道共用包名，但签名不同时无法互相覆盖安装，可防止自编译包冒充官方包。
- 官方版发布时建议在 `update.signing.cert.sha256` 固定官方签名证书指纹，`AppUpdateManager` 会在安装前校验下载 APK 的签名证书。
- 社区版未配置 `update.signing.cert.sha256` 时跳过签名校验，方便自行分发。

### 官方版与校验

- 官方版由作者使用私有 release 签名构建，通过 `https://byd.ai-hubery.cloud` 的升级服务分发。
- 官方版签名证书 SHA-256：
  `3D:D9:45:AA:20:BA:6E:64:56:86:5A:34:B9:53:7A:02:7D:11:D7:AB:E9:98:B7:2A:49:24:3E:A9:B5:FC:12:D3`
- 安装或更新官方版前，请确认 APK 签名证书与该指纹一致。

## 车机安装

优先使用 `adb install -r`。如果车机 ADB 直连安装中断或失败，先拷贝到 `/data/local/tmp`，再在车机本地执行安装：

```powershell
adb push app/build/outputs/apk/community/debug/hubery-byd-auto-2.0.0-20000-communityDebug.apk /data/local/tmp/hubery-byd-auto.apk
adb shell pm install -r /data/local/tmp/hubery-byd-auto.apk
```

## 首次安装初始化

全新车机安装后，首次打开 App 会自动进入“首次安装向导”，按三步完成初始化：

1. **开启车机 ADB**：点击“打开 BYD ADB 开关”，优先跳转 `com.byd.byddevelopmenttools/.ADBSettingsActivity`；找不到时回退到 Android 开发者选项。DiLink 4.0 也可在“车辆设置 → DiLink → 版本管理”连续点击“恢复出厂设置”文字约 10 次进入调试页，只开启 USB 调试和无线 ADB。
2. **一键自动授权**：通过本地 ADB（`127.0.0.1:<service.adb.tcp.port>`，默认 5555）授予运行时权限、系统设置权限、悬浮窗、未知来源安装、后台白名单，并写入无障碍服务。结果以回读到的真实状态为准。
3. **无法开启 ADB 时手动兜底**：向导提供无障碍、悬浮窗、自启动管理、运行时权限等系统设置入口；核心功能只需“悬浮窗 + 无障碍 + 定位与蓝牙”即可使用，静默安装/应用冻结/全局沉浸等高级能力才依赖 ADB。

首页在核心授权未完成时会保留“首次安装初始化”横幅，车机工具箱也有“初始化向导”入口。

## 本地配置

`local.properties` 已被 `.gitignore` 忽略，不会随仓库分发。按需填写：

```properties
# 豆包语音默认 API Key（可选）
doubao.api.key=
# StepFun 实时语音默认 API Key（可选）
stepfun.api.key=
# 诊断日志上传地址与 token（可选，留空则禁用上传）
diagnostic.upload.url=https://<your-host>/api/v1/diagnostics
diagnostic.upload.token=
# 版本检查与 APK 下载服务器（可选，留空则禁用在线升级）
update.base.url=https://<your-host>
# 官方 APK 签名证书 SHA-256，用于校验更新包（可选，留空跳过校验）
update.signing.cert.sha256=
# Release 签名（官方版发布用）
release.keystore.path=
release.keystore.storePassword=
release.keystore.keyAlias=
release.keystore.keyPassword=
# 固定 debug 签名密钥（可选，留空则使用 Android 默认 debug 签名）
debug.keystore.path=
# 如密钥不是默认密码，可补充以下三项
debug.keystore.storePassword=android
debug.keystore.keyAlias=androiddebugkey
debug.keystore.keyPassword=android
```

模板见 [local.properties.example](local.properties.example)。上述配置也支持同名环境变量（如 `RELEASE_KEYSTORE_PATH`、`DOUBAO_API_KEY`），环境变量优先级高于 `local.properties`，适合 CI 注入。

语音设置页支持三种 StepFun 接入预设：

- `StepAudio 3 Realtime（按量付费）`：`stepaudio-3-realtime`，走 `/v1/realtime`。
- `StepAudio 2.5 Realtime（按量付费）`：`stepaudio-2.5-realtime`，走 `/v1/realtime`。
- `StepAudio 2.5 Realtime（Step Plan）`：`stepaudio-2.5-realtime`，走 `/step_plan/v1/realtime`，消耗 Step Plan Credit。

切换预设时会自动联动模型、WebSocket 地址和音色清单；也可选择“自定义 StepFun 接入”手动填写。

对应地址或 Key 留空时，诊断上传和在线升级会返回“未配置”提示，不影响其他功能。

## 安全说明

- 不要在日志、文档或提交中输出诊断 token、密码、私钥。
- 升级和诊断接口建议使用 HTTPS，正式发布前应配置可信域名与证书。
- 车控功能必须在安全车辆状态下由专业人员验证。

## 参与贡献

- [贡献指南](CONTRIBUTING.md)
- [隐私说明](PRIVACY.md)
- [安全策略](SECURITY.md)
- [更新日志](CHANGELOG.md)

## 开源许可

本项目基于 [GPL-3.0](LICENSE) 开源。本项目是第三方开源项目，与比亚迪官方无关。
