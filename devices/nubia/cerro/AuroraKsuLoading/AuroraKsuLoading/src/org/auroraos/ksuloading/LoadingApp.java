package org.auroraos.ksuloading;

import android.app.Application;

public class LoadingApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        LoadingController.get(this).start();
    }
}
