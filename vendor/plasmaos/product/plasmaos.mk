# ROM hide hook exclusion list (see bionic custom_rom_hide.cpp)
PRODUCT_COPY_FILES += \
    vendor/plasmaos/bionic/rom_hide_exclude.list:$(TARGET_COPY_OUT_VENDOR)/etc/rom_hide_exclude.list

# Host ADB public key -> /product/etc/security/adb_keys (authorized without RSA prompt)
PRODUCT_ADB_KEYS := vendor/plasmaos/product/adb_keys

# Default USB debugging on boot (userdebug); authorized via PRODUCT_ADB_KEYS above.
PRODUCT_PRODUCT_PROPERTIES += \
    persist.sys.usb.config=adb \
    persist.service.adb.enable=1

# ColorOS-like: force OnBackInvoked / predictive back animation for all apps.
PRODUCT_PRODUCT_PROPERTIES += \
    persist.wm.debug.predictive_back_always_enforce=1 \
    persist.wm.debug.predictive_back=1 \
    persist.wm.debug.predictive_back_anim=1

# Xiaomi captive portal / network validation probes (via NetworkStack RRO).
PRODUCT_PACKAGES += \
    PlasmaOsNetworkStackOverlay

$(call inherit-product-if-exists, vendor/plasmaos/bootanimation/bootanimation.mk)
