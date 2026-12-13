# 明文 mtz 年代样本矩阵（不加密）

> 2026-10-26 产品决定：**不做付费加密包 AES 解密**；本表只收 **明文 zip** 样本。  
> 闭源 `.mtz` 仅本地 `马克笔UI/` / `artifacts/`，不进 git。

## 策略

| 情况 | 行为 |
|------|------|
| 模块头 `PK\x03\x04` | 抽取色表/资源进 Studio |
| 非 zip / 疑似加密 | `skippedEncrypted` + 记因，**不解密** |
| rights 侧车 | 记录；系统 `isLegal` 留给 P1，Studio 不消费 |

## 本地样本（MarkUI，均明文）

| 文件 | uiVersion | 明文模块数 | 加密模块 | 色词典(全表) | 备注 |
|------|-----------|------------|----------|--------------|------|
| `[8月OS3]MarkUI-Light.mtz` | 17 | 13 | 0 | 1348 | HyperOS3 主测；L4 + 色词典真机 PASS |
| `[对8月版本的问题修补1]MarkUI-Light.mtz` | 17 | 13 | 0 | 1348 | OS3 修补 |
| `[12月]MarkUI.mtz` | 10 | 14 | 0 | 1503 | 偏旧 uiVersion |
| `初版MarkUI.mtz` | 10 | 11 | 0 | 1503 | 早期 |
| `秋更MarkUI.mtz` | 10 | 12 | 0 | 1503 | 秋更 |
| `秋更bug版MarkUI.mtz` | 10 | 12 | 0 | 1503 | bug 版 |

对照 MIUI10～HyperOS4：**uiVersion 10 ≈ 偏旧 / MIUI·早期 Hyper**；**17 ≈ HyperOS3 适配面**。尚缺独立 MIUI10 / HyperOS4 专用明文包——有则追加本表，加密包只记「跳过」不进矩阵 PASS。

## 自检

```bash
python3 - <<'PY'
# 见 tools 或手动：PK 头检测 + description uiVersion
PY
./gradlew :design-kit:testDebugUnitTest
```
