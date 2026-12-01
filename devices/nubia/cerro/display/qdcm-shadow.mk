# Bw's qdcm_shadow v2.2 for the Z60 Ultra PLUS panel.
# Keep this entry before sm8650-common: the first copy rule for a destination wins.
CERRO_QDCM_SHADOW := true

ifeq ($(CERRO_QDCM_SHADOW),true)
cerro_qdcm_file := qdcm_calib_data_BF068_RM692H0_Full_Screen_PLUS_DSC_FHD_6P8Inch.json
PRODUCT_COPY_FILES += \
    device/nubia/cerro/display/$(cerro_qdcm_file):$(TARGET_COPY_OUT_VENDOR)/etc/display/$(cerro_qdcm_file)
endif
