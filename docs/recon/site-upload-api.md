# 和谐小镇站点上传链路排查

- 排查日期：2026-12-23
- 目标页面：[phantom_isles](https://harmonytown-nb.3q.hair/feature/phantom_isles)
- 方式：使用提供的账号登录后只读查看页面与前端代码；只做 GET、`OPTIONS` 探测和登录，**没有上传照片、发布动态或删除任何内容**。
- 说明：本文件不记录密码与会话 Cookie。

## 1. 域名与端口

- 旧地址 `http://app.harmonytown.top/`、`https://app.harmonytown.top/` 目前都返回 `307`，跳到 `https://harmonytown-nb.3q.hair/`。
- 上传与页面接口应直接使用新的 `https://` 地址，避免依赖旧的跳转；没有发现独立的上传端口，仍然是标准的 443。
- 站点框架线索：`Werkzeug/3.1.8 Python/3.12.10`，Flask 风格接口。

## 2. 登录

| 用途 | 方法与路径 | 说明 |
|---|---|---|
| 登录 | `POST /api/player_login` | JSON `{"username": "...", "password": "..."}`，成功后下发 `session` Cookie |
| 检查会话 | `GET /api/session_check` | 返回当前账号与登录状态 |

`/feature/phantom_isles` 匿名访问会返回 401；登录后可正常读取。

## 3. 图片上传

从前端代码确认，页面使用两条上传路径：

1. `POST /api/isles/upload_media`
   - `multipart/form-data`
   - 字段：`image`（文件）、`is_bg`（是否背景图，默认 `false`）
   - 返回文件名，供插槽/相册使用。
2. `POST /api/isles/upload_media_chunk`
   - JSON 分片上传：`upload_id`、`index`、`total`、`ext`、`data`、`is_bg`
   - 前端在上传失败时自动回退到此接口。

前端会在图片大于约 1.2 MB 且不是 GIF/HEIC 时，先在浏览器里压缩；服务端还支持后续处理。以上属于读取前端代码得出的结论，**未执行真实上传**。

## 4. 发布与相册

- 发布：`POST /api/isles/post`，JSON `{text, images, section}`。
- 相册通过文本前缀表达：`[ALBUM:游戏摄影]\n正文`。因此「游戏摄影」相册会同时包含系统相机照片和玩家用帖子上传的照片。
- 页面前端发布器的单次选图上限是 **30 张**（超过会提示“最多30张！”）。
- `GET /api/isles/space?u=<账号>` 返回 `cameraPhotos` 与 `posts`；其中 `cameraPhotos` 来自系统的「游戏摄影」相册条目。
- 前端对 `cameraPhotos` 只调用 `DELETE /api/isles/camera_photo` 删除；`OPTIONS /api/isles/camera_photo` 只允许 `DELETE`，没有找到浏览器端用于写入 `cameraPhotos` 的 POST 接口。把照片作为「游戏摄影」相册内容上传时，可行路径是“普通图片上传 + 发帖到该相册”。

## 5. 对接本项目的结论

- 模组是客户端原生 HTTP 客户端，不受浏览器 CORS 限制，可以直接调用上述接口。
- 上传适配分两层：`/api/isles/upload_media`（失败回退 chunk）和 `/api/isles/post`；每批强制最多 30 张。
- 登录使用账号密码换取会话 Cookie；本地只应保存会话，不保存明文密码。上传前必须在管理页勾选“已审核”并由使用者确认。
- 如果需要的是把照片写入 `cameraPhotos` 这个“游戏相机专用相册”，而不是作为帖子进入「游戏摄影」，则还需要站点侧专用入库接口；当前页面代码中看不到这个写入口。

## 6. 待验证事项

- 真实上传、发帖、压缩和失败回退都尚未执行；需要先由用户审核并指定照片，再获得授权后进行小批量测试。
- 会话有效期、接口限流、错误返回结构、删除行为需要在真实测试中确认。
- 账号密码已经在对话中出现过，建议在测试前后更换一次密码或使用临时凭据。
