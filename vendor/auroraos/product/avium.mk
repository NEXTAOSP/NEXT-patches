# AuroraAOSP: AviumUI feature packages

$(call inherit-product-if-exists, vendor/auroraos/product/lockscreen_store.mk)

PRODUCT_PACKAGES += \
    AviumUseful \
    AviumSystemUIEX \
    FeatureSettings \
    AviumLyricBarCore \
    AviumLockscreenEdit \
    AviumFreeWindow \
    AuroraThermalProfiles \
    DepthWallpaperHelper \
    MoonOCR \
    MoonWidget \
    privapp_whitelist_org.exthm.moonwidget \
    privapp_whitelist_org.avium.aviumuseful \
    privapp_whitelist_org.avium.systemuiex \
    privapp_whitelist_org.exthm.featuresettings \
    privapp_whitelist_org.exthm.rmoonorc \
    privapp_whitelist_org.plasmaaosp.thermal \
    privapp-permissions-org.avium.alivenotifscore.xml \
    privapp-permissions-org.avium.lockscreenedit.xml

PRODUCT_SOONG_NAMESPACES += \
    packages/apps/AviumUseful \
    packages/apps/AviumSystemUIEX \
    packages/apps/FeatureSettings \
    packages/apps/AviumLyricBarCore \
    packages/apps/AviumLockscreenEdit \
    packages/apps/MoonOCR \
    packages/apps/AuroraThermalProfiles \
    packages/apps/DepthWallpaperHelper \
    vendor/auroraos/prebuilt/MoonWidget \
    vendor/auroraos/prebuilt/AviumFreeWindow

SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += \
    vendor/auroraos/avium/sepolicy

# Bottom-corner swipe → lightweight popup (AviumSystemUIEX)
PRODUCT_SYSTEM_EXT_PROPERTIES += \
    persist.avium.popup_gesture=1 \
    persist.avium.popup_view=1 \
    persist.avium.depthwallpaper=0 \
    persist.avium.clkscr.en=1 \
    persist.avium.clkscr.type=11 \
    persist.sys.aurora.thermal_profile=0 \
    ro.rising.feature.pop_up_view=true

# Launcher transition blur (FeatureSettings → persist.avium.launcherblur)
PRODUCT_PRODUCT_PROPERTIES += \
    ro.surface_flinger.supports_background_blur=1 \
    ro.sf.blurs_are_expensive=true

# Enable platform freeform support for LMOFreeform
PRODUCT_COPY_FILES += \
    frameworks/native/data/etc/android.software.freeform_window_management.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/android.software.freeform_window_management.xml

# Depth wallpaper: InfinityX Settings + WallpaperDepthUtils (see apply-aurora-infinity-depth.sh)
# PRODUCT_COPY_FILES += mask/wallpaper removed — user supplies subject via Settings
PRODUCT_COPY_FILES += \
    vendor/auroraos/avium/prebuilt/init.avium.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/init.avium.rc
