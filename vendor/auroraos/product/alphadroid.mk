# AuroraAOSP — AlphaDroid personalization packages
# Applied by scripts/apply-aurora-alphadroid.sh

PRODUCT_PACKAGES += \
    AlphaVisuals \
    AlphaThemePicker \
    AxWallpaperEffects \
    AxQuickLook \
    LineagePreferenceLib

# ThemeEngine binder: map theme_engine → theme_service (see sepolicy/)
SYSTEM_EXT_PRIVATE_SEPOLICY_DIRS += \
    vendor/auroraos/alphadroid/sepolicy

# Theme / icon / font / clock overlays (Alpha vendor_addons)
$(call inherit-product-if-exists, vendor/addons/config.mk)
