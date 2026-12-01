# Custom ROM Hide — **已退役 (superseded)**

**禁止再 apply。** 本系列由 [Neoteric HideDeveloperStatus](../../../docs/features/20261122-neoteric-hide-developer-status.md) 取代。

对照与决策见 [20261122 对照](../../../docs/features/20261122-uwu-neoteric-aospa-hide-compare.md)。历史方案原文保留在 [20261115-per-app-rom-hide-plan.md](../../../docs/features/20261115-per-app-rom-hide-plan.md)。

接入入口已改为失败提示：

```bash
python3 scripts/apply-uwu-custom-rom-hide.py check|apply|revert
# → 退出非 0，提示改用 patches/uwu/neoteric-hide-developer-status/
```

补丁文件与 host-tests 保留供追溯，不删除。
