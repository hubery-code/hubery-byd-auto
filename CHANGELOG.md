# Changelog

## 2.1.0 (20100)

- 修复豆包语音错误分类，避免将 `-525/2009` 响应中的 `timeout` 元数据误报为连接超时。
- QUIC 传输或网络失败时自动降级 WebSocket 重试一次。
- 明确豆包语音引擎 API Key 类型提示，并对 `ark-` Key 给出警告。

## 2.0.0 (20000)

- 开源仓库初始化，版本基线重置为 2.0.0。
- 新增 `community` / `official` 两个 product flavor，私有配置仅注入官方版。
- 支持通过 `local.properties` 或环境变量注入升级地址、诊断配置、豆包 Key 和签名配置。
- 在线升级改为 HTTPS，并支持校验下载 APK 的签名证书 SHA-256。
- 本地 ADB 客户端迁入 `com.hubery.byd.auto.adb` 包。
