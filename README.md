<div align="center">
<h1 id="kurobridge-pureje">
  <img src=".github/assets/wordmark.svg" alt="KuroBridge PureJE" width="800">
</h1>
<p>
  <a href="https://github.com/Kuro-Bridge/PureJE/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/Kuro-Bridge/PureJE/ci.yml?style=flat-square&label=CI" alt="CI"></a>&emsp;
  <a href="./LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue?style=flat-square" alt="License"></a>
</p>
</div>

**KuroBridge PureJE**（`kuroadapter-pure`）是 KuroBridge 的 Java 版纯净服务端实现，零 Node.js、零子进程、零 IPC，以纯 Java 实现 `kurobridge-ws` 服务端并与 [KuroProtocol](https://github.com/Kuro-Bridge/Protocol) 金样本逐帧对齐

## 模块

| 模块 | 覆盖平台 | 说明 |
| :--- | :--- | :--- |
| **`:core`** | 平台无关 | `kurobridge-ws` 服务端、帧编解码、会话状态机与金样本一致性门禁 |
| **`:plugins`** | **Paper / Spigot / BungeeCord / Velocity** | 聚合打包为单包 `plugins/build/libs/kuroadapter-pure-plugins-1.0.0.jar` |
| **`mods/`** | **Fabric / NeoForge** | 独立 Composite Build，通过 `includeBuild("..")` 消费 `:core` |

---

## 开发

- **工具链**：JDK 25（`:core` 与 `:plugins:bukkit` 为 Java 8 字节码 target），通过 [mise](https://mise.jdx.dev/) 统一入口

```bash
mise run build        # 编译 + spotlessCheck + 全部测试（= CI ./gradlew build）
mise run jar          # 确定性打包插件端 fat JAR（clean + :plugins:shadowJar）
mise run mods:build   # 独立构建 mods/（Fabric / NeoForge）
```

---

## 文档

完整文档路由见 [文档索引](./docs/README.md)：

- **架构与边界**：[架构总览](./docs/architecture/overview.md) · [线程模型](./docs/architecture/threading.md) · [平台事件矩阵](./docs/architecture/platform-events.md) · [已知边界](./docs/architecture/limits.md)
- **协议规格**：[线上格式](./docs/protocol/wire-format.md) · [会话与握手](./docs/protocol/session.md) · [帧目录](./docs/protocol/messages.md)
- **模块与开发**：[WS 服务端](./docs/modules/core-server.md) · [配置体系](./docs/modules/core-config.md) · [Paper 插件](./docs/modules/paper-plugin.md) · [命令链路](./docs/modules/paper-commands.md) · [构建与依赖](./docs/development/build.md) · [测试与门禁](./docs/development/testing.md) · [工程指南](./AGENTS.md)

---

## 状态

![Alt](https://repobeats.axiom.co/api/embed/4931b3cd416694c2bcfc9ad6868b9ca4dd561198.svg "Repobeats analytics image")

---

## English

**KuroBridge PureJE** (`kuroadapter-pure`) is the pure-Java implementation of the `kurobridge-ws` server for Minecraft Java Edition — no Node.js, no subprocess, and no IPC. Wire compatibility with [KuroProtocol](https://github.com/Kuro-Bridge/Protocol) is enforced against its golden fixtures in `:core` conformance tests.

- **Targets**: Unified plugin fat JAR (`Paper` / `Spigot` / `BungeeCord` / `Velocity`) via `:plugins:shadowJar`, plus standalone `mods/` (`Fabric` / `NeoForge`).
- **Build & Test**: `mise run build && mise run jar` (JDK 25, Java 8 bytecode).
- **Documentation**: Maintained in Chinese; see [docs/README.md](./docs/README.md).

*MIT License ([LICENSE](./LICENSE)).*
