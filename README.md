# Kizuna's Meridian UI Addon

经脉框架的独立 UI 附属，用于展示身体状态并引导真元操作。

已实现 XML/owo 身体模型窗口：内容包提供剪影、骨架、肌肉、器官和经脉几何，UI 通用地分层显示、点击选中、聚焦并读取身体信息。依赖 Meridian Mod Framework 与 Inventory UI Framework。服务端网络桥接仍待实现。

文档：[项目说明](docs/wiki/Home.md) · [职责与交互方向](docs/wiki/Architecture.md) · [构建与验收](docs/wiki/Integration.md) · [模型接入](docs/wiki/Body-Viewer.md)。

```bash
./gradlew build
python3 "scripts/check_docs.py"
```

游戏内整体验收在 `Kizuna-Meridian-Human-UI-Addon` 的整合服 smoke（`./gradlew :client:runSmoke`）中运行，见[构建与验收](docs/wiki/Integration.md)。

相邻仓库位置与产物路径由 Framework 的 `scripts/workspace.gradle` 按装配清单提供，默认在同级目录；单个仓库可用 `-Pkizuna.dir.<清单 id>` 改指（如 `-Pkizuna.dir.framework`、`-Pkizuna.dir.inventory-ui`）。Inventory UI 必须包含服务端路由子项目，详见构建文档。

许可：PolyForm Noncommercial 1.0.0，见 [LICENSE](LICENSE)。

## 构建与测试

不需要维护者用的 kz 脚本。装好 JDK 25，把 [Kizuna-Meridian-Mod-Framework](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework) 和本仓克隆到同一个目录，在本仓目录运行：

```sh
python3 ../Kizuna-Meridian-Mod-Framework/scripts/siblings.py
./gradlew test
```

`siblings.py` 克隆缺的兄弟仓，并编好编译时要读的别的仓 JAR。GameTest、客户端验收和提 PR 的约定见[参与开发](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/blob/main/CONTRIBUTING.md)。
