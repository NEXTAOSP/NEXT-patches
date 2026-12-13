# prism-engine 补丁集

`prism-engine` 的真源是仓库内 `vendor/auroraos/prism-engine`（构建树里的
`source/external/aurora-prism-engine` 由 `scripts/prepare-uwu-prism-engine.py` 生成，不要直接改）。

| 补丁 | 应用根目录 | 内容 |
| --- | --- | --- |
| `vendor-uwu.patch` | `vendor/uwu` | Prism engine 在 vendor 构建联调入口（`config/common.mk`） |
| `prism-runtime-glass-reserved.patch` | `vendor/auroraos/prism-engine` | D：`system.wallpaper.v1` / `system.font.v1` 标 `RESERVED` 并产出 `PrismPack.warnings`；B：`system.glass.v1` + `SystemGlassSpec` + `system/glass.json` 校验 |

应用（补丁路径以 engine 目录为根，第一段前缀已裁掉）：

```bash
cd vendor/auroraos/prism-engine
git apply ../../../../patches/uwu/prism-engine/prism-runtime-glass-reserved.patch
```

`series.json` 中该条目的 `revision` 为外层仓库 HEAD（`ca72d65`），因为 engine 目录不是独立 git 仓库。

校验：`git -C /data/AuroraAOSP apply --check -R --directory=vendor/auroraos/prism-engine <patch>` 通过。
