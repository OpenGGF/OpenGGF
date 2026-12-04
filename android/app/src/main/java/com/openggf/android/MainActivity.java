package com.openggf.android;

import android.app.Activity;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.openggf.platform.HostWindow;

public final class MainActivity extends Activity implements SurfaceHolder.Callback, DisplayManager.DisplayListener {
    private static final int PICK_FILES = 1;
    private static final int PICK_FOLDER = 2;

    private AndroidSession session;
    private GameView game;
    private Surface surface;
    private int width;
    private int height;
    private boolean crashed;
    private HostWindow.Insets insets = HostWindow.Insets.NONE;

    void touchPulse() {
        game.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        session = AndroidSession.get(getApplication());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        game = new GameView(this, session);
        game.getHolder().addCallback(this);
        game.setOnApplyWindowInsetsListener((view, value) -> {
            var area = value.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.systemGestures());
            int radiusLeft = cornerRadius(value, android.view.RoundedCorner.POSITION_TOP_LEFT,
                    android.view.RoundedCorner.POSITION_BOTTOM_LEFT);
            int radiusRight = cornerRadius(value, android.view.RoundedCorner.POSITION_TOP_RIGHT,
                    android.view.RoundedCorner.POSITION_BOTTOM_RIGHT);
            insets = new HostWindow.Insets(Math.max(area.left, radiusLeft), area.top,
                    Math.max(area.right, radiusRight), area.bottom);
            publish();
            return value;
        });
        setContentView(game);
        getSystemService(DisplayManager.class).registerDisplayListener(this, session.ui);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                () -> {
                    if (crashed) closeFaultedSession();
                    else session.events.add(HostWindow.Events::backRequested);
                });
        session.attach(this);
    }

    private static int cornerRadius(WindowInsets insets, int first, int second) {
        var a = insets.getRoundedCorner(first);
        var b = insets.getRoundedCorner(second);
        return Math.max(a == null ? 0 : a.getRadius(), b == null ? 0 : b.getRadius());
    }

    @Override protected void onResume() {
        super.onResume();
        immersive();
        session.events.add(events -> events.lifecycle(HostWindow.Lifecycle.RESUME));
    }

    @Override protected void onPause() {
        session.events.add(events -> {
            session.gamepads.clear();
            events.lifecycle(HostWindow.Lifecycle.PAUSE);
        });
        super.onPause();
    }

    @Override protected void onDestroy() {
        getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        session.detach(this);
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (session == null) return;
        if (focused && !game.editing()) immersive();
        session.events.add(events -> {
            if (!focused) session.gamepads.clear();
            events.focused(focused);
        });
    }

    private void immersive() {
        var controller = getWindow().getInsetsController();
        if (controller == null) return;
        controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        controller.hide(WindowInsets.Type.systemBars());
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {}
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        surface = holder.getSurface();
        this.width = width;
        this.height = height;
        publish();
        applyFrameRate(session.requestedRate());
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        Surface previous = surface;
        surface = null;
        if (previous != null) session.withdraw(previous);
    }

    private void publish() {
        if (surface != null && width > 0 && height > 0) {
            var display = getDisplay();
            var metrics = getResources().getDisplayMetrics();
            double dpi = Math.sqrt((double) metrics.xdpi * metrics.ydpi);
            if (!Double.isFinite(dpi) || dpi <= 0) dpi = metrics.densityDpi;
            session.publish(new AndroidSession.Drawable(surface, new HostWindow.Size(width, height),
                    insets, display == null ? 0 : display.getRefreshRate(), dpi / 25.4));
        }
    }

    void applyFrameRate(double hz) {
        if (surface == null || !surface.isValid() || hz <= 0) return;
        surface.setFrameRate((float) hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS);
    }

    @Override public void onDisplayAdded(int id) {}
    @Override public void onDisplayRemoved(int id) {}
    @Override public void onDisplayChanged(int id) {
        if (getDisplay() != null && getDisplay().getDisplayId() == id) publish();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (!crashed && game != null && game.dispatchEngineKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)
                && event.getAction() == MotionEvent.ACTION_MOVE && event.getDevice() != null) {
            Runnable sample = session.gamepads.sample(event);
            session.events.add(events -> sample.run());
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @SuppressWarnings("deprecation") // Activity owns delivery across recreation while the picker is open.
    void pickRoms(boolean folder) {
        var intent = new Intent(folder ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
        if (!folder) {
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        try {
            startActivityForResult(intent, folder ? PICK_FOLDER : PICK_FILES);
        } catch (android.content.ActivityNotFoundException unavailable) {
            Toast.makeText(this, "The system file picker is unavailable.", Toast.LENGTH_LONG).show();
            session.host.pickerFinished(java.util.List.of());
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILES && request != PICK_FOLDER) return;
        if (result != RESULT_OK || data == null) {
            session.host.pickerFinished(java.util.List.of());
            return;
        }
        var application = getApplication();
        AndroidSession owner = session;
        new Thread(() -> {
            var copies = RomImport.copy(application, data, request == PICK_FOLDER);
            owner.host.pickerFinished(copies.files());
            if (copies.failed() != 0) owner.withActivity(activity -> Toast.makeText(activity,
                    "Could not copy " + copies.failed() + " selected file(s).", Toast.LENGTH_LONG).show());
        }, "OpenGGF ROM import").start();
    }

    void editText(boolean editing) { game.editText(editing); }
    void resetComposition() { game.resetComposition(); }
    void caret(float x, float y, float height) { game.caret(x, y, height); }

    void showCrash(String message) {
        crashed = true;
        var label = new TextView(this);
        label.setText("OpenGGF stopped\n\n" + message);
        label.setTextSize(18);
        label.setPadding(48, 48, 48, 48);
        label.setTextIsSelectable(true);
        var scroll = new ScrollView(this);
        var panel = new android.widget.LinearLayout(this);
        panel.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.addView(label);
        var close = new android.widget.Button(this);
        close.setText("Close OpenGGF");
        close.setOnClickListener(view -> closeFaultedSession());
        panel.addView(close);
        scroll.addView(panel);
        setContentView(scroll);
    }

    private void closeFaultedSession() {
        finishAndRemoveTask();
        // GL handles and process-wide engine state cannot be reused after a fatal fault.
        android.os.Process.killProcess(android.os.Process.myPid());
    }

}
