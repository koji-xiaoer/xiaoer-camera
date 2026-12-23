# 更好的拍照截图管理（xiaoer-camera）v3.0.0 纯本地照片库设计

- 日期：2026-12-23
- 状态：v3.0.0 已统一内部标识为 xiaoer-camera 并完成通用 Mod 规范/收录审计；v2.0.1 已彻底移除远端上传扩展接口
- 目标平台：Windows Minecraft 1.20.1 / Forge 47.4.16 / 客户端模组
- 取代：v1.0 的站点登录与审核上传设计（保留在 `docs/specs/2026-12-23-harmony-camera-design.md` 作历史记录）

## 背景

v1.0 已有客户端拍照、本机管理和只读展示页，但管理端依赖站点登录、会话 Cookie 与审核上传。v2.0 把管理端改为**纯本地照片库**：不发起任何站点请求，同时把元数据、第三视角、剪贴板与浏览操作补齐；v2.0.1 进一步移除了预留的远端上传扩展接口。v2.1.0 将显示名改为“更好的拍照截图管理”并移除特定服务器品牌；v3.0.0 将项目、modId、Java 包、主类、资源命名空间和照片目录统一到 xiaoer-camera，并自动迁移旧照片目录。

## 身份与兼容

- 显示名称：更好的拍照截图管理。
- 内部 `modId=xiaoercamera`，Java 包 `com.xiaoer.camera`，主类 `XiaoerCamera`，作者 `koji-xiaoer`，照片目录 `.minecraft/photos/xiaoer-camera/`；jar 名为 `xiaoer-camera-3.0.0.jar`。
- 模组不依赖特定服务器或服务端；旧版站点文档只作为历史资料保留在 `docs/` 中，不参与构建。
- 管理页、展示页、按键分类、屏幕标题、资源包描述、模组图标和标签使用新名称；模组图标为原创 `logo.png`。
- v3.0.0 会通过 `PhotoDirectoryMigration` 自动把旧 `.minecraft/photos/harmony-camera/` 移动到新目录；两个目录同时存在时保持原样，不覆盖任何数据。

## 纯本地边界

- 移除管理页的站点状态、登录、退出、上传审核弹层与上传按钮。
- 移除 `/api/site/status`、`/api/site/login`、`/api/site/logout`、`/api/site/upload`。
- 移除 `SiteClient`、`UploadService`、`SiteException` 以及站点相关测试和 mock 站点。
- 移除 `PhotoRecord` 的上传状态字段；旧 `library.json` 中的未知字段会在下次索引写入时被忽略。
- 不提供任何上传服务器 API、远端扩展接口或上传专用脱敏入口。
- 管理端不再创建、读取或保存站点会话文件。v1.0 遗留在 `.minecraft/config/harmonycamera/site-session.json` 的文件不再被读取，可由用户自行删除。
- 展示页继续使用独立令牌，只读；`/api/display/photos` 只返回 `id`、`createdAt`、`caption`，不返回坐标、服务器名、玩家名、光影包等本地元数据。
- 本地服务仍只监听 `127.0.0.1`，管理 API 与展示 API 令牌分离，且没有 CORS 响应头。

## 截图元数据 sidecar

每次成功保存截图后，在同目录写入 `<图片文件名>.json`（例如 `2026-12-23_18-25-00.png.json`），使用原子替换写入。字段：

| 字段 | 说明 |
| --- | --- |
| `schemaVersion` | 固定为 `1` |
| `capturedAt` | 拍摄时刻的 ISO-8601 时间（带时区偏移）；管理页日期和“拍摄时间”排序优先使用它，无效时回退 `createdAt` |
| `playerName` | 玩家账号名 |
| `serverName` | 单人世界名或多人服务器显示名；不记录服务器 IP |
| `dimension` | 维度资源 ID，例如 `minecraft:overworld` |
| `x` / `y` / `z` | 拍摄时玩家坐标 |
| `dayTime` | 游戏内 `level.getDayTime()` |
| `day` | 由 `dayTime / 24000` 得到的 0 基天数 |
| `weather` | `clear` / `rain` / `thunder` |
| `fov` | 拍摄时相机 FOV |
| `width` / `height` | 截图分辨率 |
| `shaderPack` | Oculus/Iris 当前启用光影包名；未启用或未能读取时为 `null` |
| `cameraMode` | `first_person` / `third_person_back` / `third_person_front` |

