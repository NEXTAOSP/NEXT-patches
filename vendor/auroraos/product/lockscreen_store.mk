# AuroraAOSP: AviumUI HTML lockscreen themes (github.com/AviumUI/AviumLockscreenStore)
# Installed to system_ext/media/lockscreen/*.zip for SystemUI WebView lockscreen runtime.
#
# Path is under vendor/auroraos (synced into SOURCE_DIR) — do NOT point at
# vendor/aviumui directly; a full aviumui tree under source/vendor pollutes Soong
# with aconfig_value_set-avium / lineage modules.

AVIUM_LOCKSCREEN_STORE_DIR := vendor/auroraos/product/lockscreen-themes

ifneq ($(wildcard $(AVIUM_LOCKSCREEN_STORE_DIR)/*.zip),)
$(foreach zip,$(wildcard $(AVIUM_LOCKSCREEN_STORE_DIR)/*.zip), \
    $(eval PRODUCT_COPY_FILES += $(zip):$(TARGET_COPY_OUT_SYSTEM_EXT)/media/lockscreen/$(notdir $(zip))))
else
$(warning AuroraAOSP: AviumLockscreenStore themes missing at $(AVIUM_LOCKSCREEN_STORE_DIR))
endif
