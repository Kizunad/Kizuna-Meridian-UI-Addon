# 构建与依赖

「身体 → 检视」与练习窗口分开授权：入口 `meridian_ui:body` 始终在菜单中，整个窗口要求札记与内观残卷。未解锁返回统一 `LockedNotice`；重置内观立即关窗、释放面板并撤销内部视图订阅。Human 在 `BODY_VIEW_REQUEST` 再次检查身体归属和这两个已读位。四卷获取及命令见 Progression 的 `Scroll.md`，修炼创造栏按残卷、内观、聚气、中焦排列。

本仓只有 `client/server`，没有 `fabric` 子项目。`./gradlew test build` 验证本仓单测与产物；`env -u DISPLAY -u WAYLAND_DISPLAY LIBGL_ALWAYS_SOFTWARE=1 ALSOFT_DRIVERS=null xvfb-run -a -s "-screen 0 1280x960x24" ./gradlew :client:runInnerVisionTest` 在完整装配的隔离客户端验证窗口行为。Linux 无显示环境统一清掉 `DISPLAY`、`WAYLAND_DISPLAY` 并用 Xvfb 加 Mesa 软件渲染（`LIBGL_ALWAYS_SOFTWARE=1`，llvmpipe）：26.2 客户端在 WSLg 有显示时会卡在 `glfwShowWindow`，Xvfb 下默认的 Mesa d3d12 驱动在退出时让 JVM 崩溃，Gradle 判为失败。服务端内观协议 GameTest 归 Human 的 `:fabric:runGametest`，物品与创造栏 GameTest 归 Progression 同名任务。

内观新增必需的 `MeridianSceneExtension` 客户端接线，提供标题、锁定原因、组件、快照更新、按键优先权与关窗清理。Human-UI负责人体玩法；`BodyCanvas.effects`只投影模型空间实线圆环（`Marker` 的半径与线宽均为屏幕像素，颜色含义由附属决定）和光团颜色。修炼页的独立练习入口（`meridian_ui:practice`）要求札记权限且 `lockedReason()` 为空；未解锁时从菜单隐藏，直接打开也被拒绝。窗口工厂再次校验，保留统一锁形提示卡（`LockedNotice`）用于锁定提示；撤权关闭已有窗口并停止活动。吐纳入口独立要求聚气卷，经脉入口要求札记（这几个入口都登记了锁定原因，新版入口列灰图标悬停时说缺哪一卷；练习入口在札记读过以后说 `lockedReason()`），真实右键对应残卷并收到权威同步后显示相应菜单项，无须看完。练习控件固定占场景底部 144 逻辑像素。`QiTransit.circuit` 按整圈线路和权威工作进度显示，普通运输仍按单段到达插值。不会通过 Framework 通用协议传人体坐标。

经脉操作卡扩展需要 Framework 当前源码的 `operation_ui.proto`，吐纳到货累计需要 `BreathingView.stored_qi`。这些是工作区契约变更，运行时须同步更新 Framework、Human Fabric 和 UI，不能只替换 UI JAR。多 Addon 的注册、更新、请求和卸载见[经脉操作卡](Meridian-Opening.md)。

Human-UI 是客户端必需运行依赖：`fabric.mod.json` 声明 `meridian_human_ui`，Gradle 固定装配同级仓库的安装 JAR。UI 只编译通用路线接口，Human-UI 编译使用 UI 接口与 Human 模型，二者不形成源码编译环。首次从空构建目录装配时，先在 UI 执行 `./gradlew :client:jar` 生成接口所在 JAR（26.2 不混淆，没有 `remapJar`），再在 Human-UI 执行 `./gradlew build`，最后回 UI 执行完整 `./gradlew build`；之后修改接口也按此顺序重建。Framework、Human、UI、Items、Damage、Healing、Human-UI、Players-Animation 在适用端整套必装。处理后的依赖审计见 Human-UI 的 `docs/wiki/Dependency-Audit.md`。

## 本地构建

