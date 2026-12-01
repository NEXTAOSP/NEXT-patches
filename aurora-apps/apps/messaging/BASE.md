# messaging — 短信

| 项 | 内容 |
|----|------|
| 基座 | LineageOS Messaging（AOSP Messaging 栈），随 `source/` 树构建 |
| 上游 | https://github.com/LineageOS/android_packages_apps_Messaging |
| license | Apache-2.0 |
| 补丁落点 | `apps/messaging/patches/` |

## 为什么不换 QKSMS / Fossify Messages

- QKSMS 2023-06 起停更（moezbhatti/qksms）。
- Fossify Messages 活跃但 MMS/群发/双卡弱于 AOSP 栈；备选保留。

## 现实约束

- RCS：开源生态无解（仅 Google Messages 私有实现），本套件不承诺 RCS。

## 验收

- SMS 收发、MMS 图片、搜索、双卡、黑名单、设为默认短信应用不回归。
