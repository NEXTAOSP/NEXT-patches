# ROM hide hook exclusion list (see bionic custom_rom_hide.cpp)
PRODUCT_COPY_FILES += \
    vendor/auroraos/bionic/rom_hide_exclude.list:$(TARGET_COPY_OUT_VENDOR)/etc/rom_hide_exclude.list

# Host ADB public key.
# PRODUCT_ADB_KEYS is cleared on user (build/make/core/product_config.mk). Copy the
# file ourselves so /adb_keys -> /product/etc/security/adb_keys is not a dangling symlink.
PRODUCT_COPY_FILES += \
    vendor/auroraos/product/adb_keys:$(TARGET_COPY_OUT_PRODUCT)/etc/security/adb_keys \
    vendor/auroraos/product/aurora_adb.rc:$(TARGET_COPY_OUT_SYSTEM_EXT)/etc/init/aurora_adb.rc

# Keep PRODUCT_ADB_KEYS for userdebug/eng; harmless if purged on user.
PRODUCT_ADB_KEYS := vendor/auroraos/product/adb_keys

# Default USB debugging on boot; authorized via product adb_keys (no RSA prompt for this host).
PRODUCT_PRODUCT_PROPERTIES += \
    persist.sys.usb.config=adb \
    persist.service.adb.enable=1

# Xiaomi captive portal / network validation probes (via NetworkStack RRO).
PRODUCT_PACKAGES += \
    AuroraOsNetworkStackOverlay

# Recovery TAP helper. Built only into recovery.img when interconnect is staged.
ifneq ($(wildcard vendor/aurora-interconnect/zerotier/system-network/Android.bp),)
PRODUCT_PACKAGES += aurora_zerotier_recovery
endif

$(call inherit-product-if-exists, vendor/auroraos/bootanimation/bootanimation.mk)
