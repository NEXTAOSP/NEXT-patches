    // PlasmaOS: Avium bottom-corner swipe → AviumSystemUIEX popup launcher
    private static final String TAG_GESTURE = "AviumGesture";
    private static float GESTURE_AREA_HEIGHT_DP = 20.0f;
    private static float GESTURE_AREA_WIDTH_DP = 30.0f;
    private static final boolean AVIUM_DEBUG = false;
    private static final float TRIGGER_MIN_DISTANCE_DP = 30.0f;
    private static final float TRIGGER_MAX_ANGLE_RAD = (float) Math.toRadians(80.0);
    private boolean mIsTrackingSystemGesture = false;
    private boolean mIsTrackingSideGesture = false;
    private boolean mGestureTriggered = false;
    private final PointF mGestureStartPoint = new PointF();
    private int mDisplayWidth, mDisplayHeight;
    private float mMinGestureDistancePx;
    private float mGestureAreaHeightPx;
    private float mGestureAreaWidthPx;
