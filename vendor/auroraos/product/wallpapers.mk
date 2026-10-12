# AuroraAOSP: ship default wallpaper in the ROM (not applied via adb).
# Source image: vendor/auroraos/product/wallpapers/default_wallpaper.jpg
# (sync from repo-root 20260626-124909-00f40d.jpg when updating)

PRODUCT_COPY_FILES += \
    vendor/auroraos/product/wallpapers/default_wallpaper.jpg:$(TARGET_COPY_OUT_PRODUCT)/media/wallpapers/default_wallpaper.jpg

# frameworks/base @drawable/default_wallpaper (boot / reset wallpaper)
PRODUCT_PACKAGE_OVERLAYS += \
    vendor/auroraos/overlay/common
