# Harmony Camera Implementation Plan

> 状态（2026-12-23）：本计划已落地为 v1.0；当前验证结果、截图和仍待真实客户端验证的项目见项目根 README。以下复选框是原始执行清单，未逐项回填。

> **For agentic workers:** 逐条执行本计划；用 `- [ ]` 复选框跟踪，一次只推进一个任务，完成一个就标记。用户已确认开始实现，采用 Hands-on 方式。

**Goal:** 实现 Forge 1.20.1 客户端拍照模组和本机 Web 照片管理端，完成本地拍照、管理、翻转寄语和审核上传。

**Architecture:** 客户端模组直接用 MCEF 打开本机 HTTP 页面；照片库、Web API、站点上传都是纯 Java，可用 JUnit 和 Playwright 独立测试。展示页与管理页共用渲染资源，但使用不同令牌和只读 API。

**Tech Stack:** Java 17、Forge 47.4.16、ForgeGradle 6、MCEF 2.1.6（可选）、Java `HttpServer`/`HttpClient`、Gson、JUnit 5、原生 HTML/CSS/JS、Playwright（测试）。

**Spec:** `docs/specs/2026-12-23-harmony-camera-design.md`

## Global Constraints

- Minecraft 1.20.1、Forge 47.x、Java 17；模组 `mods.toml` 标记 `clientSideOnly=true`。
- 不依赖 WebDisplays；MCEF 为可选依赖 `[2.0.0,)`。
- MCEF 不在编译产物里重复打包，使用 `compileOnly`。
- 站点基址 `https://harmonytown-nb.3q.hair`；不调用真实上传测试，除非用户指定照片并审核。
- 管理页与展示页令牌分离；服务只绑定 `127.0.0.1`，静态资源公开、API/图片需要令牌。
- 上传单批不超过 30 张；`approved` 必须为 true；不保存密码，只保存站点 Cookie。
- 桌面布局；不做手机端。照片翻转遵循 `docs/design/flip-animation.md`。

## Review Focus

- 管理页被外部浏览器重开但 URL 没有令牌时，必须仍能通过会话或给出明确提示，不能泄露照片。
- 照片文件名含中文、空格、引号或 `..` 时，不得路径穿越或产生坏 URL；只能操作索引中的文件。
- 30 张限制、未审核请求和回收站照片必须在服务端再次拒绝上传，不能只靠前端禁用按钮。
- 站点登录过期、上传超时、部分图片上传失败和发布失败时，不更新错误的全局状态，不产生半成品帖子。
- 没有 MCEF、CEF 未初始化、浏览器创建失败时，`M` 必须安全降级为系统浏览器，不能崩溃。

---

### Task 1: Forge 工程骨架与可构建基线

**Files:**
- Modify: `build.gradle`, `gradle.properties`, `src/main/resources/META-INF/mods.toml`
- Add: `src/main/java/com/harmonytown/camera/HarmonyCamera.java`
- Add: `.gitignore`

**Interfaces:**
- Produces: `HarmonyCamera.MOD_ID = "harmonycamera"`, client bootstrap hook.

- [ ] **Step 1:** Initialize git repository and add `.gitignore` (`build/`, `.gradle/`, `run/`, `logs/`, `*.class`, `site-session.json`).
- [ ] **Step 2:** Add MCEF `compileOnly` dependency and JUnit 5 test dependencies in `build.gradle`.
- [ ] **Step 3:** Create `HarmonyCamera` with `@Mod("harmonycamera")`; on client distribution register client bootstrap only.
- [ ] **Step 4:** Run `JAVA_HOME=/home/x/opt/jdk17 ./gradlew --no-daemon compileJava`.
- [ ] **Step 5:** Commit the buildable skeleton.

### Task 2: 照片库与缩略图

**Files:**
- Add: `src/main/java/com/harmonytown/camera/photo/PhotoRecord.java`
- Add: `src/main/java/com/harmonytown/camera/photo/PhotoLibrary.java`
- Add: `src/main/java/com/harmonytown/camera/photo/ThumbnailService.java`
- Add: `src/test/java/com/harmonytown/camera/photo/PhotoLibraryTest.java`

