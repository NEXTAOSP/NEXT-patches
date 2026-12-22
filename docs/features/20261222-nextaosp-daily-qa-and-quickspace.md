# NEXTAOSP 每日一问（Daily Q&A）· 桌面彩蛋与精选展示设计

- **日期**：2026-12-22
- **目标基线**：VoltageOS 6.4 / Android 17（`source-voltageos/`，`NEXTAOSP` `17` 分支）
- **状态**：已确认设计决策，实施中

---

## 1. 目标与边界

让用户在系统内每天向服务器提交 1 个问题、回答他人的问题，并经服务器端人工审核后：
1. 以**系统通知**推送（用户可关闭）；
2. 在**桌面顶部彩蛋（Launcher3 QuickSpace）**展示当日问题，点击后**不跳转日历**，而是打开独立设计的**回答填写弹层**；
3. 在**桌面菜单（精选列表）**按服务器下发的配置展示人工精选回答（用户可关闭）；
4. 提供专门的**问答页面**浏览当日问题、全部已审核回答与精选标记，以及提交每日提问。

**约束**：
- 所有推送、桌面彩蛋、精选展示均提供独立开关，关闭后立即撤销对应展示并回退为上游默认行为（例如 QuickSpace 恢复原有日历/PSA 逻辑）。
- 服务端异常、断网或开关关闭时必须静默降级，不得阻塞桌面或引发崩溃。
- 用户可见文案统一使用 **NEXTAOSP** 品牌。

---

## 2. 总体架构

```text
┌──────────────────────────────────┐
│   NEXTAOSP Daily Q&A Server      │  Go 单二进制（复用 zt-account 部署模式，Caddy 443 反代）
│   - SQLite 持久化                │
│   - 人工审核 / 精选配置管理接口  │
└───────────────┬──────────────────┘
                │ HTTPS (JSON)
                ▼
┌──────────────────────────────────┐
│  NextDailyQa (系统应用)          │  packages/apps/NextDailyQa (org.nextaosp.dailyqa)
│  - DailyQaSyncJob (JobScheduler) │  定时拉取今日问题、精选配置、审核状态
│  - DailyQaNotificationHelper     │  新问题 / 审核结果通知（受开关控制）
│  - AnswerSheetActivity           │  桌面彩蛋专用回答填写弹层（透明底半屏 Sheet）
│  - DailyQaActivity               │  专门问答浏览与每日提问页面
│  - DailyQaProvider               │  向 Launcher3 只读暴露今日问题与精选列表（无网络耦合）
└──────────┬─────────────┬─────────┘
           │             │
           ▼             ▼
┌──────────────────┐  ┌────────────────────────────────┐
│ Launcher3        │  │ Powerhub 设置页                │
│ QuickSpaceView   │  │ - 通知推送开关                 │
│ QuickEventsCtrl  │  │ - 桌面彩蛋开关                 │
│ (彩蛋展示与点击) │  │ - 桌面菜单精选展示开关         │
└──────────────────┘  │ - 打开「每日一问」完整页面入口 │
                      └────────────────────────────────┘
```

### 为什么拆成独立 `NextDailyQa` + `ContentProvider`
- `Launcher3` 不直接引入网络请求、认证或周期任务，保持桌面轻量与稳定。
- 回答弹层与问答主页面复用同一套主题、状态与 API 客户端，改动聚焦且易于在多机型间共用。

---

## 3. 服务端数据模型与 API 契约（草案）

### 3.1 数据表（SQLite）
- `questions`：`id`, `device_hash`（匿名设备哈希，不存明文 IMEI）, `author_name`, `content`, `status`（`pending`/`approved`/`rejected`）, `reject_reason`, `created_date`（`YYYY-MM-DD`, 与 `device_hash` 构成每日 1 题唯一约束）, `created_at`, `approved_at`, `is_active_today`
- `answers`：`id`, `question_id`, `device_hash`, `author_name`, `content`, `status`（`pending`/`approved`/`rejected`）, `is_featured`（人工精选标记）, `featured_rank`, `created_at`
- `featured_config`（单行/版本化）：
  - `enabled`: bool（服务端总开关）
  - `max_count`: int（桌面菜单最多展示条数，如 `3`）
  - `ratio_percent`: int（`0..100`，与本地普通彩蛋/条目轮播占比）
  - `updated_at`: timestamp

### 3.2 客户端 API（前缀 `/api/v1/qa`）
| 方法与路径 | 说明 |
|-----------|------|
| `GET /today` | 返回当日已审核问题 `question`、已审核回答统计与 `featured_config` |
| `GET /questions/{id}/answers?cursor=&limit=` | 分页获取指定问题下已审核回答（精选置顶） |
| `POST /questions` | 提交今日提问（服务端校验每设备每日 1 题 + 内容长度/去重） |
| `POST /questions/{id}/answers` | 提交回答（初始状态 `pending`，审核后展示） |
| `GET /featured` | 返回桌面菜单精选回答列表（`author_name`, `summary`, `question_id`, `answer_id`）及 `max_count` / `ratio_percent` |
| `GET /mine` | 查询本设备提交的提问/回答审核状态（用于可选的审核结果通知） |

