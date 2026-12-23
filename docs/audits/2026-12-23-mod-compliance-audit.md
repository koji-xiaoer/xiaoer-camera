# 更好的拍照截图管理（xiaoer-camera）：通用 Mod 规范与收录否决项审计

- 审计对象：当前工作树与构建产物（目标版本 v3.0.0），Minecraft Forge 1.20.1 客户端模组；仓库 [Gitee](https://gitee.com/CGWP/xiaoer-camera) / [GitHub](https://github.com/koji-xiaoer/xiaoer-camera)；发布页 [Gitee Release](https://gitee.com/CGWP/xiaoer-camera/releases/tag/v3.0.0) / [GitHub Release](https://github.com/koji-xiaoer/xiaoer-camera/releases/tag/v3.0.0)。
- 审计日期：2026-12-23
- 审计范围：当前源码、资源、`mods.toml`、构建产物、当前 README/设计文档、JUnit 与 Playwright 验证结果；`历史迭代/` 与 v1.0 调研文档不作为当前功能证据
- 方法：源码与元数据检查、jar 内容检查、测试/构建/浏览器回归、公开 Mod 平台检索

## 结论摘要

**当前代码与构建产物未发现明确触发硬性收录否决项的功能或内容**。v3.0.0 Release 与 jar/SHA-256 附件已在 Gitee、GitHub 发布；仍有一个发布前必须补齐的证据：尚未在真实 Minecraft 客户端完成端到端运行验证，对应“低质量/稳定性”判定风险。在线检索还发现截图管理赛道已有多个成熟竞品，但这不是直接否决项。

## 通用 Mod 规范

| 检查项 | 结论 | 证据/说明 |
| --- | --- | --- |
| Mod ID | 通过 | `modId=xiaoercamera`，小写、非模板默认值；主类 `XiaoerCamera` 使用同一 ID，Java 包为 `com.xiaoer.camera`。 |
| 显示名称 | 已修正 | v2.1.0 起为“更好的拍照截图管理”；v3.0.0 同步了内部标识、资源命名空间、作者 `koji-xiaoer` 和仓库命名。 |
| 元数据完整性 | 通过 | `mods.toml` 包含 modId、版本、显示名、作者、说明、原创图标 `logo.png` 和 credits；资源处理显式使用 UTF-8。 |
| 模板默认痕迹 | 通过 | 未发现 `examplemod`、默认模组名或重复默认 MODID；没有把生成器占位内容带入当前资源。 |
| 客户端限定与服务端依赖 | 通过 | `clientSideOnly=true`；权限只使用客户端事件；MCEF 可选且未打包；模组不依赖特定服务器或服务端。 |
| 运行版本与打包 | 部分通过 | 构建成功并已发布 v3.0.0 Release（含 jar 与 `.sha256`）；jar 中有页面、`logo.png` 与 `mods.toml`，不包含 MCEF 或上传服务器接口。真实客户端运行尚未执行，见“待办”。 |
| 可获取性/收费 | 未发现收费 | 源码与 jar 中没有收费入口、秘钥、点卡、内购、二维码或收费弹窗。 |
| 许可与署名 | 已记录 | `mods.toml` 标注 All Rights Reserved，并注明受 Camera Mod 启发但未复制代码/资产；外部依具体发布平台条款另行确认。 |
| 原创资产 | 通过 | 当前图标 `logo.png` 与网页界面为本项目原创；没有复制其他模组的贴图或界面资产；MCEF 仅作为编译依赖，不随 jar 分发，仓库附 `THIRD_PARTY_NOTICES.md` 与 LGPL-2.1 文本。 |
| 外部网络/遥测 | 通过 | 活动源码没有外部 HTTP 客户端或远程请求；Web 页面只使用 `location.origin` 相对地址；Java 只绑定 `127.0.0.1` 随机端口，管理/展示令牌分离，无 CORS。 |
| 文件访问范围 | 通过 | 文件访问集中在 `.minecraft/photos/xiaoer-camera/`（照片、sidecar、索引、缩略图缓存）；v3.0.0 首次使用会把旧 `harmony-camera` 目录整体迁移过来，两个目录同时存在时不覆盖；没有任意扫描磁盘或上传用户文件。 |
| 运行资源 | 通过 | 本地服务使用 4 线程守护线程池，无远程下载、定时任务或常驻高占用循环；照片扫描在管理页请求/刷新时发生。 |
| 文档与测试 | 通过 | 当前有 README、设计/动画/审计文档；28 项 JUnit 测试与 Playwright 页面回归通过（见 README）。 |
| 公开链接/Mod 图标 | 已补 | 已添加原创 `logoFile`；Gitee/GitHub 源码仓库与 v3.0.0 Release 页面已写入 README/审计文档，Release 附件含 jar 与 SHA-256 校验文件。 |
| 真实运行验证 | 待补 | 本机环境没有可用的 Windows Minecraft 图形客户端；详见“待办”。 |

## 收录否决项逐条检查

| # | 规范摘要 | 结论 | 说明 |
| --- | --- | --- | --- |
| 1 | 违法、涉及时政、已引起/极易引起社区矛盾对立 | 未发现 | 当前代码、界面和文档没有此类内容；无法保证外部社区历史评价。 |
| 2 | 低质量（破坏平衡、内容价值、纹理、同类对比） | 未发现明确否决证据；待真实运行验证 | 纯客户端拍照/截图管理，不新增方块/物品/配方，不破坏游戏平衡；28 项自动化测试、完整文档和可用界面。截图管理赛道已有成熟竞品，内容新颖性属于中等，建议在发布页突出取景器、sidecar 元数据、本地 MCEF 管理页的组合差异。 |
| 3 | “秒杀 XX”“XX 神器”等强度对比噱头 | 不存在 | 无强度/神器玩法或宣传语。 |
| 4 | 为特定服务器定制的专属模组 | 已清理 | 当前代码不连接任何特定服务器。v2.1.0 移除了显示名和界面中的旧服务器品牌；v3.0.0 进一步把 `modId`、Java 包、主类、语言键、线程名、照片目录和作者统一为 xiaoer-camera/koji-xiaoer。历史文档和 Git 历史仍保留旧版本来源记录，不参与当前构建。 |
| 5 | 侵权、剽窃或违反原作资产声明 | 未发现 | 没有复制原 Camera Mod 或现有截图管理 Mod 的代码/贴图；`mods.toml` credits 与 README 均说明灵感来源；MCEF 不随 jar 分发。无法仅凭仓库证明所有外部代码来源。 |
| 6 | 不存在的模组、纯计划/空壳、未提供功能、未发布可运行版本 | **部分完成；真实运行待验证** | v3.0.0 Release 已在 Gitee/GitHub 发布，附件含可下载 jar 与 `.sha256`；但本环境没有真实客户端运行证据，审核方仍可能按低质量/稳定性拒绝。 |
| 7 | 绑定特定启动器、无法在任意启动器运行 | 不成立 | 标准 Forge 1.20.1 jar；MCEF 是可选 mod 依赖，不依赖启动器或 WebDisplays。 |
| 8 | 木马、窃取磁盘敏感信息 | 未发现 | 没有外部网络代码；只访问照片目录和游戏画面；sidecar 元数据留在本机；本地服务只监听 `127.0.0.1` 并要求随机令牌；展示 API 只返回 id/createdAt/caption。 |
| 9 | 恶意占用资源、后门、危害服务器运营 | 未发现 | 无远程下载、远程控制或自动上传；客户端侧运行；服务不暴露到局域网/公网。 |
| 10 | 六个月内造成严重社区负面影响 | 无法从仓库验证 | 仓库无此类记录；需发布者确认作者/项目在目标社区的历史。 |
| 11 | 生成器默认名称、重复默认 MODID、恶意占用已有 MODID | 未发现（检索非穷尽） | 名称和 MODID 已自定义；Modrinth API 检索 `xiaoercamera` 与 `xiaoer camera` 均返回 0 条结果；未发现已发布的同名 Minecraft MODID。 |
| 12 | 必须购买才能获取 | 不成立 | 无购买/授权校验；jar 已可构建。 |
| 13 | 道具/玩法强制收费 | 不成立 | 无游戏内购、秘钥或点卡逻辑。 |
| 14 | 遮挡屏幕、定时弹窗、二维码等变相收费 | 不成立 | 无收款二维码、付费解锁或收费弹窗。 |
| 15 | 付费版/免费版限制 | 不适用 | 没有付费版或免费版功能拆分。 |
| 16 | 性行为、色情、低俗内容 | 未发现 | 无相关文本、图像或交互。 |
| 17 | 宣扬/娱乐化恐怖主义等极端内容 | 未发现 | 无相关文本、图像或交互。 |
| 18 | 教唆自杀、自残、虐待、霸凌等危险行为 | 未发现 | 无相关文本、图像或交互。 |

## 名称与外部检索提示

- 新名称“更好的拍照截图管理”在本次公开检索中未发现完全同名 Minecraft 模组；但已有 [Better Screenshot（更好的截图）](https://www.wclbox.com/games/118/modSearchItem/161795)、[Better MC Screenshots](https://modrinth.com/mod/better-mc-screenshots)、[Screenshot Overhaul](https://modrinth.com/mod/screenshot-overhaul) 等同类竞品。名称和定位较接近，建议发布页明确本模组的差异（相机取景器、第三视角、本地元数据筛选、MCEF 本地管理页、无上传接口）。
- [Modrinth API 检索 `xiaoercamera`](https://api.modrinth.com/v2/search?query=xiaoercamera&limit=10) 与 [xiaoer camera](https://api.modrinth.com/v2/search?query=xiaoer%20camera&limit=10) 均返回 0 条结果；这不是对所有平台、私服或本地构建的穷尽证明，发布前仍建议在目标平台再核对一次。
- Forge 客户端限定与 `displayTest` 行为参考 [Forge 1.20.1 MDK mods.toml](https://github.com/MinecraftForge/MinecraftForge/blob/1.20.1/mdk/src/main/resources/META-INF/mods.toml)。

## 后续待办

### 必须完成

- 在真实 Windows Minecraft 1.20.1 / Forge 47.4.16 客户端完成端到端验证，至少覆盖：无 MCEF 时系统浏览器降级、按 `P` 取景、F5 第三视角取景、拍照后 PNG 与 sidecar 落盘、按 `M` 打开管理页、元数据筛选/排序、右键复制、查看器切换、退出与回收站删除。
### 建议完成

- 在发布页补问题反馈与版本更新地址；源码仓库与 Release 地址已写入 README。
- 对与现有截图管理竞品的差异做一句清晰说明，避免被归入同质化低质量模组。
- 复核 All Rights Reserved 许可是否适合目标发布平台；当前没有付费内容。
