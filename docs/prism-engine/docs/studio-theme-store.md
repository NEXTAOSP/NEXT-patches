# [待重构参考] 主题目录协议与外部包转换记录

> [!WARNING]
> **演进说明（2026-11-27）**：按 `docs/prism-refactoring-roadmap.md` M4 里程碑，全仓将统一为纯净 **Apache-2.0** 并清退 SukiSU（GPL-3.0）派生代码与 `.sukisu`/SKTH 专有协议；仅通用的纯开源 HTTPS 静态目录协议（`catalog.json` + SHA-256 原子下载校验）将在全新自举的 `:prism-studio` 中重写保留。

Studio 的「主题文件 → 主题商店」统一显示内置主题包和用户启用的网络来源。来源可搜索、筛选、添加、停用、删除；目录离线缓存按完整源地址隔离。没有虚构的公共服务器，内置包离线可用，自建服务器使用下述目录协议。

## 来源协议

HTTPS 目录根下放 `catalog.json`，字段沿用 SukiSU 的 schema 1：

```json
{"schema":1,"themes":[{"id":"example","name":"Example","version":"1.0.0","author":"Author","description":"说明","format":"openmiui","path":"themes/example.zip","previewPath":"previews/example.png","size":1234,"sha256":"文件的64位十六进制SHA256"}]}
```

`format` 为 `openmiui` 或 `sukisu`，不写时从 `.sukisu` 后缀/来源类型推断。`size` 和 `sha256` 必须与完整下载文件相符。资源仅接受源内相对路径，拒绝越级路径、跨域 URL 和重定向；每包最大 128 MiB，目录最大 8 MiB。源可声明 `maintenance:true`，客户端不会显示该目录。下载使用临时文件，校验后原子替换，解析成功前不改变当前主题。

SukiSU 来源使用其公开 `client/access` / `client/refresh` 设备访问协议，凭据只存应用私有 preferences，排除云备份与设备转移。不带 root 业务、账号投稿、评论或上传功能。公共源可用性由服务端决定；仓内网络测试使用注入的本地响应，不创建远程账号。

## .sukisu 转换

固定上游 e16a00b 的格式 v1–v5：识别 SKTH AES-GCM 容器和明文 `theme.json` ZIP；认证完整密文后才读取 ZIP。导入可转为 Pack 的内容：浅深颜色角色、种子/配色规格、导航/手势选项、页面缩放、背景及图像颜色效果、主题卡背景、贴纸变换、自定义标题/文字、底栏图标，以及自适应浅深两套外观。资源转成有限尺寸 PNG、建立 SHA-256 资源索引，后续导出为标准 OpenMIUI ZIP。

上游 root 页面已移除，对应 root 业务字段不会执行；无对应宿主语义的字段、未支持的视觉字段在工作室转换报告中明确列出。保留的自定义文字全部可随 Pack 往返，只有 OpenMIUI 对应入口的标签会显示。图标 `home/superuser/module/setting` 按原四个位置映射到 `studio/catalog/about/theme`，报告注明映射，不带入其管理功能。背景支持锐化、饱和度、对比度、亮度；沉浸式状态条/横幅映射到通用卡片布局，渐进模糊沿导航栏边缘从清晰到高斯模糊。仍不能把格式可读取称为上游全部视觉一致，root 业务没有对应界面。

## 通用契约

Kit 自有 `appearance.scene.v1` 与 `appearance.variants.v1`，GPL 适配只在 Studio。`scene` 描述 Pack 内背景/卡图、颜色滤镜、文字、最多5贴纸及稳定导航槽位。`modeVariants.light/dark` 可完整覆盖 `theme/chrome/motion/scene` 区块，null 继承共用。选择分支后由各自原生 renderer 解析，编辑与持久化仍保留完整原始分支。编辑器「背景与装饰」支持共用、浅色覆盖、深色覆盖和恢复继承。

验证包含真实 SKTH 编解码、GCM 篡改拒绝、资产缺失/越级/超限拒绝、Pack ZIP 与原子 session 往返、协议凭据与缓存隔离。无手机时不宣称视觉、GPU shader、手势、进程级冷启动或公共源端到端已通过。
