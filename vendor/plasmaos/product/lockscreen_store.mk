# PlasmaAOSP: AviumUI HTML lockscreen themes (github.com/AviumUI/AviumLockscreenStore)
# Installed to system_ext/media/lockscreen/*.zip for SystemUI WebView lockscreen runtime.

AVIUM_LOCKSCREEN_STORE_DIR := vendor/aviumui/AviumLockscreenStore/lockscreen-product

ifneq ($(wildcard $(AVIUM_LOCKSCREEN_STORE_DIR)/*.zip),)
$(foreach zip,$(wildcard $(AVIUM_LOCKSCREEN_STORE_DIR)/*.zip), \
    $(eval PRODUCT_COPY_FILES += $(zip):$(TARGET_COPY_OUT_SYSTEM_EXT)/media/lockscreen/$(notdir $(zip))))
else
$(warning PlasmaAOSP: AviumLockscreenStore themes missing at $(AVIUM_LOCKSCREEN_STORE_DIR))
endif
