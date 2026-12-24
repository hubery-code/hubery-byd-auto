# 参与贡献

感谢你愿意改进这个项目。

## 开发环境

- JDK 17
- Android SDK 34（compileSdk / targetSdk 34）
- Gradle Wrapper 8.5

## 常用命令

```powershell
# 运行全部单元测试（覆盖 community / official 两个 flavor）
.\gradlew.bat test

# 构建社区版 Debug APK
.\gradlew.bat assembleCommunityDebug

# 构建官方版 Release APK（需要本地配置 release 签名）
.\gradlew.bat assembleOfficialRelease
```

社区版 APK 输出位置：

```text
app/build/outputs/apk/community/debug/hubery-byd-auto-<versionName>-<versionCode>-communityDebug.apk
```

## 配置约定

- 本地配置放在 `local.properties`（已被 `.gitignore` 忽略），字段说明见 [local.properties.example](local.properties.example)。
- `community` flavor 不应包含任何私有配置；私有服务地址、Key、签名指纹只注入 `official` flavor。
- **禁止提交**：`local.properties`、任何 keystore、API Key、诊断 token、车机原始日志、逆向材料。
- 不要打印或记录 token、密码、私钥、完整 MAC/IP。

## 提交 PR

1. 先开 Issue 描述问题或需求，避免重复工作。
2. 保持改动聚焦，不要顺带重构无关代码。
3. 至少运行 `.\gradlew.bat test` 和 `.\gradlew.bat assembleCommunityDebug`。
4. 涉及车控、导航栏、ADB、BLE、升级、诊断的改动，请说明是否在真实车机上验证过。
5. 新增/修改车控指令时，同步检查 `BluetoothKeyManager`、`BleDeviceService`、`BodyworkActionManager` 等相关入口。

## 安全与合规

- 不要提交从第三方 APK 反编译得到的代码或资源，除非确认授权并注明来源。
- 发现安全问题请按 [SECURITY.md](SECURITY.md) 私下报告。
