# Visible ROM name AuroraAOSP. Internal paths stay vendor/plasmaos / PLASMA_*.
# Keep PRODUCT_BRAND/MODEL spoof policy in voltage_cerro.mk.

PLASMA_AOSP_VERSION ?= 1.0
AURORA_AOSP_VERSION ?= $(PLASMA_AOSP_VERSION)

# Display names for Voltage version.mk (do not also emit ro.voltage.* here —
# vendor/voltage/config/version.mk already writes those via
# PRODUCT_SYSTEM_DEFAULT_PROPERTIES; duplicates fail post_process_props).
VOLTAGE_BUILD_TYPE ?= UNOFFICIAL
VOLTAGE_DISPLAY_VERSION := AuroraAOSP-$(AURORA_AOSP_VERSION)-$(VOLTAGE_BUILD_TYPE)
VOLTAGE_MOD_VERSION := $(TARGET_PRODUCT)-AuroraAOSP-$(AURORA_AOSP_VERSION)
VOLTAGE_FINGERPRINT := AuroraAOSP/$(VOLTAGE_MOD_VERSION)/cerro

PRODUCT_SYSTEM_PROPERTIES += \
    ro.plasmaaosp.version=$(AURORA_AOSP_VERSION) \
    ro.plasmaaosp.build=$(VOLTAGE_DISPLAY_VERSION) \
    ro.auroraaosp.version=$(AURORA_AOSP_VERSION) \
    ro.auroraaosp.build=$(VOLTAGE_DISPLAY_VERSION)

PRODUCT_PROPERTY_OVERRIDES += \
    ro.plasmaaosp.device=$(PRODUCT_DEVICE) \
    ro.auroraaosp.device=$(PRODUCT_DEVICE) \
    ro.plasma.build.status=社区版 \
    ro.aurora.build.status=社区版

# ThemeEngine sepolicy + Avium/Plus packages. voltage_cerro inherits this
# file, not aurora_branding.mk — missing inherit drops FeatureSettings etc.
$(call inherit-product-if-exists, vendor/auroraos/product/auroraos.mk)
$(call inherit-product-if-exists, vendor/plasmaos/product/avium.mk)
$(call inherit-product-if-exists, vendor/auroraos/product/alphadroid.mk)
