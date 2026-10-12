# PlasmaAOSP: AxionOS PC Mode (桌面模式 / HDMI 类桌面体验)

PRODUCT_PACKAGES += \
    AxPcMode \
    privapp-permissions-axpcmode

PRODUCT_SOONG_NAMESPACES += \
    packages/apps/AxPcMode

# Enable AOSP desktop windowing support (external display / freeform desks).
# Phone-internal host desks stay off unless config_canInternalDisplayHostDesktops is set.
PRODUCT_PACKAGE_OVERLAYS += \
    vendor/plasmaos/overlays/axpcmode-framework
