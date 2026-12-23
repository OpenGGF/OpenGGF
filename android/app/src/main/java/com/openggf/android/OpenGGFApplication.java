package com.openggf.android;

import android.app.Application;
import android.content.Context;

import com.openggf.version.AppVersion;

/** Use the APK version in every process before the engine caches its build identity. */
public final class OpenGGFApplication extends Application {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        System.setProperty(AppVersion.RELEASE_NAME_PROPERTY, BuildConfig.VERSION_NAME);
    }
}
