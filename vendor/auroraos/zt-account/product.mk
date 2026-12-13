# SPDX-License-Identifier: Apache-2.0

# The app reuses the Aurora Interconnect SELinux domain and system ZeroTier
# service. Only include it on products that stage those pieces.
ifneq ($(wildcard vendor/aurora-interconnect/zerotier/retention-hal/Android.bp),)
PRODUCT_PACKAGES += \
    AuroraZTAccount
endif
