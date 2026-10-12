#
# AuroraAOSP boot animation presets (Evolution-X style selector)
#

TARGET_INCLUDE_BOOT_ANIMATIONS ?= true

ifeq ($(TARGET_INCLUDE_BOOT_ANIMATIONS),true)
PRODUCT_PRODUCT_PROPERTIES += \
    ro.boot.custom_bootanim=true

PRODUCT_COPY_FILES += \
    vendor/auroraos/bootanimation/etc/bootanimation_styles.conf:$(TARGET_COPY_OUT_PRODUCT)/etc/bootanimation_styles.conf

# Ship style zips under prebuilts/. Skip bootanimation.zip — Voltage Soong already
# installs product/media/bootanimation.zip (duplicate PRODUCT_COPY_FILES makes kati fail).
BOOTANIM_PREBUILT_DIR := vendor/auroraos/bootanimation/prebuilts
$(foreach f,$(wildcard $(BOOTANIM_PREBUILT_DIR)/*.zip), \
    $(if $(filter bootanimation.zip,$(notdir $(f))),, \
        $(eval PRODUCT_COPY_FILES += $(f):$(TARGET_COPY_OUT_PRODUCT)/media/$(notdir $(f)))))

PRODUCT_COPY_FILES += \
    vendor/auroraos/bootanimation/bin/aurora-bootanim.sh:$(TARGET_COPY_OUT_PRODUCT)/bin/plasma-bootanim

PRODUCT_COPY_FILES += \
    vendor/auroraos/bootanimation/etc/init/init.plasma-bootanim.rc:$(TARGET_COPY_OUT_PRODUCT)/etc/init/init.plasma-bootanim.rc
else
PRODUCT_PRODUCT_PROPERTIES += \
    ro.boot.custom_bootanim=false
endif