sidecar 是元数据的唯一来源：

- `PhotoLibrary` 每次扫描从 sidecar 读取元数据；`library.json` 不保存元数据。
- 旧照片缺少 sidecar 时，管理页显示“未记录”，筛选器提供“未记录”/“无光影”等明确选项。
- 损坏或空的 sidecar 不阻止照片显示，按缺少元数据处理。
- `schemaVersion` 高于 1 的 sidecar 不会被猜测解析，按缺少元数据处理。
- 永久删除照片或清空回收站时，同时删除对应 sidecar。
- 用户绕过管理页只删掉 PNG 时，遗留的 sidecar 不自动清理；崩溃也可能留下写入临时文件。
- 截图时先在渲染线程采集元数据，再与 PNG 一起异步写入；图片成功而 sidecar 写入失败时，用 action bar 明确提示。
- 光影包名称通过反射读取 Oculus/Iris API，不新增编译依赖；未安装或 API 不兼容时记为 `null`。

## 管理页

- 侧栏只保留“全部照片 / 收藏 / 回收站”，显示收藏数与回收站数。
- 顶部元数据栏提供按维度、天气、服务器、光影包筛选，以及按拍摄时间、FOV、游戏内天数排序；提供“清除筛选”。
- 网格卡片和列表行显示维度、天气、FOV 摘要；元数据缺失时不伪造摘要。
- 全屏查看的照片背面除寄语外，列出维度、天气、游戏内时间、视野、视角、玩家、服务器、光影包、坐标与分辨率；底部文件信息优先使用 sidecar 的分辨率，缺失时回退索引中的图像尺寸。
- 寄语继续自动保存到本地 `library.json`。

## 第三视角取景

- `CameraController` 不再保存、强制或恢复 `CameraType`；进入取景时保持玩家当前视角，允许 F5 在第一人称、第三人称背后和第三人称正面之间切换。
- 取景器仍隐藏手与 HUD，FOV 变焦与左键拍照在第三视角下继续生效。
- sidecar 的 `cameraMode` 记录拍摄当时的相机类型。

## 右键复制与查看器切换

- 网格卡片、列表行和全屏查看器都支持右键复制照片；右键不会打开查看器或进入多选。
- 文本输入框、按钮和链接保留浏览器默认右键菜单。
- 复制优先使用浏览器 Clipboard API 写入 `image/png`；不可用或失败时调用本地 `POST /api/photos/{id}/copy`，由 AWT 系统剪贴板兜底。
- 复制成功/失败均通过页面 toast 提示；不修改照片文件、文件名或 `library.json`。
- 全屏查看器支持滚轮（带 180 ms 节流）、`A`/`D` 和左右方向键切换照片；焦点在输入框时不触发。切换前会先冲刷未保存的寄语。

## 管理 API 变化

| 接口 | 变化 |
| --- | --- |
| `GET /api/photos` | 每条记录包含 `metadata`（可能为 `null`）；不再包含上传状态字段 |
| `GET /api/display/photos` | 只返回 `id`、`createdAt`、`caption` |
| `POST /api/photos/{id}/copy` | 新增本机系统剪贴板兜底，仅管理令牌可用 |
| `/api/site/*` | 全部移除 |

## 验证边界

- 本机 JUnit、构建、Playwright 页面测试和历史记录见项目根 README 与 `历史迭代/` 中对应版本的迭代说明。
- 浏览器测试覆盖真实 DOM 操作、屏幕截图、剪贴板 `image/png` 和筛选/排序结果。
- sidecar 的 `capturedAt` 是管理页日期和拍摄时间排序的首选来源；夹具故意让索引 `createdAt` 与拍摄时间不同，以验证优先级。
- 仍未验证：真实 Windows Minecraft 客户端中的取景器/第三视角/F5、截图元数据采集、MCEF 内的剪贴板路径、WebDisplays 世界内屏幕。
