#
# PlasmaAOSP on VoltageOS 17 (cp2a) — cerro product
# Lunch: voltage_cerro-cp2a-user
#

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit_only.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/full_base_telephony.mk)

$(call inherit-product, device/nubia/cerro/device.mk)

$(call inherit-product, vendor/voltage/config/common_full_phone.mk)

# AuroraAOSP display branding (after Voltage common)
$(call inherit-product, $(LOCAL_PATH)/plasma_branding.mk)

TARGET_SCREEN_HEIGHT := 2480
TARGET_SCREEN_WIDTH := 1116

PRODUCT_BRAND := nubia
PRODUCT_DEVICE := cerro
PRODUCT_MANUFACTURER := nubia
PRODUCT_MODEL := NX721J
PRODUCT_NAME := voltage_cerro
PRODUCT_SYSTEM_DEVICE := PQ83A01
PRODUCT_SYSTEM_NAME := PQ83A01-UN

PRODUCT_GMS_CLIENTID_BASE := android-zte

PRODUCT_BUILD_PROP_OVERRIDES += \
    BuildDesc="PQ83A01-UN PQ83A01 15 AQ3A.240812.002 20250916.013811 release-keys" \
    BuildFingerprint=nubia/PQ83A01-UN/PQ83A01:15/AQ3A.240812.002/20250916.013811:user/release-keys \
    DeviceName=$(PRODUCT_SYSTEM_DEVICE) \
    DeviceProduct=$(PRODUCT_SYSTEM_NAME)

PRODUCT_PACKAGES += \
    PowerLayers

PRODUCT_PROPERTY_OVERRIDES += \
    persist.sys.adb.root_ok=1

# PlasmaOS privexec (shell authorizer + optional InstallerX)
PRODUCT_PACKAGES += \
    PlasmaPrivexec

PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/plasma_privexec/plasma_privexec.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/plasma_privexec.rc \
    $(LOCAL_PATH)/plasma_privexec/plasma_privexec.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/plasma_privexec.sh \
    $(LOCAL_PATH)/plasma_privexec/plasma_privexec_allow.txt:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/plasma_privexec_allow.txt

PRODUCT_PACKAGES += \
    # InstallerXRevived  # disabled until not-system-installer APK

# AuroraOS KernelSU system grant (no CVE; init-domain late-load)
PRODUCT_COPY_FILES += \
    $(LOCAL_PATH)/aurora_ksu_grant/aurora_ksu_grant.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_ksu_grant.rc \
    $(LOCAL_PATH)/aurora_ksu_grant/aurora_ksu_grant.sh:$(TARGET_COPY_OUT_SYSTEM_EXT)/bin/aurora_ksu_grant.sh

# AuroraOS: KernelSU late-load loading chrome + app lockdown
PRODUCT_PACKAGES += AuroraKsuLoading
