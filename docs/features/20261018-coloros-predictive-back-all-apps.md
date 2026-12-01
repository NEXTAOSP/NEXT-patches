# ColorOS 风格：全应用预见式返回

> **状态（2026-10-18）**：默认强制开启。

## 机制

AOSP `WindowOnBackInvokedDispatcher.ALWAYS_ENFORCE_PREDICTIVE_BACK` 读  
`persist.wm.debug.predictive_back_always_enforce`；为真时忽略 App 是否声明 `enableOnBackInvokedCallback`。

## 落地

| 位置 | 改动 |
|------|------|
| `frameworks/base/.../WindowOnBackInvokedDispatcher.java` | 默认 prop **1** |
| `SystemUI Flags.kt` | `WM_ALWAYS_ENFORCE_PREDICTIVE_BACK` default **true** |
| `vendor/plasmaos/product/plasmaos.mk` | `PRODUCT_PRODUCT_PROPERTIES` 写入 prop=1 |

Launcher 侧收口弹簧见 `ColorOsPredictiveSpringConfig`（`ji.q`）。

## 注意

- 改 framework 默认需含 `framework.jar` 的刷包/重启才进进程；热推 Launcher **不够**。  
- 真机可先：`adb shell setprop persist.wm.debug.predictive_back_always_enforce 1` 后重启。
