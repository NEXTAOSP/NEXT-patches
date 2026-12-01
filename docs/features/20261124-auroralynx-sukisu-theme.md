# AuroraLynx 移植 SukiSU 主题引擎与主题商店

| 项 | 内容 |
|----|------|
| 状态 | 暂停。半成品已从 recovery 源码和会重放的补丁里移出，留在 `vendor/auroraos/skyward-devices/hold/sukisu-theme/0127-sukisu-theme-package-and-store.patch`。要继续时把该补丁放回 `patches/`，再跑 `scripts/fetch-skyward.sh` |
| 日期 | 2026-11-24 |
| 开关 | 沿用 `--skyward`。外观仍写 recovery 自己的设置文件 |
| 来源 | [SukiSU-Nova](https://github.com/SukiSU-Nova/SukiSU-Nova) `main`（原 SukiSU Ultra）。管理器协议 GPL-3.0 或更高版本 |
| 对照 | [Material 3 Expressive](20261123-auroralynx-md3e.md) |

SukiSU Ultra 已改名为 SukiSU Nova。主题引擎和商店客户端在管理器里。商店服务器不在该仓库，Recovery 只做客户端，继续访问现有镜像。

实现用 Rust 按本文的包格式和 HTTP 接口重写，放进 `vendor/auroraos/skyward-devices/patches/`。不把 Kotlin 文件拷进 recovery。加密包的密钥以 `ThemePackageCrypto.kt` 为准，在实现时从该文件读取，不写入本文、补丁说明或提交信息。

## 已有能力

Recovery 已有 Miuix 与 Material 3 Expressive、浅色与深色、默认色 / 手动种子 / 壁纸取色、Tonal Spot 2025、卡片和底栏透明度 0–35%、减少动态效果，以及一张壁纸。没有主题包，没有商店，没有账号。

## 组件怎么接

Compose 控件不进 recovery。每一项都落到现有的 `skyward-ui` 绘制，缺的只加一种控件。按下缩放继续用已经对齐的 0.97 弹簧。

| SukiSU 组件 | Recovery 接法 |
|----|----|
| `TonalCard`、`SegmentedListItem` | 现有分段卡片。容器色在主题包未覆盖时仍用 `surfaceContainer`，包内的 `card` 覆盖优先 |
| `ExpressiveSlider` | 现有 16 dp 轨道、4×44 手柄 |
| 强调色按钮、开关、输入框、弹出选择 | `button`、`switch`、`text_field`、`choices` |
| 搜索框 | 现有搜索条，查询在本机过滤目录 |
| 主题卡片列表 / 网格 | 新的图片卡片行。预览图用现有 JPEG、PNG、WebP 解码，按卡片宽度缩小后缓存 |
| 标签条 | 一排可横向拨动的分段按钮。自适应标签固定在第一位，其余按目录里的出现次数取前 18 个 |
| 排序菜单 | `choices`：默认、热度、下载量、最新、名称、大小 |
| 详情图库 | 横排图片，点开后全屏，左右滑动切换 |
| Markdown 说明和更新日志 | 只画标题、段落、列表和链接文字。链接可复制，不打开浏览器 |
| 下载和上传进度 | 现有 `progress_bar`，旁边写已传字节、总字节和剩余时间 |
| 试用、应用、删除确认 | 现有滑动确认 |
| 颜色覆盖编辑 | 每个令牌一行，右侧是当前色和六位输入 |
| 透明度、模糊、遮罩、缩放 | 现有滑块。卡片透明度从包内的 10–91 映射到 recovery 的 0–35，写回主题包时再映射回去 |
| 首页经典 / 沉浸式 | 设备状态页的两种排法。经典是通栏卡；沉浸式是胶囊加可选横幅 |
| 贴纸 | 叠在设备状态卡上的图片。变换只保留平移、缩放和旋转 |
| 底栏自定义图标 | 四个槽位对应设备状态、常规刷机、高级刷机、设置。无图时用现有矢量图标。图片边长限制 256 px |
| 评论、私信、账号表单 | 现有键盘和文本框。私信不是单独接口，回复走评论接口 |
| 模块说明行数和排序 | 模块列表的行数上限，以及「已启用优先」「名称顺序」这两项。Zygisk、元模块、WebUI 优先只保存在包里，不改变列表 |

这些字段读取并保存，但不改变 recovery 行为：应用图标、预测返回、滑动关闭、页面拦截、整页缩放、跟随系统壁纸。Recovery 没有系统壁纸服务，`SYSTEM` 和 `MONET_SYSTEM` 保持用户当前的浅色或深色。管理器专有文案键同样保存，只显示 recovery 里存在的句子。

自定义文案按键覆盖。首页和四个主页面使用这些键：`home.title`、`page.home`、`page.settings`、`page.appearance`、`page.theme_store`、`page.about`、`page.install`、`settings.language`。其余键留在包里，供以后导出时原样写回。

## 主题包

文件类型是 `application/x-sukisu-theme`。外层可以是明文 zip，也可以是 `SKTH` 头加 12 字节初始向量的 AES-GCM。解开后是 zip。`theme.json` 最大 64 KiB，单张背景最大 64 MiB，解压图片合计最大 256 MiB。格式版本 1 到 5 都要读，写出使用版本 5。缺一半浅色或深色的自适应包整包拒绝。未知字段保留。

| 版本 | 内容 |
|----|----|
| 1–2 | 一套外观 |
| 3 | `light` 和 `dark` 各一套，图片按模式分开 |
| 4 | `appearance` 颜色和图片效果 |
| 5 | 沉浸式首页尺寸。底栏图标是附加条目，版本号仍是 5 |

Zip 条目：

- `theme.json`
- `background`、`card_background`、`card_sticker_<序号>`
- 自适应再加 `background_light`、`background_dark`、`card_background_light`、`card_background_dark`、`card_sticker_light_<序号>`、`card_sticker_dark_<序号>`
- `bottom_bar_icon_<槽位>`，槽位只接受 `home`、`superuser`、`module`、`setting`

`theme.json` 的字段与管理器 `ThemePackageData`、`ThemeVariantData` 同名：`version`、`uiMode`、`themeMode`、`miuixMonet`、`keyColor`、`colorStyle`、`colorSpec`、卡片透明度、背景模糊、背景遮罩、普通模糊、渐进模糊、首页隐藏项、贴纸变换、`homeLayout`、`homeStatusAlignment`、三项缩放、`homeCardImageStyle`、`showHomeCardImageWithoutBackground`、浮动底栏、底栏模糊、导航角标、预测返回、滑动关闭、页面拦截、页面缩放、模块说明行数、七项模块排序、`customHomeTitle`、`customTexts`、`appIconId`、`bottomBarIcons`、`appearance`、`adaptive`、`light`、`dark`。

颜色模式取值：`0` 跟随系统、`1` 浅色、`2` 深色、`3` 跟随系统并取色、`4` 浅色取色、`5` 深色取色、`6` 纯黑深色。调色风格默认 `TonalSpot`，规格默认 `SPEC_2025`。2025 规格只用于 `TonalSpot`、`Neutral`、`Vibrant`、`Expressive`。

颜色覆盖令牌：`accent`、`onAccent`、`textPrimary`、`textSecondary`、`textDisabled`、`surface`、`card`、`outline`、`error`。可分 `shared`、`light`、`dark`。图片效果是背景的 `sharpen`、`saturation`、`contrast`、`brightness`。

布局取值：`classic`、`immersive`。对齐：`start`、`end`。卡片图：`banner`、`off`；旧值 `window` 当成 `banner`。状态缩放 0.5–3，胶囊缩放 0.5–1.5，状态宽度 0.45–1。

应用前把当前外观打成备份包。试用期间用备份替换；离开主题页或重启后恢复备份。正式应用才改设置文件。导出必须能再被本机导入，并保留未知字段。

## 商店接口

镜像基址以 `/` 结尾。内置四个，按这个顺序：

1. `https://themes.oddnexus.top/`
2. `https://themes.neko.shirkneko.top:8443/`
3. `https://themes.zako.shirkneko.top:20005/`
4. `https://themes.shirkneko.top:41112/`

未登录时，设备地区使用后三个；探测到 VPN 时只用第一个。当前镜像失败后换下一个，三十分钟后再试原来的。用户也可以自己添加源。除本机回环外只接受 HTTPS。

账号接口在 `<基址>account/api/`。网页账号页在 `<基址>account/`。所有写请求带 `X-Requested-With: SukiSUThemeAdmin`。登录、注册、忘记密码和设备码请求再带 `X-Client: android`。登录后的请求带 `Authorization: Bearer <令牌>`。401 时清掉该镜像的会话。

设备访问令牌和账号令牌是两套。目录、健康检查和匿名下载使用设备令牌；账号功能使用登录令牌。

### 设备令牌

| 方法 | 路径 | 作用 |
|----|----|----|
| POST | `client/access` | 用导入的设备凭据换访问令牌。请求体 `{"name":"SukiSU Android"}`，可带已有 Bearer |
| POST | `client/refresh` | 请求体 `{"refreshToken":"..."}` |

访问令牌前缀是 `sa_`，刷新令牌前缀是 `sr_`。Recovery 只保存用户导入的完整凭据，不生成新的设备身份。凭据不进日志。

### 目录和下载

| 方法 | 路径 | 作用 |
|----|----|----|
| GET | `catalog.json` | 目录。带 `If-None-Match`，304 时用本地缓存 |
| GET | `health` | 镜像健康 |
| GET | `<entry.path>` | 主题包。路径必须是相对路径，不能含 `..`，不能是绝对网址 |
| GET | `submit` | 无账号时的整包投稿，multipart |
| POST | `account/api/submit` | 已登录投稿，multipart |

目录 JSON 与 `ThemeStoreCatalog` 同形：`schema`、`formatVersion`、`minFormatVersion`、`supportedFormats`、`generatedAt`、`maintenance`、`themes`。`maintenance` 为真时只显示维护页，不展示列表。

每条 `themes[]` 使用 `ThemeStoreEntry`：`id`、`version`、`name`、`author`、`authorHash`、`description`、`tags`、`adaptive`、`r18`、`license`、`minManagerVersion`、`formatVersion`、`size`、`sha256`、`path`、`previewPath`、`avatarPath`、`screenshotPaths`、`updatedAt`、`changelog`、`downloads`、`heat`。

`id` 必须匹配 `^[a-z0-9][a-z0-9-]{0,63}$`。`sha256` 是 64 位小写十六进制。体积在 1 字节到 128 MiB 之间。本地文件名是 `<id>-v<version>.sukisu`。已有同体积且哈希相符的文件不再下载。

下载先请求 `Range: bytes=0-0`。响应带正确的 `Content-Range` 时按 2 MiB 分块并行，每块校验起始偏移。服务器忽略 Range 时退回单流，并保留 `.part` 以便续传。并行进度写在 `.part.meta`。完成后比对 SHA-256，不符则删除并报错。

健康检查返回 `ThemeStoreHealth`：`ok`、`status`、`version`、`uptimeSeconds`，以及 `checks.database`、`checks.storage`、`checks.catalog`、`checks.pending`。每一项有 `ok`、`latencyMs`，目录项还可有 `themes` 和 `generatedAt`。

### 上传

已登录的大文件走 `<基址>account/api/uploads/`。请求头还有 `X-Client: android` 和 Bearer。

| 方法 | 路径 | 作用 |
|----|----|----|
| POST | `uploads/init` | 建立会话 |
| PUT | `uploads/<uploadId>/<index>` | 上传一块。内容类型是原始字节 |
| POST | `uploads/<id>/complete` | 请求体 `{}`，合并分块 |

`init` 请求体是 `ThemeStoreUploadInitRequest`：`filename`、`size`、`fingerprint`（`文件名:大小:修改时间`）、`chunkSize`。小于 16 MiB 用 2 MiB 一块，16–64 MiB 用 4 MiB，更大用 8 MiB。实际块大小以服务器返回为准。

会话返回 `ThemeStoreUploadSession`：`ok`、`uploadId`、`filename`、`size`、`chunkSize`、`totalChunks`、`received`、`receivedBytes`、`resumed`、`uploadTargets`、`receivedLocal`、`error`。`uploadTargets` 里的每个镜像带 `id`、`name`、`baseUrl`、`ticket`。有目标列表时，缺块要在主镜像补齐后再完成。完成响应是 `ok`、`complete`、`missing`、`error`。

投稿表单字段：`id`、`version`、`formatVersion`、`name`、`author`、`authorId`、`authorApplyNote`、`description`、`tags`、`license`、`minManagerVersion`、`changelog`。包要么是 `package` 文件，要么是已经传完的 `uploadId`。附件是 `preview`、可选的 `avatar`，以及最多 6 张 `screenshots`。分块上传成功时，附件也可以改成服务器返回的引用。响应是 `ThemeStoreSubmitResponse`：`ok`、`pending`、`id`、`submissionId`、`autoApproved`、`sha256`、`message`、`error`。

主题包上传上限 128 MiB。预览和截图单张上限 12 MiB，上传前压成 WebP。

### 账号

| 方法 | 路径 | 请求 | 作用 |
|----|----|----|----|
| POST | `auth/login` | `{"login","password"}` | 返回令牌和用户 |
| POST | `register` | `username`、`displayName`、`email`、`password` | 注册 |
| GET | `profile` | Bearer | 刷新资料。401 删除会话 |
| GET | `config` | | `email`、`github`、`qq`、`registration`、`accountUrl` |
| POST | `auth/forgot-password` | `login`、`email` | 找回密码 |
| POST | `auth/device/start` | | 设备码登录。返回 `deviceCode`、`userCode`、`verifyUrl`、`expiresIn`、`interval` |
| GET | `auth/device/poll?deviceCode=` | | `approved` 时收下会话 |
| POST | `auth/logout` | `{}` | 退出 |
| GET | `follows` | Bearer | 已关注作者 |
| POST | `follows/follow` | `{"authorHash"}` | 关注 |
| POST | `follows/unfollow` | `{"authorHash"}` | 取消关注 |
| GET | `preferences` | Bearer | `showR18`、`showR18Set`、`consentVersion`、`consentAt` |
| POST | `preferences` | `showR18`、`consentVersion`，字段可缺 | 同步 R18 和同意版本 |
| GET | `theme-id/next` | Bearer | 下一个主题编号和作者身份 |
| GET | `my-themes` | Bearer | 已发布主题 |
| GET | `submissions` | Bearer | 投稿 |
| POST | `my-themes/withdraw` | `{"id"}` | 撤回 |
| POST | `my-themes/restore` | `{"id"}` | 恢复 |
| GET | `my-themes/<id>/download?history=0` | Bearer | 下载自己的包且不记入下载历史 |
| GET | `themes/<id>/comments` | 可匿名 | 评论列表 |
| POST | `themes/<id>/comments` | `content`、`visibility`、`parentId` | 发表评论或私信回复 |
| POST | `comments/delete` | `{"id"}` | 删除评论 |
| GET | `messages` | Bearer | 私信会话 |
| GET | `users/search?q=` | Bearer | 提及用户 |
| GET | `history?kind=&limit=` | Bearer | `kind` 为 `view` 或 `download` |
| POST | `history/view` | 主题标识 | 记录浏览 |
| POST | `history/download` | 主题标识 | 记录下载 |
| POST | `history/delete` | `kind`、`all`、`ids` | 删除历史 |
| GET | `preview?path=` | Bearer | 账号可见的预览图。`path` 要做百分号编码 |

登录响应必须 `ok == true` 且同时有 `user` 和 `token`。用户字段沿用 `AccountUser`：`id`、`username`、`displayName`、`email`、`avatar`、`role`、`status`、`emailVerified`。作者字段沿用 `AccountAuthor`，主题摘要沿用 `AccountThemeSummary`。评论沿用 `ThemeComment`，可见性默认 `public`。会话按镜像基址分开保存。

R18 主题看条目的 `r18`，旧目录则看标签。未同意前不显示、不下载。同意状态和账号偏好双向同步。

## 页面

设置里的外观页增加四项：导入主题、导出主题、试用结束后应用、打开主题商店。商店使用现有 WLAN。

商店页依次是：源和健康、搜索、标签、排序、列表或网格、详情。详情里是图库、说明、校验、下载、试用和应用。已登录后从同一页进入资料、关注、历史、投稿、评论和私信。维护中的源只显示维护说明和重试。

## 验收

1. 用版本 1、3、4、5 的样例包做导入、导出再导入。未知字段还在。坏哈希、超限图片、缺一半的自适应包拒绝且不改当前外观。
2. 试用后返回备份。正式应用后重启，风格、种子、覆盖色、两套壁纸、贴纸和底栏图标仍在。
3. 宿主测试覆盖目录 304、维护开关、Range 分块、忽略 Range 时的单流续传、401 清会话，以及上表每个路径的请求体。测试使用本地假服务器，不访问公网镜像。
4. 真机在 WLAN 打开、关闭、下载中断和源维护四种情况下各做一次。记录设备和结果。未做真机前不把商店标成完成。

现有 `recovery.img` 不包含这项。半成品补丁不在 `patches/` 里，`scripts/fetch-skyward.sh` 不会重放它。
