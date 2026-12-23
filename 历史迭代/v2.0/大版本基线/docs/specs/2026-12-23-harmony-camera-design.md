# Harmony Camera 设计文档

- 日期：2026-12-23
- 状态：已获准开始实现
- 目标平台：Windows Minecraft 1.20.1 / Forge 47.4.16 / 客户端模组
- 相关设计：`docs/design/flip-animation.md`、`docs/recon/site-upload-api.md`、`docs/recon/client-integration.md`、`docs/recon/webdisplays-compatibility.md`

## 意图

玩家需要一套不经过 Minecraft 服务器的本地拍照与照片管理工具：

1. 用快捷键进入接近 Camera Mod 的取景视角，拍照后直接保存到本机。
2. 在同一个模组里打开一套好用的 Web 照片管理界面，而不是在游戏内手写复杂 GUI。
3. 照片先保存在本地；需要分享时，由玩家本人在管理页审核并上传到和谐小镇日记。

## 目标

- 客户端模组，纯本地拍摄；不向 Minecraft 服务器发送拍照内容，不要求服务端安装。
- 标准客户端按键绑定：`P` 取景、`M` 打开照片管理页；在“选项 → 控制 → 按键绑定”里可改。
- 取景：隐藏手与 HUD、滚轮变焦（5°–90°，与原模组一致的缩放范围）、左键拍照、Esc 退出；保存 PNG 到 `.minecraft/photos/harmony-camera/`。
- 管理页：桌面 Web 界面，支持网格/列表、全屏查看、照片翻转寄语、收藏、多选删除、回收站恢复/永久删除、审核后上传。
- 上传：站点登录使用会话 Cookie，不保存明文密码；单批最多 30 张；必须完成审核确认。
- 游戏内显示：直接使用 MCEF 在 Minecraft 窗口中打开管理页；MCEF 不可用或启动失败时降级为系统浏览器。
- 为 WebDisplays 提供只读展示页与独立展示令牌，与管理页权限分离。
- 动画：照片翻转寄语遵循迪士尼十二原则，支持减少动态效果。
- 所有照片和站点会话信息只保存在玩家本机。

## 非目标

- 不做手机端布局或交互。
- 不提供 Minecraft 服务器端相机、物品、合成表或服务端照片同步。
- 不复制 Camera Mod（All rights reserved）的代码、贴图或资源。
- 不自动上传、不自动发布；没有用户勾选“已审核”的请求必须拒绝。
- 不实现 `cameraPhotos` 专用入库接口（当前站点前端没有可用写入口）；使用普通图片上传 + 发帖到「游戏摄影」相册。

## 约束

- 只兼容 Minecraft 1.20.1 / Forge 47.x；使用 Java 17。
- 不能依赖 WebDisplays 才能工作；MCEF 是可选依赖，管理页同样可在系统浏览器使用。
- 站点上传目标使用新域名 `https://harmonytown-nb.3q.hair`，不使用旧域名的重定向。
- Web 资源使用标准 HTML/CSS/JS，对 MCEF 的 Chromium 116 和普通浏览器兼容。
- 本地 Web 服务只监听 `127.0.0.1`，端口随机，访问需要随机令牌；不能把管理接口暴露到局域网/公网。
- 管理页与展示页使用不同令牌与不同 API 权限；展示页不得暴露上传、删除、登录等操作。
- 照片文件只从照片库目录读取；拒绝 `..`、绝对路径和不在索引中的文件。

## 方案选择

### 采用：模组内置本机 Web 页面 + MCEF

- 模组内嵌 Java `HttpServer`，提供照片 API、站点上传代理和静态页面。
- 游戏内用 MCEF 的 `Screen` 承载页面，复用同一套 Web UI；系统浏览器作为降级。
- Web UI/业务/站点上传逻辑不依赖 Minecraft 类，可以独立测试。

### 不采用：独立桌面程序

- 需要额外安装和启动进程，且与游戏内 `M` 快捷键分离；用户已明确希望整合进模组。

### 不采用：游戏内原生 GUI 做管理

- 照片网格、多选、全屏与寄语不适合原生 Minecraft GUI；用户已要求 Web 方案。

### 不采用：WebDisplays 作为管理入口

- WebDisplays 的键盘会把输入以纯文本发往服务器；不能用它输入站点账号密码。只读展示页单独设计。

## 架构

### 客户端

