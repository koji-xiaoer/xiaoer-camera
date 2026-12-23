# 开发用浏览器验证

这个目录只放不参与模组运行时的开发工具。浏览器验证脚本是**只读**的：它不会提交站点登录、不会点击上传确认，也不会修改照片寄语。

## 启动本地开发服务

```bash
JAVA_HOME=/path/to/jdk17 ./gradlew --no-daemon webDev
```

`webDev` 会：

- 把 `tools/fixtures/` 里的 4 张演示图复制到 `build/web-dev/photos/`；
- 在没有 Minecraft 的情况下启动 `WebDevMain`；
- 在终端打印 `MANAGEMENT_URL=...` 和 `DISPLAY_URL=...`。

服务默认把站点基址指向 `http://127.0.0.1:18080`，但浏览器快速验证不需要站点在线。要手动测试站点登录/上传，可以先运行本机 mock 站点：

```bash
python3 tools/mock-site.py
```

mock 站点只接受测试账号 `tester` / `secret`，不读取也不写入用户凭据；不要把 `webDev` 的 `-PwebSite` 指向真实站点来做未审核的自动上传。站点接口的完整错误路径由 `src/test/java` 下的 `MockSiteServer` 集成测试覆盖。

可用参数：

- `-PwebPhotos=/path/to/photos`：换成自己的测试照片目录；
- `-PwebCookie=/path/to/site-session.json`：换站点会话文件；
- `-PwebSite=http://127.0.0.1:18080`：换站点基址。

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

脚本检查：管理页网格/列表切换、占满视口的全屏查看、翻转寄语、上传确认前的必选勾选、只读展示页没有管理控件、展示页翻转。脚本不会提交登录或上传表单；站点登录和上传错误路径由 `src/test/java` 下的 JUnit + `MockSiteServer` 覆盖，真实站点写入需要另行获得照片审核授权。
