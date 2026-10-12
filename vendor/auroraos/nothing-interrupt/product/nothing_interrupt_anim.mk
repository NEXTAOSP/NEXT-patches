# AuroraOS: Nothing interruptible animations — alternate launcher module
# Built from packages/apps/AuroraNothingLauncher (does not modify Launcher3 sources).
PRODUCT_PACKAGES += aurora_nothing_Launcher3QuickStep
PRODUCT_PACKAGES := $(filter-out \
    Launcher3QuickStep Launcher3QuickStepGo Launcher3 Launcher3Go \
    ,$(PRODUCT_PACKAGES))
