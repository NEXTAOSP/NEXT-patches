# Prism 系统字体

- 入口为设置中的 Prism → 系统字体，仅在系统用户显示。可从文件选择器导入一个 TTF 或 OTF，也可恢复默认字体。应用可能需要重开才能看到变化。
- 复用 uwuAOSP 17 的 `FontManager.installCustomFont()` 和 `clearCustomFont()`。导入先暂存至应用缓存，再把只读文件传给系统服务。框架负责字体校验、持久化和默认字体回退。
- 此入口提供单项字体管理，并通过 Prism 语义宿主跟随 Studio 发布的布局主题。PrismEngine 主题包的整体导入和混搭仍需系统接入。

## 重放与构建

```bash
python3 scripts/prepare-uwu-prism-engine.py
python3 scripts/apply-uwu-prism-engine.py apply
python3 scripts/apply-uwu-prism-font.py apply
python3 scripts/apply-uwu-prism-font.py check --require-applied
python3 scripts/start-uwu-build.py --bounded --jobs 3 uwuPrism
```

补丁基线见 [series.json](../../patches/uwu/prism-font/series.json)。源码回退用同一脚本的 `revert`。真机应先在设置中恢复默认字体，再验证移除补丁的构建。

## 验收

在 cerro 分别导入含中英文字形的字体和仅含拉丁字形的字体，确认字体切换及中文回退。验证点取消、损坏或超限文件后原有字体仍可用，以及重启后的保存状态、恢复默认和次用户入口隔离。真机尚未验收。
