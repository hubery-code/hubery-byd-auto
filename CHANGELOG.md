# Changelog

## 2.0.0 (20000)

- 开源仓库初始化，版本基线重置为 2.0.0。
- 新增 `community` / `official` 两个 product flavor，私有配置仅注入官方版。
- 支持通过 `local.properties` 或环境变量注入升级地址、诊断配置、豆包 Key 和签名配置。
- 在线升级改为 HTTPS，并支持校验下载 APK 的签名证书 SHA-256。
- 本地 ADB 客户端迁入 `com.hubery.byd.auto.adb` 包。
