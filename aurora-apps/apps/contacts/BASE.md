# contacts — 通讯录

| 项 | 内容 |
|----|------|
| 基座 | LineageOS Contacts（AOSP 栈），随 `source/` 树构建，不在本目录 clone |
| 上游 | https://github.com/LineageOS/android_packages_apps_Contacts |
| license | Apache-2.0 |
| 补丁落点 | `apps/contacts/patches/` |

## 为什么不换 ConnectYou / Fossify Contacts

- 与 Dialer/Telecom 深度耦合（通话记录、快速联系、VT 入口），换栈会破坏电话体验。
- ConnectYou（you-apps/ConnectYou，Compose，2026-07）作纯 UI 参考。

## 改造要点

同 dialer：RRO 色板 + 悬浮底栏 patch + 统一图标。

## 验收

- 导入导出 vCard、合并重复、搜索、收藏、双卡、设为默认通讯录应用不回归。