### 3.3 管理员审核与配置 API（前缀 `/api/v1/admin/qa`，独立 Bearer Token）
- `GET /pending`：拉取待审核问题与回答队列
- `POST /questions/{id}/review`：`{ "decision": "approved"|"rejected", "reason": "...", "set_today": true }`
- `POST /answers/{id}/review`：`{ "decision": "approved"|"rejected", "featured": true|false, "featured_rank": 1 }`
- `PUT /config/featured`：`{ "enabled": true, "max_count": 3, "ratio_percent": 30 }`
- 同时提供简易单页 Web 管理后台或 CLI 子命令，方便人工审核与随时调整精选比例。

---

## 4. 桌面彩蛋与专门回答弹层设计

### 4.1 QuickSpace 接入点（已源码定位）
- 文件：
  - `packages/apps/Launcher3/src/com/android/launcher3/quickspace/QuickSpaceView.java`（第 442、447、468、473 行：点击事件委托给 `mController.getEventController().getAction()`）
  - `packages/apps/Launcher3/src/com/android/launcher3/quickspace/QuickspaceController.java`
- 策略：
  1. 当 `next_daily_qa_easter_egg_enabled == 1` 且 `DailyQaProvider` 返回有效当日问题时，QuickSpace 优先按配置展示该问题文案（或按 `ratio_percent` 与原 PSA 彩蛋轮换）。
  2. 点击该行时，**拦截原日历 Intent**，改为启动显式 Intent：`org.nextaosp.dailyqa/.AnswerSheetActivity`（携带 `question_id`、`question_text`）。
  3. 当开关关闭或无有效数据时，**完全走原有 `QuickEventsController` 日历/PSA 逻辑**。

### 4.2 回答填写弹层（`AnswerSheetActivity`）
- **形态**：透明背景全屏 Activity + 底部圆角 Modal Sheet（最大宽度 480dp，圆角 `28dp`，适配深浅色 Monet 与键盘 `adjustResize`）。
- **内容元素**：
  1. 顶部拖拽手柄 + 标题「今日一问」+ 右上角关闭按钮（`×`）
  2. 问题卡片（完整展示问题文本与提问者昵称）
  3. 昵称输入框（选填，默认记住上次昵称）+ 多行回答输入框（字数计数，如 `0/200`）
  4. 底部操作栏：「查看全部回答」（跳转 `DailyQaActivity`）+ 主按钮「提交回答」
- **动效**：
  - 进入：遮罩 `alpha 0 -> 0.4` + Sheet `translationY` 弹性上滑（Spring，无生硬线性位移）
  - 关闭/提交成功：轻度回弹后滑出；提交成功展示简短确认态（提示「已提交，审核通过后展示」）并自动关闭。
- **降级与容错**：断网/超时保留输入框内容不丢失，显示内联错误与重试按钮。

### 4.3 桌面菜单精选回答列表
- 在桌面长按菜单（或 QuickSpace 展开面板）中，当 `next_daily_qa_featured_enabled == 1` 且服务端 `featured_config.enabled == true` 时：
  - 严格按 `max_count` 截断显示精选回答（每条以「作者名：回答摘要」展示，点击进入 `DailyQaActivity` 并高亮定位该条回答）。
  - `ratio_percent` 控制精选展示与普通彩蛋项的轮换占比。

---

## 5. 专门问答页面（`DailyQaActivity`）

- 顶部：当日问题高亮卡片（含回答数、已精选数、「我来回答」按钮、「每日提问」按钮）。
- 列表：精选回答置顶（带「精选」徽章），其余已审核回答按时间倒序分页加载；每条展示昵称、时间、正文。
- 「每日提问」Sheet：校验今日是否已提交；已提交则展示当前状态（待审核 / 已通过 / 已拒绝及原因）。
- 「我的提交」Tab/入口：查看本机历史提问和回答审核状态。
- 右上角菜单：直达 Powerhub「每日一问」开关设置页。

---

## 6. 用户控制开关（`Settings.System`）

| 开关 | Settings Key | 建议默认值 | 关闭后行为 |
|------|-------------|-----------|-----------|
| 通知推送开关 | `next_daily_qa_notif_enabled` | `0`（关）或 `1`（开，待确认） | 取消未读推送并停止发送新问题/审核通知 |
| 桌面彩蛋开关 | `next_daily_qa_easter_egg_enabled` | `1`（开） | QuickSpace 立即恢复原生 PSA 与日历点击行为 |
| 桌面菜单精选展示开关 | `next_daily_qa_featured_enabled` | `1`（开） | 桌面菜单立即隐藏精选回答列表 |

---

## 7. 已确认决策（2026-12-22）

1. **每日提问限制与重复处理**：每台设备每日 1 题（自然日 0 点重置）+ 完全重复文本拦截；精选配置使用 `enabled` + `max_count` + `ratio_percent`（`0..100`）。
2. **审核失败通知方式**：在「我的提交」页显示拒绝状态与原因，**同时**在通知开关开启时推送一条静默通知提示审核未通过。
3. **三个开关默认值**：
   - `next_daily_qa_notif_enabled`：默认 `0`（关）
   - `next_daily_qa_easter_egg_enabled`：默认 `1`（开）
   - `next_daily_qa_featured_enabled`：默认 `1`（开）
4. **服务端部署与路径**：复用现有 `zt-account` 同台 VPS（Caddy 443，公网路径 `https://103.11.76.29/dailyqa/`，内部监听 `127.0.0.1:18444`）。