产物以 Java 25 编译；Gradle 守护进程按 `gradle/gradle-daemon-jvm.properties` 使用 JDK 25（Loom 1.19.3、Gradle 9.8.0）。需要八个同级 Meridian/Animation 仓库，以及 Inventory UI、BS3D 的已构建产物。settings 应用 Framework 的 `scripts/workspace.gradle`：Framework、Inventory UI、Players-Animation 与 Progression client/shared 以源码组合，编译直接使用上游普通 JAR（26.2 不混淆，无映射）并随本仓先行构建，开发运行由完整装配按替换坐标装入；Human client 等只在运行时需要的产物按装配清单读取已构建 JAR。默认目录关系示例：

打坐预览在编译期直接使用同级 `Kizuna-Players-Animation` 的公开 API，运行时由完整装配装入。`BreathingCanvas` 和 `MeditationAvatar` 不判断安装状态、不反射调用。吐纳要求动画侧已加载模型及 `meditate`，缺资源明确报错。当前动画 JAR 已包含双体型骨架与八段动画，2026-10-21 WN 验收直接使用 JAR 内资源；开发装配同样无需外置 `93f8b5b` 补丁资源包。预览按真实玩家选择 classic/slim；外世界同步由 Human 服务端调度，预览播放不作为外世界同步成功的依据。

```text
Code/
├── Kizuna-Meridian-Mod-Framework/
├── Kizuna-Inventory-UI-Framework/
└── Kizuna-Meridian-UI-Addon/
```

在 UI Addon 目录运行：

```bash
./gradlew build
python3 "scripts/check_docs.py"
```

相邻仓库不在同级时按清单 id 分别指定路径（`-PkizunaCodeDir` 整体改指代码根目录）：

```bash
./gradlew -Pkizuna.dir.framework="/path/to/Kizuna-Meridian-Mod-Framework" -Pkizuna.dir.inventory-ui="/path/to/Kizuna-Inventory-UI-Framework" build
```

Windows 对应使用 `gradlew.bat`。Gradle Wrapper 包含分发校验和，源码编译目标为 Java 25。

## 依赖关系

双重依赖是本附属的必需关系：

| 本附属模块 | Meridian Mod Framework | Inventory UI Framework |
|---|---|---|
| `client` | `:client`，经脉 protoc 消息 | 根项目 `:`，窗口、HUD 与客户端通信 API |
| `server` | `:server`，权威核心及处理器 | `:server`，公共路由及宿主会话 API |

客户端经脉消息用 `implementation` 参与开发运行，Inventory UI 客户端通过 Loom `modImplementation files(...)` 接入已构建 JAR，以完成 Minecraft 命名重映射；服务端仍使用两项 `compileOnlyApi`。均不内嵌框架。实际宿主须提供匹配的两个框架及各自运行依赖。客户端不依赖经脉服务端核心，服务端不依赖 Inventory UI 客户端或 owo。

`local.meridian:client/server` 只是 Gradle composite build 的本地依赖替换键，不是已经发布的 Maven 坐标；Inventory UI 与玩家动画的替换键用各自工程的 group 与工程名，与其他仓的登记一致，同样不代表已发布。配置引用实际 checkout，不自动拉取或锁定远端提交，也不复制源码到本仓库。

经脉框架展示协议基线为 `bc7cdfc`；当前聚气接入还需要同目录工作区新增的 `gathering.proto` 与 `GatheringSession`，单独检出该展示基线不足以构建本轮代码。Inventory UI 必须使用包含 `server/` 公共路由的源码版本；本次接入使用本地 `1a184a6` 加未提交的服务端模块改动，单独检出 `1a184a6` 不足以构建本附属。这些改动属于 Inventory UI 仓库，尚未由本附属提交或发布。

经脉框架使用自己的 `shared/src/main/proto/`，Inventory UI 使用自己的公共协议目录生成消息。UI Addon 复用两套各司其职的 protoc 生成类，不复制 `.proto` 或维护平行消息。本轮模型资源协议新增于经脉框架，而非人体或 UI 私有目录。

