# `<功能短名>`

> 复制本文件为 `docs/features/<id>-<slug>.md` 后填写。`<id>` 建议 `YYYYMMDD-slug`。  
> 写完后把链接加到 `docs/features/README.md`。

| 项 | 内容 |
|----|------|
| 状态 | 草稿 / 开发中 / 已接入 apply 链 / 暂停 |
| 日期 | YYYY-MM-DD |
| 开关 | `SOME_TOGGLE=1`（`docs/aurora-patch-toggles.md`） |
| 上游基线 | ASCP OS sixteen-qpr2（对照可用 `source-lunaris/`） |

## 1. 用户能看到什么

- 功能一句话：
- 设置路径（或系统默认行为）：
- 不做什么（边界）：

## 2. 为什么做成补丁

- 离开 `source/` 也能在下次 `repo sync` 后重放的原因：
- 和 Lunaris / InfinityX / Avium 的关系（覆盖、共存、restore 白名单）：

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 补丁 / vendor 文件 | |
| apply 脚本 | `scripts/apply-....sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` 中的 `patch_run ...` |
| 开关 | |

干净树重放：

```bash
bash scripts/apply-all.sh
# 或单独：bash scripts/apply-....sh
```

幂等约定：已应用时如何检测（MARKER / 文件是否存在 / patch --dry-run）。

## 4. AOSP 落点

其他 agent 接入时要改或会碰到的上游路径（相对 `source/`）：

| 路径 | 改动类型 | 说明 |
|------|----------|------|
| `frameworks/base/...` | unified diff / python / 整文件拷贝 | |

不要改、以及为什么：

## 5. 实现要点

- 关键类 / 方法 / 资源名：
- MARKER 或 patch hunk 锚点：
- overlay / sysprop / sepolicy（如有）：

## 6. 上游更新后怎么做

1. `bash scripts/sync-ascp-upstream.sh`（或用户指定的 sync）
2. `bash scripts/apply-all.sh`
3. 若失败：根据本节更新锚点，**不要**只手改 `source/`
4. 把失败记入 `docs/TROUBLESHOOTING.md`

已知易漂移点：

## 7. 验证

- apply 后应存在的文件或 MARKER：
- 编译目标（如 `python3 scripts/start-uwu-build.py SystemUI` / `bash scripts/build-cerro.sh`）：
- 真机检查步骤：

## 8. 搜索关键词

给其他 agent 在 `source/` 里定位用，例如：`UdfpsFpIconDrawable`、`AuroraOS:`。

## 9. 相关文档

- `docs/TROUBLESHOOTING.md` 条目标题：
- 分层 / 开关：`docs/infinityx-lunaris-auroraos-layers.md`、`docs/aurora-patch-toggles.md`
