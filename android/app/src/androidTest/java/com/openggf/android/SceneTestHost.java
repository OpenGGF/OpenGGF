package com.openggf.android;

import android.app.Application;
import com.openggf.platform.PlatformHost;

/** Exercise the actual APK host policy without opening an activity, window or gamepad. */
public final class SceneTestHost {
    private SceneTestHost() { }
    public static PlatformHost create(Application application) {
        return new AndroidHost(null, application);
    }
}
