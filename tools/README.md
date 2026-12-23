# 开发用浏览器验证

这个目录只放不参与模组运行时的开发工具。当前管理端是纯本地照片库：没有站点登录、上传或发帖入口，所有数据都留在本机。浏览器验证脚本不会修改照片文件或寄语；右键复制会改变系统剪贴板。

## 启动本地开发服务

```bash
JAVA_HOME=/path/to/jdk17 ./gradlew --no-daemon webDev
```

`webDev` 会：

- 把 `tools/fixtures/` 里的 4 张演示图、3 个 sidecar 元数据文件和 `library.json` 复制到 `build/web-dev/photos/`；
- 在没有 Minecraft 的情况下启动 `WebDevMain`；
- 在终端打印 `MANAGEMENT_URL=...` 和 `DISPLAY_URL=...`。

可用参数：

- `-PwebPhotos=/path/to/photos`：换成自己的测试照片目录。

## 运行 Playwright 快速验证

在另一个终端里，把 `webDev` 打印的两个 URL 传给脚本：

```bash
PLAYWRIGHT_CORE=/path/to/node_modules/playwright-core \
CHROME_PATH=/path/to/chrome \
MANAGE_URL='http://127.0.0.1:.../index.html?token=...' \
DISPLAY_URL='http://127.0.0.1:.../display.html?dtoken=...' \
node tools/web-ui-test.cjs
```

如果环境里已经安装了 `playwright-core`，可以省略 `PLAYWRIGHT_CORE`；如果 Playwright 自带的 Chromium 可用，可以省略 `CHROME_PATH`。本机 Chrome 无法启用沙箱时设置 `CHROME_NO_SANDBOX=1`。

脚本检查：

- 管理页与展示页使用新名称“更好的拍照截图管理”，不出现旧服务器品牌；
- 管理页网格/列表切换、占满视口的全屏查看和翻转寄语；
- sidecar 元数据筛选与 FOV/游戏内天数排序；
- 照片背面的元数据列表；
- 全屏查看器的滚轮、`A`/`D` 和左右方向键切换；
- 网格卡片与全屏查看器的右键复制；
- 只读展示页没有管理控件，展示页翻转寄语；
- 页面没有发起任何 `/api/site/` 请求。

页面级剪贴板权限由脚本授予。没有图形会话时，浏览器图片剪贴板路径应优先生效；管理端的本地服务剪贴板兜底入口是 `POST /api/photos/{id}/copy`，它需要可用的系统图形剪贴板。