- `HarmonyCamera`：模组入口、客户端引导、可选配置。
- `ClientKeys`：注册两个 `KeyMapping`，由 `ClientTickEvent` 消费。
- `CameraController`：取景模式、FOV 变焦、HUD 隐藏、鼠标输入、拍照触发。
- `ScreenshotCapture`：在渲染阶段后截取干净画面，移入照片库。
- `ManagementScreen`：MCEF 全窗口页面；关闭时释放浏览器。
- `McefBridge`：隔离 MCEF 类型，按 `ModList` 判断可用性；不可用时打开系统浏览器。

### 照片与站点（不依赖 Minecraft 类）

- `PhotoLibrary`：扫描目录、维护索引、回收站、收藏、寄语、上传状态；原子写回 `library.json`。
- `PhotoRecord`：文件名、拍摄时间、字节数、尺寸、寄语、收藏、回收站、上传状态、站点文件名。
- `ThumbnailService`：按需生成并缓存 JPEG 缩略图。
- `SiteClient`：用 Java `HttpClient` 登录站点、持久化会话 Cookie；提供检查会话、上传图片、发布相册帖、退出。
- `UploadService`：审核校验、30 张上限、图片压缩、站点上传、相册发布、批量状态更新。
- `PhotoWebServer`：绑定 127.0.0.1 的 HTTP 服务、静态资源、管理/展示两套 API 与令牌校验。

### Web 页面

- `web/index.html`：管理页。
- `web/display.html`：WebDisplays 只读展示页。
- `web/app.js`：管理页逻辑。
- `web/display.js`：展示页逻辑。
- `web/styles.css`：共享样式与翻转动画。

## 存储

- 照片目录：`.minecraft/photos/harmony-camera/`
- 索引：照片目录下 `library.json`
- 缩略图缓存：照片目录下 `.thumbnails/`
- 站点会话：`.minecraft/config/harmonycamera/site-session.json`（仅 Cookie，不含密码）
- 回收站：索引中的 `trashed` 标记；永久删除才删除文件。文件尚未物理移入独立目录。
- 索引写回使用临时文件 + 原子移动；所有读改写串行化。

## 拍照流程

1. `P` 切换取景模式；进入时记录当前 FOV，退出时结束模式。
2. 取景期间：
   - 取消 HUD 覆盖层的渲染，并自行绘制取景框、变焦条和操作提示；
   - 取消手部渲染；
   - `ViewportEvent.ComputeFov` 使用取景 FOV；
   - 滚轮每格改变 5°，钳制在 5°–90°；取消滚动事件；
   - 左键按下触发拍照并取消攻击；右键也取消；
   - 打开任意 Screen 或按 Esc 时退出取景。
3. 拍照：
   - 设置待拍照文件名，在 `RenderLevelStageEvent` 的关卡渲染之后调用截屏，此时没有 GUI/取景框；
   - 截屏写入普通 screenshots 后移动到照片目录；
   - 显示“照片已保存”提示；索引在下一次扫描时包含新文件。

## Web 服务接口

### 认证

- 服务启动生成管理令牌与展示令牌（`SecureRandom`，32 字节 base64url 编码）。
- 管理页 URL 携带 `token`，展示页 URL 携带独立的 `dtoken`；前端把令牌存入 `sessionStorage`。管理 API 通过 `token` 查询参数或 `X-HC-Token` 请求头传递管理令牌，展示 API 通过 `dtoken` 查询参数或 `X-HC-Display-Token` 请求头传递展示令牌。
- 静态资源公开；所有 API、照片文件、缩略图都要有效令牌。
- 管理 API 只接受管理令牌；展示 API 只接受展示令牌。
- 管理页初始 URL 附带 `embed=1` 时显示“关闭管理页”，调用 `/api/ui/close`。外部浏览器中该按钮隐藏。

### 管理 API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/photos` | 返回照片列表与总数/未上传数 |
| GET | `/api/photos/{id}/file` | 原图 |
| GET | `/api/photos/{id}/thumb` | 缩略图 |
| POST | `/api/photos/{id}/update` | `{caption?, favorite?}` |
| POST | `/api/photos/delete` | `{ids:[]}` 移入回收站 |
| POST | `/api/photos/restore` | `{ids:[]}` 从回收站恢复 |
| POST | `/api/photos/permanent-delete` | `{ids:[]}` 永久删除 |
| POST | `/api/photos/empty-trash` | 清空回收站 |
| GET | `/api/site/status` | 站点登录状态 |
| POST | `/api/site/login` | `{username, password}`；成功后仅保存 Cookie |
| POST | `/api/site/logout` | 清除会话 |
| POST | `/api/site/upload` | `{ids:[], note:"", approved:true}` |
| POST | `/api/open-folder` | 打开本地照片文件夹 |
| POST | `/api/ui/close` | 请求关闭游戏内管理页 |
| GET | `/api/display-url` | 返回展示页 URL |

