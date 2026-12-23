# 更好的拍照截图管理（xiaoer-camera）

面向 Minecraft Forge 1.20.1 的**客户端拍照与本地截图管理模组**：不依赖 Minecraft 服务器。按 `P` 进入取景、左键拍照并保存本地 PNG 与 sidecar 元数据；按 `M` 打开纯本地 Web 照片管理页。当前版本不包含站点登录、上传、发帖，也不提供任何上传服务器接口。

![当前效果：照片管理页（新名称）](效果截图/v3.0.0-管理页-1440.png)

## 当前状态

- 版本 / 日期：v3.0.0 / 2026-12-23
- 状态：项目、仓库、modId、Java 包、主类和照片目录已统一改为 `xiaoer-camera` 对应命名；客户端拍照、元数据落盘、纯本地管理页、第三视角取景和浏览器交互已实现；Forge 构建与 28 项 JUnit 测试通过，Playwright 页面验证通过。
- 构建产物：`build/libs/xiaoer-camera-3.0.0.jar`（95,880 字节；SHA-256 `91cfe763264930d03e7c1b5ef162fdc95ec1e55eeb2f65218e84cc3cb4b8f652`），已发布到 Gitee/GitHub Releases。
- 构建环境：Forge 1.20.1-47.4.16、JDK 17。MCEF 2.x 是可选依赖；未安装 MCEF 时管理页改用系统浏览器。
- 内部标识：`modId=xiaoercamera`，Java 包为 `com.xiaoer.camera`，主类为 `XiaoerCamera`，作者为 `koji-xiaoer`；照片目录为 `.minecraft/photos/xiaoer-camera/`。旧目录会在首次使用时自动迁移。
- 仓库：[Gitee](https://gitee.com/CGWP/xiaoer-camera) · [GitHub](https://github.com/koji-xiaoer/xiaoer-camera)
- Releases：[GitHub v3.0.0](https://github.com/koji-xiaoer/xiaoer-camera/releases/tag/v3.0.0) · [Gitee v3.0.0](https://gitee.com/CGWP/xiaoer-camera/releases/tag/v3.0.0)
- 当前设计：[v3.0.0 纯本地照片库设计](docs/specs/2026-12-23-xiaoer-camera-local.md)；动画说明见 [翻转寄语动画](docs/design/flip-animation.md)；文档索引见 [docs/README.md](docs/README.md)。
- 收录审计：[通用 Mod 规范与收录否决项审计](docs/audits/2026-12-23-mod-compliance-audit.md)。
- 历史与旧版本：[历史迭代索引](历史迭代/README.md)

### 安装

- 从 [GitHub Release](https://github.com/koji-xiaoer/xiaoer-camera/releases/tag/v3.0.0) 或 [Gitee Release](https://gitee.com/CGWP/xiaoer-camera/releases/tag/v3.0.0) 下载 `xiaoer-camera-3.0.0.jar`（或运行 `./gradlew build` 生成），移除旧版 `harmonycamera-*.jar` 后放进 `.minecraft/mods/`。
- 需要 Forge 1.20.1；MCEF 2.x 可选，用于游戏内管理页。WebDisplays 不是前置。
- 首次取景保存后，照片与同名 `.json` sidecar 会出现在 `.minecraft/photos/xiaoer-camera/`。

## 本轮变更

- 项目目录改为 `xiaoer-camera`；`modId` 改为 `xiaoercamera`，Java 包改为 `com.xiaoer.camera`，主类改为 `XiaoerCamera`，jar 名改为 `xiaoer-camera-3.0.0.jar`。
- 照片目录改为 `.minecraft/photos/xiaoer-camera/`；首次运行自动把旧 `harmony-camera` 目录整体迁移过来，两个目录同时存在时保持原样不覆盖。
- 管理/展示 API 令牌头改为 `X-Xiaoer-Token` / `X-Xiaoer-Display-Token`，页面会话存储键改为 `xiaoer_token`；旧浏览器标签需要从游戏内重新按 `M` 打开。
- 作者改为 `koji-xiaoer`；当前界面、模组说明、语言键、线程名和当前文档中的旧项目内部标识已替换。
- 新增原创 256×256 模组图标 `logo.png`；版本升级为 `3.0.0`，并更新仓库链接、设计/审计文档和 v3.0.0 截图。
- 功能沿用 v2.1.0：sidecar 元数据、筛选排序、第三视角、右键复制、查看器切换与纯本地管理；当前构建不包含上传服务器接口。
- 已创建 v3.0.0 Release 并上传 `xiaoer-camera-3.0.0.jar` 与 `.sha256` 校验文件。

## 使用

### 取景与拍照

1. 进入世界后按 `P` 进入取景器：手和 HUD 隐藏，出现取景框、中心对焦框和变焦条。
2. 支持第一/第三视角；取景中按 F5 可以切换视角，不会强制改回第一人称，退出后也保留玩家当前视角。
3. 滚轮变焦，每格 5°，范围 5°–90°；左键拍照，`Esc` 退出取景。
4. 照片保存到 `.minecraft/photos/xiaoer-camera/`，并在旁边写入同名 `.json` sidecar；元数据写入失败时会明确提示照片已保存但元数据缺失。
5. 取景模式不经过 Minecraft 服务器，不发送聊天、网络包或相机数据。

sidecar 字段包括：拍摄时间、玩家名、服务器显示名（不记录服务器 IP）、维度、坐标、`dayTime`、天数和天气、FOV、分辨率、Oculus/Iris 当前光影包、拍摄视角。元数据由 `PhotoMetadataIO` 原子写入；`library.json` 不重复保存元数据。

### 管理页

1. 按 `M` 打开管理页。安装了 MCEF 时在游戏内全窗口显示；MCEF 不可用时自动改用系统浏览器。
2. 侧栏可筛选“全部照片 / 收藏 / 回收站”，并显示收藏数和回收站数。
3. 顶部元数据栏可按维度/天气/服务器/光影包筛选，按拍摄时间/FOV/游戏内天数排序；筛选会显示命中数量，可一键清除。拍摄时间和日期优先使用 sidecar 的 `capturedAt`，缺失或无效时回退到文件索引时间。
4. 网格卡片和列表行显示维度、天气、FOV 摘要；点击照片进入占满视口的全屏查看。
5. 全屏查看器支持上一张/下一张、收藏、删除、恢复和永久删除；鼠标滚轮、`A`/`D` 和左右方向键也能切换。输入寄语时不会误触发切换。
6. 在网格卡片、列表行或全屏查看器上右键可直接复制照片图片到系统剪贴板；不会打开查看器或进入多选。
7. 照片背面纸面可编辑当期照片寄语（最多 200 字，自动保存），下方显示 sidecar 元数据；再点“翻回正面”返回。动画说明见 [翻转寄语动画](docs/design/flip-animation.md)。
8. 照片左上角勾选，或进入“多选”模式；底部操作条可批量删除、恢复、永久删除或取消。删除先进入回收站，永久删除/清空回收站需要二次确认。
9. 侧栏可刷新照片、查看只读展示链接、打开照片文件夹；`embed=1` 时还显示“关闭管理页”。
10. `Esc` 优先关闭当前弹层、全屏查看器或选择状态；在游戏内没有可关闭的页面层时退出管理页。外部浏览器中 `Esc` 不会关闭标签页。

### 按键绑定

- 默认 `P` 打开/关闭取景器，`M` 打开照片管理页；F5 是原版视角切换键。
- `P`、`M` 是标准 Minecraft 按键绑定，在“选项 → 控制 → 按键绑定 → 更好的拍照截图管理”里修改。
- 当前模组不提供独立的 Forge 配置界面；MCEF 不可用时才使用系统浏览器。

### 只读展示页

- 管理页侧栏的“展示链接”可取得只读展示页 URL；它使用独立展示令牌，只能看照片、寄语和翻看寄语，没有登录、上传、删除或管理入口。
- 展示 API 只返回 `id`、`createdAt`、`caption`，不会返回坐标、服务器名、玩家名或光影包等本地元数据。
- 展示页适合放到 WebDisplays 的世界内屏幕上；`127.0.0.1` 链接只对当前客户端有效。
- 管理页包含本地元数据，**不应**放在公共 WebDisplays 屏幕里给人操作。

### 从旧版本升级

- 旧照片没有 sidecar 时仍能正常显示和筛选，但元数据字段显示“未记录”。
- v3.0.0 的 modId 已改变：请移除旧版 `harmonycamera-*.jar`，只保留新的 `xiaoer-camera-*.jar`。
- 首次使用新版本时，`.minecraft/photos/harmony-camera/` 会整体移动到 `.minecraft/photos/xiaoer-camera/`；如果两个目录同时存在，不会自动合并或覆盖，需要手动整理旧目录。
- 按键绑定使用的翻译键已改变；旧版自定义的 `P`/`M` 键位可能不会带过来，需要在“选项 → 控制 → 按键绑定”中重新设置。
- 旧版浏览器标签页的令牌头/会话键已改变，请从游戏内重新按 `M` 打开管理页。
- v1.0 的站点上传字段会从新的 `library.json` 中自然消失，旧上传历史不保留；遗留的 `.minecraft/config/harmonycamera/site-session.json` 不再被读取，可自行删除。

## 收录合规自查

逐条证据和待办事项见 [审计报告](docs/audits/2026-12-23-mod-compliance-audit.md)。当前结论摘要：

- 代码与 jar 中不存在任何上传服务器接口；活动代码只用 `127.0.0.1` 本机服务，没有外部网络请求或遥测。
- 当前显示名称、界面、元数据、内部 `modId`、Java 包、主类、作者和说明文档均不再带有特定服务器品牌；历史归档仍保留旧版本来源记录。
- 未发现违法、政治、色情、恐怖主义、自残、收费、恶意文件访问或破坏游戏平衡等内容。
- 最大的收录待验证项：真实 Windows Minecraft 客户端中的端到端运行尚需完成，且需要对外提供一个可下载的可运行版本。

## 构建与验证

本机验证命令：

```bash
./gradlew test
./gradlew build
```

需要 JDK 17。以下结果来自本次发布前的本机验证环境。

- `test`：28 项 JUnit 测试全部通过（`PhotoLibraryTest` 12、`PhotoMetadataTest` 3、`PhotoWebServerTest` 9、`ModMetadataTest` 2、`PhotoDirectoryMigrationTest` 2），0 失败。
- `build`：成功生成 `build/libs/xiaoer-camera-3.0.0.jar`（95,880 字节）；jar 内含 `web/` 页面、`mods.toml` 和 `logo.png`，不包含 `com/xiaoer/camera/remote`、`com/cinemamod` 或其他上传服务器接口，MCEF 未被重复打包。
- 浏览器验证：使用 `webDev` + 本机 Chrome + Playwright，[tools/web-ui-test.cjs](tools/web-ui-test.cjs) 通过。脚本覆盖新名称/界面品牌、元数据筛选/排序、全屏、背面元数据、`A`/`D` 与方向键、滚轮、右键复制（含剪贴板 `image/png` 读取）、仅本机展示页和“无 `/api/site/` 请求”。
- 本机剪贴板兜底：直接调用 `POST /api/photos/{id}/copy` 返回 200，Java AWT 读取系统剪贴板得到 `960x540` 图像。
- 未执行的验证：真实 Windows Minecraft 客户端中的取景器、第三视角/F5 取景、截图侧车落盘、MCEF 页面内的右键剪贴板路径，以及 WebDisplays 世界内屏幕。

## 浏览器验证截图

截图来自实际运行中的管理页与展示页。照片和 sidecar 是本地演示夹具；元数据中的服务器名等为合成测试值，没有发送到任何远端。

![管理页与元数据筛选](效果截图/v3.0.0-管理页-1440.png)

![全屏元数据背面](效果截图/v3.0.0-全屏元数据-1440.png)

更多截图：

- [筛选结果](效果截图/v3.0.0-筛选-1440.png)
- [列表视图](效果截图/v3.0.0-列表视图-1440.png)
- [全屏照片](效果截图/v3.0.0-全屏照片-1440.png)
- [右键复制提示](效果截图/v3.0.0-右键复制-1440.png)
- [只读展示页](效果截图/v3.0.0-只读展示页-1920.png)

## 已知限制

- 旧照片没有 sidecar 元数据，不会自动回填；需要重新拍照才能获得元数据。
- 如果用户绕过管理页只删除 PNG，旁边 `.json` sidecar 会暂时成为孤立文件，不会自动清理；同名新图片可能复用旧 sidecar。崩溃也可能留下 `*.json.<uuid>.tmp` 临时文件。
- 光影包名只通过 Oculus/Iris 反射读取；未安装或 API 不兼容时 `shaderPack` 为 `null`，界面显示“无光影”。
- 浏览器剪贴板不可用时才走本机 AWT 兜底；无图形会话的环境里兜底会失败。
- 本机没有 Windows Minecraft 图形环境，客户端运行时行为目前只能编译和静态检查；真实客户端验证需要用户在 Windows 上完成。
- 手机端不在本期范围；页面按桌面浏览器和游戏内全窗口设计。

## 项目结构

- `src/main/java/com/xiaoer/camera/`：模组入口、客户端事件、拍摄与元数据采集、MCEF 桥接、照片库和本机 Web 服务。
- `src/main/resources/web/`：管理页 `index.html` / `app.js`、展示页 `display.html` / `display.js`、`styles.css`。
- `src/main/resources/logo.png`：256×256 模组图标。
- `src/test/java/`：JUnit 5 测试和 `WebDevMain` 手动调试入口。
- `tools/`：`webDev` 使用的演示照片、sidecar、`library.json` 和 Playwright 脚本。
- `libs/mcef-forge-2.1.6-1.20.1.jar`：仅用于编译的 MCEF 依赖。
- `docs/`：v3.0.0 设计、翻转动画、合规审计、v1.0 历史文档索引和排查记录。
- `效果截图/`、`历史迭代/`：当前效果截图与版本记录。

第三方依赖说明见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

原照相机模组仅作交互行为参考；其许可为 All Rights Reserved，本项目未复制其代码、贴图或其他资源。