**Interfaces:**
- `PhotoRecord` fields: `id` (filename), `createdAt`, `sizeBytes`, `width`, `height`, `caption`, `favorite`, `trashed`, `uploaded`, `siteFile`, `uploadedAt`.
- `PhotoLibrary(Path root)`: `list()`, `find(String id)`, `update(String id, Consumer<PhotoRecord>)`, `deleteToTrash(List<String>)`, `restore(List<String>)`, `permanentDelete(List<String>)`, `emptyTrash()`, `fileOf(String id)`, `refresh()`.
- `ThumbnailService(PhotoLibrary library)`: `byte[] thumbnail(String id, int maxSide) throws IOException`.
- IDs are file names only; reject `/`, `\`, `..` and files not in index.

- [ ] **Step 1:** Write failing tests for newly scanned images, caption/favorite persistence, trash/restore/empty, permanent file deletion, missing files, traversal ids, and atomic index rewrite.
- [ ] **Step 2:** Run `./gradlew --no-daemon test --tests '*PhotoLibraryTest'`; expect failure.
- [ ] **Step 3:** Implement `PhotoRecord`, `PhotoLibrary`, Gson serialization, atomic index write; implement `ThumbnailService` with ImageIO and `.thumbnails/` cache.
- [ ] **Step 4:** Run tests green and commit.

### Task 3: 站点客户端与审核上传服务

**Files:**
- Add: `src/main/java/com/harmonytown/camera/web/SiteClient.java`
- Add: `src/main/java/com/harmonytown/camera/web/UploadService.java`
- Add: `src/main/java/com/harmonytown/camera/web/SiteException.java`
- Add: `src/test/java/com/harmonytown/camera/web/SiteClientTest.java`

**Interfaces:**
- `SiteClient(URI baseUri, Path cookieFile)`: `status(boolean force)`, `login(String username, String password)`, `logout()`, `uploadImage(byte[] data, String filename, String contentType)`, `publishPost(String note, List<String> images, Map<String,String> captions)`.
- `UploadService.upload(List<String> ids, String note, boolean approved)` returns `UploadResult(int uploaded, List<String> siteFiles)`; rejects empty, >30, trashed/missing, approved=false.
- Site login: `POST /api/player_login` JSON; status: `GET /api/session_check`; upload: `POST /api/isles/upload_media` multipart field `image`, fallback `POST /api/isles/upload_media_chunk`; publish: `POST /api/isles/post` with `text` and `images`.
- Persist only CookieManager cookies to `site-session.json`; never the password.

- [ ] **Step 1:** Write tests using a local JDK `HttpServer` mock: login success/expired, upload multipart success, chunk fallback, post text `[ALBUM:游戏摄影]` + `[CAPS:{...}]`, >30 rejection, approved=false rejection, cookie persistence.
- [ ] **Step 2:** Run tests and see them fail.
- [ ] **Step 3:** Implement `SiteClient`, `UploadService`, JSON/error mapping, image compression (max side 1600 JPEG 0.82 only when needed).
- [ ] **Step 4:** Tests green; no real site requests in this task; commit.

### Task 4: 本机 HTTP 服务、静态资源与测试入口

**Files:**
- Add: `src/main/java/com/harmonytown/camera/web/PhotoWebServer.java`
- Add: `src/main/java/com/harmonytown/camera/web/JsonResponses.java`
- Add: `src/test/java/com/harmonytown/camera/web/WebDevMain.java`
- Add: `src/test/java/com/harmonytown/camera/web/PhotoWebServerTest.java`

**Interfaces:**
- `PhotoWebServer(Path photoRoot, Path cookieFile, URI siteBase)`: `start()`, `stop()`, `managementUrl(boolean embed)`, `displayUrl()`, `consumeCloseRequest()`.
- Bind `127.0.0.1:0`; `SecureRandom` admin/display tokens; token via `token`/`dtoken` query or `X-HC-Token`/`X-HC-Display-Token` header.
- Endpoints in spec §Web 服务接口. Static resources from `/web/`; no CORS.
- `WebDevMain` starts server with a temp/library dir for browser tests.

- [ ] **Step 1:** Write tests for token rejection (admin/display separation), photo listing, caption update, delete/restore, image/thumbnail access, traversal rejection, 30-limit/approval rejection, no CORS.
- [ ] **Step 2:** Implement `PhotoWebServer` and response helpers.
- [ ] **Step 3:** Start `WebDevMain` and fetch `/index.html?token=...` via curl/HTTP; verify static assets; stop.
- [ ] **Step 4:** Tests green; commit.

### Task 5: Web 管理页与展示页

**Files:**
- Add: `src/main/resources/web/index.html`
- Add: `src/main/resources/web/display.html`
- Add: `src/main/resources/web/app.js`
- Add: `src/main/resources/web/display.js`
- Add: `src/main/resources/web/styles.css`
- Add: Playwright test script under `tools/web-ui-test.cjs` (or `src/test/js/`)

**Interfaces:**
- Consume all management/display APIs from Task 4.
- Real `<img>` thumbnails and full images.
- UI state per spec; full-screen flip uses `docs/design/flip-animation.md`.
- Token read from query param; stored in `sessionStorage`; if absent, show "请从游戏内重新打开管理页".
- `embed=1` shows close button and sends `POST /api/ui/close`.

- [ ] **Step 1:** Build the management page shell using the approved structure (grid/list, sidebar, full-screen viewer, upload review, login modal, caption back).
- [ ] **Step 2:** Implement selection, delete/restore/empty trash, favorite, caption save, site status/login/logout, upload review and 30-limit; wire API errors.
- [ ] **Step 3:** Implement display page read-only APIs.
- [ ] **Step 4:** Start `WebDevMain`, run Playwright through desktop flows, capture screenshots, and verify no console errors.
- [ ] **Step 5:** Commit.

### Task 6: 客户端拍照模式

**Files:**
- Add: `src/main/java/com/harmonytown/camera/client/ClientKeys.java`
- Add: `src/main/java/com/harmonytown/camera/client/CameraController.java`
- Add: `src/main/java/com/harmonytown/camera/client/ScreenshotCapture.java`
- Add: `src/main/java/com/harmonytown/camera/client/ClientRuntime.java`

**Interfaces:**
- `KeyMapping` names: `key.harmonycamera.viewfinder` (default `P`), `key.harmonycamera.management` (default `M`), category `key.categories.harmonycamera`.
- `CameraController`: toggle, exit, capture; pause/cancel HUD, hand, FOV, scroll, mouse; Esc exits.
- `ScreenshotCapture`: request clean capture, read RenderLevelStageEvent, move PNG to photo dir, notify.

- [ ] **Step 1:** Add key mappings and translation keys; register in `RegisterKeyMappingsEvent`.
- [ ] **Step 2:** Implement camera mode events: FOV range 5–90, scroll step 5, cancel overlays and hand, draw viewfinder overlay (opaque bars/brackets/zoom bar/hint).
- [ ] **Step 3:** Implement clean screenshot (after level render, before GUI) and move to photo dir with timestamp name; show saved message.
- [ ] **Step 4:** Compile; verify debug paths and `has no server usage`.
- [ ] **Step 5:** Commit.

### Task 7: 游戏内 MCEF 管理页与降级

**Files:**
- Add: `src/main/java/com/harmonytown/camera/client/McefBridge.java`
- Add: `src/main/java/com/harmonytown/camera/client/McefManagementScreen.java`
- Modify: `ClientRuntime`/client tick handling

**Interfaces:**
- `ClientRuntime.ensureServer()` returns running `PhotoWebServer`.
- `McefBridge.open(String url)`: if `ModList.get().isLoaded("mcef")` and `MCEF.isInitialized()`, open `McefManagementScreen`; return true else false.
- Fallback opens system browser.
- Screen creates MCEF browser, resizes to window pixels, forwards mouse/keyboard, closes browser on close.

- [ ] **Step 1:** Implement server lifecycle and management URL with `embed=1`.
- [ ] **Step 2:** Implement `McefManagementScreen` using MCEF input/render pattern; close with Esc; consume close-request flag.
- [ ] **Step 3:** Implement fallback to system browser and log no token.
- [ ] **Step 4:** Compile with MCEF compileOnly; verify optional dependency and `clientSideOnly`.
- [ ] **Step 5:** Commit.

### Task 8: 展示页、构建、安装与说明

**Files:**
- Modify: `README.md`
- Add: screenshots under `效果截图/`
- Add: `历史迭代/README.md` if this is the first delivered iteration
- Build output: `build/libs/harmonycamera-1.0.0.jar`

**Interfaces:**
- `PhotoWebServer.displayUrl()`.
- Admin page button "复制展示链接" uses `/api/display-url`; no extra server dependency.

- [ ] **Step 1:** Implement display page and read-only API; verify admin token cannot use display? Display token cannot use admin.
- [ ] **Step 2:** Run `./gradlew --no-daemon build`; verify jar contents include web assets and mods.toml.
- [ ] **Step 3:** Run JUnit and Playwright tests; save real UI screenshots to `效果截图/`.
- [ ] **Step 4:** Optionally install built jar into the user's mods folder only after reporting; do not remove existing mods.
- [ ] **Step 5:** Update README current status, known limitations (no in-game runtime verified here), and history; commit.

## Self-Review Notes

- Spec coverage: all requirements map to Tasks 1–8; WebDisplays display is Task 8.
- Real-site upload test is deliberately not in the plan until the user approves specific photos.
- In-game runtime verification is listed as a user-assist step because this build environment cannot run the Windows client.