### 展示 API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/display/photos` | 非回收站照片的只读列表（含寄语） |
| GET | `/api/display/photos/{id}/file` | 原图 |
| GET | `/api/display/photos/{id}/thumb` | 缩略图 |

## 站点上传

1. 如果本地没有有效会话，要求用户在管理页登录。
2. 过滤回收站/无效 id；数量为 0 或超过 30 时拒绝；`approved` 必须为 `true`；已上传的照片拒绝再次上传，避免重复发帖。
3. 每张图：
   - 本地进行有限压缩（图片过大时转 JPEG，最长边 1600，质量约 0.82）；
   - `POST /api/isles/upload_media`（multipart，字段 `image`）；失败时回退到 `/api/isles/upload_media_chunk`；
   - 记录返回的站点文件名。
4. 构造帖子正文：`[ALBUM:游戏摄影]\n` + 本批说明 + 可选的 `[CAPS:{站点文件名: 寄语}]`。
5. `POST /api/isles/post` 发布；成功后更新照片的 `uploaded`、`siteFile`、`uploadedAt`。
6. 任何一步失败都返回明确错误；不吞掉站点 `msg`；不产生重复的审核确认。

## Web UI 行为

- 侧栏筛选：全部照片、未上传、已上传、收藏、回收站。
- 顶栏：标题、数量、列表/网格切换、多选、选择并上传。
- 网格/列表：真实缩略图、拍摄时间、未上传/已上传/已删除状态。
- 选择照片：勾选/多选模式；底部操作条显示数量；上传、删除、恢复、永久删除、取消。
- 全屏查看：背景全屏、照片居中、上下操作条；上下张、收藏、删除/永久删除/恢复、关闭。
- 翻转寄语：卡片正面为照片，背面为寄语纸面；使用 `docs/design/flip-animation.md` 的关键姿势与时间轴；支持减少动态效果。
- 寄语自动保存：输入后调用更新 API；显示已保存/保存中/错误。
- 上传审核：显示所选缩略图、寄语、数量、目标相册和本批说明输入；必须勾选审核；超 30 张禁用。
- 站点登录：输入用户名和密码；错误信息显示在弹层；成功只提示已连接，不回显密码。
- 游戏内关闭：`embed=1` 时侧栏显示“关闭管理页”。
- `Esc` 优先交给页面处理：依次关闭确认弹层、登录/上传/展示链接弹层、全屏查看器或选择状态；在 `embed=1` 且没有可关闭的页面层时，等待寄语保存后再请求关闭 MCEF 管理页。
- 展示页：只读网格/全屏/翻转；无管理按钮。

## 安全与隐私

- 仅监听回环地址；不写 CORS 响应头。
- 请求路径中的照片 id 只允许索引内文件；防止路径穿越。
- 令牌不复用到站点；站点凭据不写入前端存储。
- 密码只提交给本机 127.0.0.1 的登录接口，不写入日志、索引或 Cookie 文件。
- Cookie 文件只保存站点会话。
- 展示页只读令牌无法访问管理 API。
- 关闭 MCEF 页面时关闭浏览器，释放 CEF 资源。

## 验证

- 纯 Java 单元测试：照片索引（增加/删除/恢复/永久删除/原子写回）、图片压缩/上传请求构造、站点登录和上传（本地 mock HTTP 服务）。
- Web 集成测试：用测试用独立服务器启动 `PhotoWebServer`，Playwright 测试网格/列表、多选删除、回收站恢复、全屏翻转、寄语保存、上传审核、登录/上传错误。
- 构建：`./gradlew build` 生成可放入 `mods/` 的 jar；确认依赖 MCEF 可编译且无服务端必需依赖。
- 游戏内：需要用户在实际 Windows 客户端验证快捷键、取景隐藏 HUD/手、拍照、MCEF 管理与连接。若环境允许，可额外尝试 Linux dev client。
- 真实站点写入测试：只有用户指定并审核过的照片才能上传；开发阶段不进行真实照片上传。

## 待确认/假设

- 上传目标按「游戏摄影」相册普通照片条目实现；不实现 `cameraPhotos` 专用入库。
- WebDisplays 展示页实现为只读；用于你自己的客户端/屏幕，不作公共服务器展示。
- 不配置独立 Forge 配置屏幕；快捷键走标准 Minecraft 按键绑定。站点基址使用新域名，暂不提供 UI 修改入口。
