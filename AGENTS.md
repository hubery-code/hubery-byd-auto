# Hubery BYD Auto 仓库工作规范

## 项目简介
- 比亚迪 DiLink 车机控制 App（`com.hubery.byd.auto`），Kotlin / Java 单模块 Android 工程。
- 主要模块：`manager/`（车控与系统能力）、`service/`（前台服务、无障碍、BLE）、`sdk/`（BYD SDK 反射包装）、`adb/`（本地 ADB 客户端）、`ui/`、`voice/`。

## 构建与版本
- 版本基线见 `gradle.properties`（当前 `2.0.0` / `20000`）。
- 测试：`.\gradlew.bat test`；社区版：`.\gradlew.bat assembleCommunityDebug`；官方版：`.\gradlew.bat assembleOfficialRelease`。
- product flavor：`community` / `official`；本地配置模板见 `local.properties.example`。

## 敏感信息
- `local.properties`、API Key、诊断 token、签名密钥、车机原始日志和逆向材料不得提交到仓库。
- 不要在日志、文档或提交信息中输出 token、密码、私钥或完整 MAC/IP 等敏感值。
