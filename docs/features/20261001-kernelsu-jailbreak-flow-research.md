# KernelSU「越狱」流程对照与系统级（无 CVE）授权设计

| 项 | 值 |
|----|-----|
| 关联功能 | `docs/features/20261001-kernelsu-system-grant.md`（`AURORA_KSU_GRANT`） |
| 对照来源 | [YuKongA/ghostlock-app](https://github.com/YuKongA/ghostlock-app)、[a2333c/DFRoot](https://github.com/a2333c/DFRoot)（DirtyFrag + CVE-2026-43499） |
| 目标 | **先吃透越狱链路**，再做 ROM 内置、**不用内核漏洞** 的等价授权 |

本文只做流程拆解与设计；不内嵌任何 CVE payload。

---

## 1. 越狱工具实际在干什么（共同点）

两边都不是「刷 boot」。共同骨架：

```
[A 提权] 拿到能改内核态 / 能绕 SELinux 的执行环境
    ↓
[B 放宽] SELinux → permissive（或等价：能读 kallsyms + finit_module）
    ↓
[C 装模块] 用 ksud late-load / insmod 把 kernelsu.ko 打进内存
    ↓
[D 用户态] 安装 ksud、跑 late-load 阶段脚本（post-mount / service / boot-completed）
    ↓
[E 恢复] 视实现而定：恢复 enforce、清理临时 prop、可选 soft-reboot
```

用户说的「先宽容再越狱再恢复」对应的是 **B → C/D → E**，不是 shell 里随手 `setenforce`。

关键点：**B 往往不是普通 uid0+shell 能做的**。DFRoot 快通道是用 **内核模块** 把 SELinux 打成 permissive；GhostLock / 手动链是 CVE 原语拿到能碰内核的能力。我们之前在 `u:r:shell:s0` 里 `setenforce 0` 被 AVC 拒绝，正是因为跳过了真正的 B。

---

## 2. GhostLock（CVE-2026-43499）流水线

来源：[ghostlock-app README](https://github.com/YuKongA/ghostlock-app) / [README_ZH](https://github.com/YuKongA/ghostlock-app/blob/main/README_ZH.md)

| 层 | 作用 |
|----|------|
| Frontend | `root_child` 启动 / 交接 |
| Backend | CVE-2026-43499 futex 原语（按内核 profile 选路线） |
| Middleware | 6.6/6.12 select 树形 waiter；6.1 `getsockopt(TCP_ZEROCOPY_RECEIVE)`；5.15 multicast |

行为要点：

1. **按精确 `uname -r` 匹配 profile**，不匹配直接拒绝。
2. 需要已装 KernelSU / ReSukiSU / KowSU 提供 **ksud**；没有 ksud 时 W1/W2 仍可能拿到 uid 0，但 **不加载模块**。
3. adb/shell 调试会跳过 W3（无 seccomp），便于验证。
4. 终点仍是：**有能力之后靠 ksud 加载 KernelSU LKM**。

对 Plasma 的启示：系统授权只需替代 Frontend+Backend（提权）；**C/D 仍应走官方 `ksud late-load`**，不要自造装模块协议。

---

## 3. DFRoot（DirtyFrag + 43499）流水线

来源：[a2333c/DFRoot](https://github.com/a2333c/DFRoot)（S25U fork，文档齐全）

### 3.1 快通道 DirtyFrag（CVE-2026-43284）

文档写明的步骤：

1. AES-CBC ESP 原地解密 + `splice()` 改只读文件的 page cache  
2. 把 LKM 写入 `/vendor/lib64/libstagefrighthw.so` 再 `finit_module`  
3. **内核侧把 SELinux 设成 permissive**  
4. hook `libc` / `libc++`，借 `modprobe` 域拉起自带 ksud  
5. **late-load KernelSU**

这是「先 permissive 再装 KSU」的完整范本；permissive 来自 **已加载的漏洞 LKM**，不是 toolbox `setenforce`。

### 3.2 手动链 CVE-2026-43499

```
helper --run-payload …     → 拿 root（概率型）
helper -c "cp ksud …"      → 落到 /data/local/tmp
helper --late-load         → bind-mount /system/bin/logcat，再 exec「logcat late-load …」装 KSU
```

成功日志要同时有 `exploit completed` 与 `done=1 root=1`。

### 3.3 late-load 之后还要注意什么（DFRoot v1.8/v1.9）

| 点 | 结论 |
|----|------|
| `ksud late-load` 阶段 | 只跑 `late-load / post-mount / service / boot-completed`，**不含 post-fs-data** |
| `/system/bin/su` | 常在 post-fs-data 才挂上；不 soft-reboot 则本轮可能没有 `su` |
| 替代提权 | APK 内 `libksud.so debug su` → `ioctl(KSU_IOCTL_GRANT_ROOT)`，不依赖 `/system/bin/su`、不弹授权 |
| soft-reboot | 他们后来默认 **去掉**，避免「开机后又重启一次」打断后续任务 |
| 持久化 | 漏洞只在内存；每次开机要重跑（开机自动） |

---

## 4. 对照：CVE 链 vs Plasma 现状

| 步骤 | GhostLock / DFRoot | 我们之前错在哪 | 系统级（无 CVE）应对 |
|------|-------------------|----------------|----------------------|
| A 提权 | CVE / DirtyFrag LKM | 误刷 init_boot；或 uid0 但仍是 shell 域 | **init 正式执行**（已有 `aurora_ksu_grant` / sync / Settings kick） |
| B 放宽 | 内核模块改 permissive，或 CVE 后能力足够 | shell 里 `setenforce` → AVC deny | **init 域 `setenforce 0`**，或 **sepolicy 允许 grant 域读 kallsyms + finit_module**（不必全局 permissive） |
| C 装模块 | `ksud late-load` / `insmod`（kallsyms） | kallsyms 被拒 → `Cannot parse kallsyms` | B 成功后再调 ksud；校验 `/sys/module/kernelsu` |
| D 用户态 | 拷 ksud、跑阶段脚本；可用 `debug su` | 只看 late-load exit code，假阳性 `late_load_ok` | 以 **module_live** 为准；可选预装 `/system_ext/bin/ksud` |
| E 恢复 | 视实现；DFRoot 倾向不 soft-reboot | 默认 soft-reboot=1 易误伤 | 默认 **soft_reboot=0**；enforce 能关则再 `setenforce 1` |

---

## 5. 系统级授权目标流水线（无漏洞）

与越狱同构，但 A/B 换成 ROM 合法能力：

```
Settings / 开机 sync
    → init 启动 aurora_ksu_grant（必须能碰到 SELinux / kallsyms）
        → [B] setenforce 0   （或专用 sepolicy，见下）
        → [C] ksud late-load --allow-shell --kmi <…> --package-name <Manager>
        → 断言 -d /sys/module/kernelsu
        → [E] setenforce 1（若 B 改过）
        → 可选 soft-reboot（默认关）
        → 状态 prop：module_live / late_load_fail / …
```

### 5.1 B 的两种合法实现（按优先级）

1. **Init 包装（推荐先做）**  
   `aurora_ksu_grant.rc` 用 init 的 `exec`/`service` **不要** `seclabel u:r:shell:s0`。  
   先前 shell seclabel 的 service 能跑但读不了 kallsyms；纯 exec 有时不触发——需要在 cerro 上固定一种「确为 init 域」的写法并打日志打出 `ctx=`。

2. **sepolicy 最小放行（更干净）**  
   给专用域（如 `aurora_ksu_grant`）允许：
   - `read` `proc_kallsyms`
   - `setenforce` / 写 `selinuxfs`
   - 加载模块所需能力  
   这样甚至可以 **不** 全局 permissive，更接近「系统授权」而不是「整机宽容」。

禁止：再走 Magica CVE、DirtyFrag、GhostLock payload；禁止为测通路去刷 init_boot。

### 5.2 验收标准（对齐 DFRoot 经验）

- `getprop debug.plasma.ksu.grant.status` → `module_live`  
- 存在 `/sys/module/kernelsu`  
- Manager（SukiSU）能看到驱动；可用 `ksud debug su` 验证 ioctl 提权  
- **不要**仅凭 late-load 进程 exit 0 判成功  
- 默认不 soft-reboot；需要时用户在 Settings 打开

### 5.3 明确不在范围内

- 不持久化进 boot（与 DFRoot「每次开机重装」一致时，系统授权也应可每次开机重放）  
- 不修改 `packages.xml` 做 system UID  
- 不与用户自刷的 Magisk/其它 LKM 抢装；已有 `/sys/module/kernelsu` 则跳过并标 `already_loaded`

---

## 6. 实现清单（后续改代码时按此序）

1. 固定 grant 执行域：日志强制打印 `ctx=`；必须非 `u:r:shell:s0` 才能进入 late-load，否则 status=`need_permissive_ctx`  
2. B：init 成功 `setenforce 0`（或 sepolicy）；失败则不要假装 late-load OK  
3. C：`ksud late-load` + 模块断言；预置 `/system_ext/bin/ksud`（apply 脚本拷贝，勿再用 debugfs 手改分区）  
4. E：恢复 enforce；soft-reboot 默认 0  
5. Settings 文案改为「系统 late-load（替代 Magica/GhostLock 提权段）」  
6. 回写 `vendor/auroraos/ksu-grant/`，`bash scripts/apply-all.sh` 可重放；真机 fastbootd 刷 system_ext 验证  

---

## 7. 参考链接

- [GhostLock One-Tap（CVE-2026-43499）](https://github.com/YuKongA/ghostlock-app)  
- [DFRoot S25U 适配（DirtyFrag + 43499）](https://github.com/a2333c/DFRoot)  
- KernelSU `userspace/ksud` late-load 阶段（DFRoot 文档引用）：`late-load / post-mount / service / boot-completed`
