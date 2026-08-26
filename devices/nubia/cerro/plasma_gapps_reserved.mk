# PlasmaOS: extra empty space in dynamic partitions so recovery GApps
# (NikGapps / MindTheGapps) can install after flashing VANILLA.
# Voltage Virtual A/B uses MINIMAL reserved (~90MB system / ~1.1GB product),
# which is too small for typical GApps zips.
#
# Super is 12GB on cerro. These := overrides win over BoardConfigReservedSize.mk ?=.
# ext4 only — erofs images ignore RESERVED_SIZE.

BOARD_SYSTEMIMAGE_PARTITION_RESERVED_SIZE := 1073741824
BOARD_SYSTEM_EXTIMAGE_PARTITION_RESERVED_SIZE := 536870912
BOARD_PRODUCTIMAGE_PARTITION_RESERVED_SIZE := 2147483648