Human Addon 由宿主装配人体内容，客户端通过必需的 Human-UI 与 UI 一起安装；UI 源码仍不引用人体实现。

人体专属光迹及后续人体表现归独立 `Kizuna-Meridian-Human-UI-Addon`，它依赖 Human 与本包，通过必需的客户端 `MeridianRouteProvider` 接入。UI 声明其为强制运行依赖；Framework 无新增光迹协议。修改接口后须先重新构建本包客户端 JAR，再构建 Human-UI。注册方式与约束见[经脉光迹](Meridian-Opening.md)。

经脉操作还要求 Framework 的 `opening.proto`、`BodyViewUpdate.opening/operations` 和 `OpeningSession`，以及 Inventory UI 的六参数 `Feature` 菜单可见性字段；先重建对应框架再构建本包。人体条件与操作卡由 Human 提供。单击/双击经脉仅选中高亮，F/G 直接操作；通用操作卡保留隐藏入口供宿主显式打开，不重复占用功能菜单。具体消息与宿主调度职责见[经脉操作接入](Meridian-Opening.md)。

窗口自适应还需要 Inventory UI 当前源码中的七参数 `UiWindowDefinition` 和 `ResponsiveLayout`。先重建框架 JAR 再构建本附属，运行时同步更新两个客户端产物；只更换 UI Addon 而保留旧窗口框架不满足此 API 依赖。这是本地构建要求，尚无对应的已发布版本号。

客户端已配置 Fabric Loom 1.19.3、Minecraft 26.2（不混淆，无映射）、Fabric Loader 0.20.1、Fabric API 0.161.0+26.2 与 owo-lib 0.13.1+26.2。身体界面的 `meridian:*` 通道直接取用 Framework Fabric 模组的 `MeridianChannels`，`fabric.mod.json` 声明 `meridian_framework`。身体与吐纳画布各自持有 26.2 画中画渲染器，在独立纹理和深度里提交网格、叠层与粒子，再由 GUI 渲染器贴回窗口。静态布局使用 XML，公共相机与窗口 API 来自 Inventory UI。服务端提供纯 Java 聚气路由桥接，未内置 Minecraft 玩家或世界服务。

## 构建产物与验证范围

- `client/build/libs/kizuna-meridian-ui-addon-client-0.1.0-SNAPSHOT.jar`
- `server/build/libs/kizuna-meridian-ui-addon-server-0.1.0-SNAPSHOT.jar`

客户端 JAR 包含 Fabric 窗口入口、通用查看器及 XML；没有人体模型、演示、测试或另一份核心。宿主仍需提供经脉 Java 库与依赖，并向窗口交付已授权的身体快照。经脉框架的 Fabric 模组 `meridian_framework` 是声明的必需依赖，只把 UI JAR 放进 `mods` 不构成完整部署。

2026-11-01 迁移到 Minecraft 26.2：本仓 `test build` 通过，JUnit 10 项（`BodyPresentationTest` 8、`OpeningFeedbackTest` 2）零失败、错误、跳过，与迁移前相同；`clientTest` 源集编译通过；`check_docs.py` 通过。身体与吐纳画布由离屏帧缓冲加即时绘制改为画中画渲染器提交。完整装配就绪后已在 26.2 实际运行：`:client:runInnerVisionTest` 结果为 `success=true`，Human-UI 整合服 smoke 的默认、复活与开拓效果三种模式均通过，身体、经脉与吐纳画面已实看。经脉与吐纳画布的半透明部分观感与 1.20.1 不同：1.20.1 的离屏帧缓冲只保留最后一个片元的 alpha，合成时透出窗口面板，表层轮廓近乎隐形、地面与光点圆晕呈灰色；26.2 的画中画按预乘 alpha 合成，显示的是代码绘制的颜色本身（深色表层剪影、由内向外的青色地面渐变、淡圆晕），以此为准，不复现旧观感。本页其余 1.20.1 时期的结果不代表 26.2 已验证。

