# cerro recovery GApps 分区预留

| 项 | 内容 |
|----|------|
| 状态 | 已接入 apply 链 |
| 日期 | 2026-08-25 |
| 开关 | `CERRO_GAPPS_RESERVED=1` |
| 上游基线 | VoltageOS 17 / cerro super 12GB |

## 1. 用户能看到什么

- recovery 刷 VANILLA 后再刷 NikGapps / MindTheGapps 时，不再因为 `/system` `/product` 几乎写满而失败
- 不做什么：不预装 GApps；不改 super 总大小

## 2. 为什么做成补丁

Voltage Virtual A/B 走 `BOARD_PRODUCTIMAGE_MINIMAL_PARTITION_RESERVED_SIZE`，system/system_ext 只留约 90MB。ext4 `RESERVED_SIZE` 是镜像里多出来的空闲空间，recovery 安装器靠它拷文件。

## 3. 真相源与 apply

| 角色 | 路径 |
|------|------|
| 数值 | `devices/nubia/cerro/aurora_gapps_reserved.mk` |
| apply | `scripts/apply-aurora-gapps-reserved.sh` |
| 挂载点 | `scripts/apply-cerro-lunaris-build.sh` → `CERRO_GAPPS_RESERVED` |

```
BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE := 1073741824      # 1GB
BOARD_SYSTEM_EXTIMAGE_PARTITION_RESERVED_SIZE := 536870912   # 512MB
BOARD_PRODUCTIMAGE_PARTITION_RESERVED_SIZE := 2147483648     # 2GB
```

用 `:=` 覆盖 `vendor/voltage/config/BoardConfigReservedSize.mk` 的 `?=`。仅对 **ext4** 有效（cerro system/product 已是 ext4）。

## 4. AOSP 落点

| 路径 | 改动 |
|------|------|
| `device/nubia/cerro/BoardConfig.mk` | include `aurora_gapps_reserved.mk` |
| `device/nubia/cerro/aurora_gapps_reserved.mk` | 副本 |

## 5. 验证

```bash
bash scripts/apply-aurora-gapps-reserved.sh
grep -n RESERVED_SIZE source/device/nubia/cerro/aurora_gapps_reserved.mk
```

刷机后在 recovery 看 `/system` `/product` 空闲是否明显大于 90MB。若 super 装不下（编译报 partition too large），把 product 降回 1.5GB 并记 TROUBLESHOOTING。

## 8. 搜索关键词

`BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE`、`BoardConfigReservedSize`、`CERRO_GAPPS_RESERVED`
