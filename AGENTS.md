# Hubery BYD Auto 仓库工作规范

## 项目上下文入口
- 涉及本项目的编译、调试、功能开发、车机测试、BYD SDK、UI、规则引擎、BLE、导航栏、升级或排障时，先阅读 [byd-auto-context SKILL](.agents/skills/byd-auto-context/SKILL.md)。

## 极空间 NAS 默认上传规则（本项目 APK）
- **CLI Profile**：统一默认使用 `--profile stepcode`（不要使用 `--profile default`，也不要对 `default` 发起 `login`）。
- **默认上传目录**：`/sata11/public/aiAgent/`
- **本地产物路径**：`app/build/outputs/apk/debug/hubery-byd-auto-<versionName>-<versionCode>-debug.apk`（版本号定义在 `gradle.properties`）
- **远端目标路径**：`/sata11/public/aiAgent/hubery-byd-auto-<versionName>-<versionCode>-debug.apk`
- **默认执行策略**：
  - 当用户明确要求「打包并上传到极空间」或「上传到极空间」时，视为已授权上传至上述默认目录，直接执行上传（传 `--yes`），**无需再次询问目标路径**。
  - 若目标目录已存在同版本号 APK 且用户未指定覆盖，默认先在 `gradle.properties` 中递增 `appVersionCode`（+1）与补丁版本号 `appVersionName` 再打包上传，避免同名冲突。
  - 上传完成后，必须通过 `file info` 核对远端文件 `size` 与本地 APK 字节大小一致。
- **Windows PowerShell 5.1 注意**：使用 `zspace-cli` 的 `--params-file` 传参时，JSON 文件必须写入**无 BOM 的 UTF-8** 编码（例如 `[System.IO.File]::WriteAllText(..., [System.Text.UTF8Encoding]::new($false))`），并在上传完成后删除临时参数文件。