`BodyPresentationTest` 验证非人体映射、快照状态与坏资源拒绝；游戏内交互及[手动吐纳](Gathering.md)由 Human-UI 的整合服 smoke 在真实玩家身体上验收（见下节）。生产身体查询入口、玩家实体绑定与资源协商仍由宿主接入。吐纳方向、瞄准、空气与消耗使用框架独立 Protobuf 消息。

## 游戏内验收

真实玩家由 Human 的 `fabric/` 宿主推送 `presentation.proto` 的 `BodyViewUpdate`。客户端在 `meridian:body_view` 接收有界 Protobuf，断线清理、拒绝跨连接迟到消息与倒退版本；此入口仅作展示。宿主在构型没变时省略 `structure` 并置 `structure_omitted`，客户端接回本连接最近收到的构型，手里没有就按坏包丢弃，断线时清掉。Human 适配目前提供行走/疾跑身体与疲劳数值，`I` → 检视 → 勾选肌肉可查看实际占用和恢复半衰期；默认只显示使用玩家基础皮肤的体表。精确当前可用力量/耐力使用宿主 `/meridian tissue <id>` 查询。UI 本身没有 Human 编译依赖。

这一路径依赖当前含 `BodyViewUpdate` 的框架源码。Human Fabric 宿主同时提供真实吐纳通道，UI 自动绑定并沿用原三维界面，详见[吐纳接入](Gathering.md)。盘坐预览须装入含 `meditate` 资源的 Player Animations。

2026-10-22 起本仓不再提供标题画面 demo 源集（原 `runDemo` 及 `uiSmoke`、`gatheringSmoke`、`responsiveSmoke` 三种验收模式）。修炼入口与内部层由 Progression 服务端授权，标题画面没有服务器无法打开，且客户端不得自行解锁。原检查点改在 `Kizuna-Meridian-Human-UI-Addon` 的整合服 smoke 中、在真实玩家身体上执行：

```bash
# 在 Human-UI 仓库运行；Linux 无窗口环境用 Xvfb 加软件渲染，Windows 直接运行 gradlew.bat。
env -u DISPLAY -u WAYLAND_DISPLAY LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1920x1100x24" ./gradlew :client:runSmoke --offline --console=plain --no-watch-fs
```

| 原检查点 | 现由整合服 smoke 承担 |
|---|---|
| 五层显示、真实 Screen 点击选取、聚焦完成、背侧肌肉转向、全部可见器官与经脉的点击与信息、快照刷新保留视角与选择、中键清除选择、多层勾选与隐藏清除选择、全层关闭不可选、眼球叠加点击、GPU 实际出图、关窗清理（原 `uiSmoke`） | `BodyViewerJourney`，截图 `body-*.png` |
| 五组分辨率与 GUI 缩放下身体与吐纳窗口的边界、互不覆盖、组件与选择保留、详情滚轮、心脏点击、吐纳控件命中与权威会话保持、首次开始先显示指引（原 `responsiveSmoke`） | `ResponsiveJourney`，截图 `responsive-*.png` |
| 吐纳控件布局与悬浮明细、中键旋转、真实鼠标吸呼、肺容量上下限、吸呼音效播放与停止、精力消耗与真实摄入、关窗停止、独立重开与再次开始（原 `gatheringSmoke`） | `ManualBreathingJourney`，截图 `breathing-*.png` |
| 内存宿主的环境与身体守恒、跨环境窗口续窗 | 宿主逻辑，由 Human `HumanGatheringTest`、`HumanPlayerBodyTest` 与 Framework `OrganIntakeTest` 回归覆盖 |
| 体表剪影与原版玩家模型尺寸一致 | 暂无对应：该比对在退役前已失败（Human 表层模型与原版尺寸不一致），待单独修复后再补回 |

UI 生产源码不引用具体生物；客户端 JAR 不包含任何验收代码。具体宿主接口见[模型接入](Body-Viewer.md)。creenshots/responsive-*.png`。
