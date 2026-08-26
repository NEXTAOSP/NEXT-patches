#
# PlasmaAOSP boot animation presets (Evolution-X style selector)
#

TARGET_INCLUDE_BOOT_ANIMATIONS ?= true

ifeq ($(TARGET_INCLUDE_BOOT_ANIMATIONS),true)
PRODUCT_PRODUCT_PROPERTIES += \
    ro.boot.custom_bootanim=true

PRODUCT_COPY_FILES += \
    vendor/plasmaos/bootanimation/etc/bootanimation_styles.conf:$(TARGET_COPY_OUT_PRODUCT)/etc/bootanimation_styles.conf

# Ship every zip present under vendor/plasmaos/bootanimation/prebuilts/
BOOTANIM_PREBUILT_DIR := vendor/plasmaos/bootanimation/prebuilts
$(foreach f,$(wildcard $(BOOTANIM_PREBUILT_DIR)/*.zip), \
    $(eval PRODUCT_COPY_FILES += $(f):$(TARGET_COPY_OUT_PRODUCT)/media/$(notdir $(f))))

PRODUCT_COPY_FILES += \
    vendor/plasmaos/bootanimation/bin/plasma-bootanim.sh:$(TARGET_COPY_OUT_PRODUCT)/bin/plasma-bootanim

PRODUCT_COPY_FILES += \
    vendor/plasmaos/bootanimation/etc/init/init.plasma-bootanim.rc:$(TARGET_COPY_OUT_PRODUCT)/etc/init/init.plasma-bootanim.rc
else
PRODUCT_PRODUCT_PROPERTIES += \
    ro.boot.custom_bootanim=false
endif
