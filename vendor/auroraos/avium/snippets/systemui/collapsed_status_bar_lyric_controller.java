    private class LyricController extends LyricViewController {
        private View mLeftSide;
        private View mCenteredArea;

        public LyricController(Context context, View statusBar) {
            super(context, statusBar);
            mLeftSide = statusBar.findViewById(R.id.status_bar_start_side_except_heads_up);
            mCenteredArea = statusBar.findViewById(R.id.centered_area);
        }

        public void showLyricView(boolean animate) {
            StatusBarVisibilityModel visibilityModel = mLastModifiedVisibility;
            boolean disableNotifications = !visibilityModel.getShowNotificationIcons();
            boolean hasOngoingActivity = mOngoingCallController.hasOngoingCall();
            if (!disableNotifications && !hasOngoingActivity && isLyricStarted()) {
                animateHide(mLeftSide, animate);
                animateHide(mCenteredArea, animate);
                animateShow(getView(), animate);
            }
        }

        public void hideLyricView(boolean animate) {
            animateHide(getView(), animate);
            animateShow(mLeftSide, animate);
            animateShow(mCenteredArea, animate);
        }
    }
