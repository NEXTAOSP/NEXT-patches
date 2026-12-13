# AuroraAOSP visible branding for Voltage cerro.
# Keep PRODUCT_BRAND/MODEL spoof policy in voltage_cerro.mk; this only sets display names.

AURORA_AOSP_VERSION ?= 1.0
VOLTAGE_BUILD_TYPE ?= OFFICIAL

# About / OTA-style display (Voltage version.mk reads these if set after inherit)
VOLTAGE_DISPLAY_VERSION := AuroraAOSP-$(AURORA_AOSP_VERSION)-$(VOLTAGE_BUILD_TYPE)
VOLTAGE_MOD_VERSION := $(TARGET_PRODUCT)-AuroraAOSP-$(AURORA_AOSP_VERSION)

PRODUCT_SYSTEM_PROPERTIES += \
    ro.auroraaosp.version=$(AURORA_AOSP_VERSION) \
    ro.auroraaosp.build=$(VOLTAGE_DISPLAY_VERSION)

PRODUCT_PROPERTY_OVERRIDES += \
    ro.auroraaosp.device=$(PRODUCT_DEVICE) \
    ro.aurora.build.status=官方

# ADB keys + default persist.sys.usb.config=adb (user builds purge PRODUCT_ADB_KEYS)
$(call inherit-product-if-exists, vendor/auroraos/product/auroraos.mk)
$(call inherit-product-if-exists, vendor/auroraos/product/avium.mk)

# AuroraOS: AlphaDroid personalizations
$(call inherit-product-if-exists, vendor/auroraos/product/alphadroid.mk)
