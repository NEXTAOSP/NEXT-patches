// AuroraOS: AviumUI music lockscreen extension for StatusBarKeyguardViewManager

    @Override
    public void onSwipeUpToDismiss() {
        mMusicLockscreenDismissed = true;
        showAviumMusicLockscreen(false);
    }

    @Override
    public void onSkipToNext() {
        if (mMediaController != null) {
            mMediaController.getTransportControls().skipToNext();
        }
    }

    @Override
    public void onSkipToPrevious() {
        if (mMediaController != null) {
            mMediaController.getTransportControls().skipToPrevious();
        }
    }

    @Override
    public void onPlayPauseToggle() {
        if (mMediaController == null) return;
        PlaybackState state = mMediaController.getPlaybackState();
        if (state != null && state.getState() == PlaybackState.STATE_PLAYING) {
            mMediaController.getTransportControls().pause();
        } else {
            mMediaController.getTransportControls().play();
        }
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener mActiveSessionsListener =
            controllers -> updateActiveMediaController();

    private void updateActiveMediaController() {
        var controllers = mMediaSessionManager.getActiveSessions(null);
        MediaController newController =
                (controllers != null && !controllers.isEmpty()) ? controllers.get(0) : null;

        if (newController != null && newController.equals(mMediaController)) {
            updateAviumMusicLockscreen();
            return;
        }

        if (mMediaController != null) {
            mMediaController.unregisterCallback(mMediaCallback);
        }

        mMediaController = newController;

        if (mMediaController != null) {
            mMediaController.registerCallback(mMediaCallback, mFaceRecognizingHandler);
            updateAviumMusicLockscreen();
        } else {
            showAviumMusicLockscreen(false);
        }
    }

    private void updateAviumMusicLockscreen() {
        if (mDelayedHideRunnable != null) {
            mFaceRecognizingHandler.removeCallbacks(mDelayedHideRunnable);
            mDelayedHideRunnable = null;
        }

        checkAviumSystemProperty();
        checkStayAwakeProperty();

        PlaybackState playbackState =
                (mMediaController != null) ? mMediaController.getPlaybackState() : null;
        boolean isPlaying = playbackState != null
                && playbackState.getState() == PlaybackState.STATE_PLAYING;

        final int statusBarState = mStatusBarStateController.getState();
        final boolean onKeyguard = (statusBarState == StatusBarState.KEYGUARD);

        boolean shouldShow = onKeyguard
                && !mMusicLockscreenDismissed
                && mIsAviumMusicLockscreenEnabled
                && isPlaying;

        if (shouldShow) {
            showAviumMusicLockscreen(true);
            mAviumMusicController.setMediaController(mMediaController);
            mAviumMusicController.updateMetadata(
                    mMediaController != null ? mMediaController.getMetadata() : null);
            mAviumMusicController.updatePlaybackState(playbackState);
        } else if (mIsAviumMusicLockscreenShowing) {
            if (!mIsAviumMusicLockscreenEnabled) {
                showAviumMusicLockscreen(false);
            } else {
                mDelayedHideRunnable = () -> showAviumMusicLockscreen(false);
                mFaceRecognizingHandler.postDelayed(mDelayedHideRunnable, 3000);
            }
        }
    }

    private void checkAviumSystemProperty() {
        String prop = SystemProperties.get("persist.avium.lockscreen.music", "0");
        mIsAviumMusicLockscreenEnabled = "1".equals(prop);
    }

    private void checkStayAwakeProperty() {
        mIsStayAwakeEnabled =
                SystemProperties.getBoolean("persist.avium.lockscreen.music.unlock", false);
    }

    private void showAviumMusicLockscreen(boolean show) {
        if (mIsAviumMusicLockscreenShowing == show) {
            return;
        }

        ViewGroup rootView = mNotificationShadeWindowController.getWindowRootView();
        if (rootView == null) {
            Log.w(TAG, "showAviumMusicLockscreen: getWindowRootView() returned null");
            return;
        }

        if (show) {
            mIsAviumMusicLockscreenShowing = true;
            View aviumView = mAviumMusicController.getView();
            if (aviumView.getParent() != null) {
                ((ViewGroup) aviumView.getParent()).removeView(aviumView);
            }
            rootView.addView(aviumView);
            mAviumMusicController.onShown();
            if (mIsStayAwakeEnabled && !mStayAwakeWakeLock.isHeld()) {
                mStayAwakeWakeLock.acquire();
            }
        } else {
            mIsAviumMusicLockscreenShowing = false;
            if (mStayAwakeWakeLock.isHeld()) {
                mStayAwakeWakeLock.release();
            }
            mAviumMusicController.animateDismissAndHide();
        }
    }
