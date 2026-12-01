# AuroraLynx 远程画面（VNC 客户端）

| 项 | 内容 |
|----|------|
| 状态 | 源码已接入 Skyward 补丁；主机单元测试通过；真机未验收 |
| 日期 | 2026-11-24 |
| 开关 | `--skyward` |
| 上游基线 | kirklin/skyward `43ec6da19402cf344b966bbb8c85c04fd2ffdcad` |

Recovery 里不放浏览器引擎。页面是一个 VNC 客户端，协议实现用 crates.io 上的 [vnc-rs 0.6.1](https://crates.io/crates/vnc-rs)（MIT OR Apache-2.0）。画面在另一台已经在跑的电脑上绘制，手机只显示帧缓冲并回传触摸和拉丁键盘。

收藏库里没有可复用的 recovery 浏览器或 VNC 方案。

## 用户能看到什么

高级页和设置里的调试列表多一行「远程画面」。页上填写地址和密码后连接。地址不写端口时用 5900；WRP 的 `-vnc` 一般是 `主机:5901`。连上之后画面按比例放进屏幕，手指拖动是按住的指针，点一下是点击。键盘默认打地址和密码；连上后可以切到远端键盘，字符按 X11 Latin-1 keysym 送出。离开这一页会断开。地址和密码只留在当次内存里，不写入设置。

## 不做什么

- 不在 recovery 里跑 Chromium、WebKit 或 Servo。
- 不提供中文输入法。网址可以用页面上的拉丁键盘打进远端浏览器。
- 不另做文件下载。WRP 自己的下载仍是把文件读进那台电脑的内存，并有大约 60 秒的上限。
- 没有公开的 WRP 服务。电脑上要自己跑带图形界面的浏览器和 WRP，例如 `wrp -vnc :5901`。

## 接入

| 角色 | 路径 |
|------|------|
| 补丁 | `vendor/auroraos/skyward-devices/patches/0127-auroralynx-vnc-client.patch` |
| 重放 | `scripts/fetch-skyward.sh` |
| 实现 | 补丁里的 `crates/skyward-ui/src/vncview.rs`，入口在高级页和设置的调试列表 |

编码按 Tight、ZRLE、CopyRect、Raw 协商，像素是 RGBA。Tight 的 JPEG 用已有的 `image` crate 解码。光标伪编码不画进帧缓冲。

## 验证

在补丁打进的 Skyward 树上：

```bash
cargo test -p skyward-ui --offline --lib
```

2026-11-24 主机结果：380 项通过，其中包含地址解析、点击坐标、Raw/JPEG 矩形，以及对 `127.0.0.1:1` 拒绝连接。没有刷机，没有连过真实的 WRP。

2026-11-27，0144 增加 VNC 连接列表，可新增、保存、选择和删除。相同地址保存会更新密码，地址和密码随设置保存至 /metadata/skyward/settings.json。设置文件以 0600 创建。新版镜像尚未生成。
