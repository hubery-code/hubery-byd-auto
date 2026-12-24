# Hubery BYD Auto 仓库工作规范

## 项目上下文入口
- 涉及本项目的编译、调试、功能开发、车机测试、BYD SDK、UI、规则引擎、BLE、导航栏、升级或排障时，先阅读 [byd-auto-context SKILL](.agents/skills/byd-auto-context/SKILL.md)。

## 敏感信息
- `local.properties`、API Key、诊断 token、签名密钥、车机原始日志和逆向材料不得提交到仓库。
- 不要在日志、文档或提交信息中输出 token、密码、私钥或完整 MAC/IP 等敏感值。
