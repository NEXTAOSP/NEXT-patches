# Iconify integration (disabled)

PlasmaAOSP **does not** ship Iconify in production builds.

Iconify was removed because:

- Priv-app + runtime overlay compilation triggered `adb remount` workflows and left
  kernel **overlayfs** on `/system` (`/mnt/scratch/overlay/`), which anti-cheat
  and banking apps detect.
- Iconify RRO (`OverlayManager`) is unrelated to kernel overlayfs, but the full
  Iconify port depended on remount/shell paths unsuitable for a clean user ROM.

## Do not add to product

- No `iconify.mk` / `IconifyPrebuilt` / `IconifyOverlay*` in `PRODUCT_PACKAGES`
- No `com.plasmaaosp.iconify` priv-app
- No Settings `IconifyCustomization` entry

`scripts/cleanup-iconify-from-source.sh` runs during `apply-plasma-system.sh` to
purge any leftover Iconify tree in `source/` and stale `out/` install paths.

## Re-enable later (manual)

When revisiting Iconify, prefer **static RRO only** (no priv-app remount, no
`ResourceManager` shell). Do **not** run `adb remount` on daily-driver devices.

Upstream: [Iconify](https://github.com/Mahmud0808/Iconify) (DrDisagree).
