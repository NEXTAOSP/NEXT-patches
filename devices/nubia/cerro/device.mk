#
# SPDX-FileCopyrightText: The LineageOS Project
# SPDX-License-Identifier: Apache-2.0
#

include device/nubia/cerro/display/qdcm-shadow.mk

# Inherit from nubia sm8650-common
$(call inherit-product, device/nubia/sm8650-common/common.mk)

DEVICE_PATH := device/nubia/cerro

# Audio
PRODUCT_COPY_FILES += \
    $(DEVICE_PATH)/audio/mixer_paths_pineapple_mtp.xml:$(TARGET_COPY_OUT_VENDOR)/etc/audio/sku_pineapple/mixer_paths_pineapple_mtp.xml

# Soong
PRODUCT_SOONG_NAMESPACES += \
    $(DEVICE_PATH)

# Overlays
PRODUCT_PACKAGES += \
    SettingsProviderResCerro \
    SystemUIResCerro

# Inherit from proprietary targets
$(call inherit-product, vendor/nubia/cerro/cerro-vendor.mk)

# AuroraOS: CERRO_CAMERA_BOOTSTRAP
PRODUCT_COPY_FILES += \
    $(DEVICE_PATH)/rootdir/bin/init.cerro.camera.sh:$(TARGET_COPY_OUT_VENDOR)/bin/init.cerro.camera.sh \
    $(DEVICE_PATH)/rootdir/etc/init.cerro.camera.rc:$(TARGET_COPY_OUT_VENDOR)/etc/init/init.cerro.camera.rc

# AuroraOS KernelSU system grant (no kernel embed; late-load via init root)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/aurora_ksu_grant/aurora_ksu_grant.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_ksu_grant.rc \
    $(LOCAL_PATH)/aurora_ksu_grant/aurora_ksu_grant.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_ksu_grant.sh

# AuroraOS: KernelSU late-load loading chrome + app lockdown
PRODUCT_PACKAGES += AuroraKsuLoading
