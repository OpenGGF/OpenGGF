package com.openggf.android;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** One main-thread route listener for the game's and preview's shared focus. */
final class AndroidAudioRoutes extends AudioDeviceCallback implements AutoCloseable {
    private final Context context;
    private final AudioManager manager;
    private final AndroidAudioFocus focus;
    private final Set<Integer> atDisconnect = new HashSet<>();
    private boolean closed;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (closed || !AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) return;
            focus.noisyRoute();
            // Registration also reports existing outputs. Ignore them and any queued old additions.
            atDisconnect.clear();
            for (var device : manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) atDisconnect.add(device.getId());
        }
    };

    AndroidAudioRoutes(Context context, Handler handler, AndroidAudioFocus focus) {
        this.context = context;
        this.focus = focus;
        manager = context.getSystemService(AudioManager.class);
        var filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(receiver, filter);
        }
        manager.registerAudioDeviceCallback(this, handler);
    }

    @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
        for (var device : removed) atDisconnect.remove(device.getId());
    }

    @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
        var recover = focus.recovery();
        if (closed || recover == null) return;
        for (var device : added) {
            if (atDisconnect.contains(device.getId()) || !headphones(device)) continue;
            // Before API 33 the system only exposes the connected outputs while a track is paused.
            if (Build.VERSION.SDK_INT >= 33) {
                var routed = manager.getAudioDevicesForAttributes(AudioTrackDevice.ATTRIBUTES);
                if (!routed.stream().allMatch(AndroidAudioRoutes::headphones)
                        || routed.stream().noneMatch(output -> output.getId() == device.getId())) continue;
            } else if (Arrays.stream(manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                    .noneMatch(output -> output.getId() == device.getId())) continue;
            recover.run();
            return;
        }
    }

    private static boolean headphones(AudioDeviceInfo device) {
        return device.isSink() && switch (device.getType()) {
            case AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID -> true;
            default -> false;
        };
    }

    @Override public void close() {
        closed = true;
        manager.unregisterAudioDeviceCallback(this);
        context.unregisterReceiver(receiver);
    }
}
