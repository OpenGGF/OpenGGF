package com.openggf.android;

import android.app.Activity;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.openggf.platform.HostWindow;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

public final class MainActivity extends Activity implements SurfaceHolder.Callback, DisplayManager.DisplayListener {
    private static final int PICK_FILES = 1;
    private static final int PICK_FOLDER = 2;
    private static final int PICK_MOD = 3;

    private AndroidSession session;
    private GameView game;
    private Surface surface;
    private int width;
    private int height;
    private boolean crashed;
    private HostWindow.Insets insets = HostWindow.Insets.NONE;
    private ProgressBar decodeSpinner;
    private TextView loadingLabel;
    // Keep startup static so UI animation doesn't compete with engine construction.
    private final Runnable decodeWatch = new Runnable() {
        @Override public void run() {
            if (decodeSpinner == null) return;
            boolean loading = session.loading();
            loadingLabel.setVisibility(loading ? View.VISIBLE : View.GONE);
            decodeSpinner.setVisibility(!loading && DecodeActivity.showSpinner() ? View.VISIBLE : View.GONE);
            decodeSpinner.postDelayed(this, 200);
        }
    };

    void touchPulse() {
        game.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        session = AndroidSession.attach(getApplication(), this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        var attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(attributes);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        game = new GameView(this, session);
        game.getHolder().addCallback(this);
        game.setOnApplyWindowInsetsListener((view, value) -> {
            insets = safeArea(value);
            publish();
            return value;
        });
        var root = new FrameLayout(this);
        root.addView(game, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        decodeSpinner = new ProgressBar(this, null, android.R.attr.progressBarStyleLarge);
        decodeSpinner.setIndeterminate(true);
        decodeSpinner.setClickable(false);
        decodeSpinner.setFocusable(false);
        decodeSpinner.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        decodeSpinner.setVisibility(View.GONE);
        root.addView(decodeSpinner, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
        loadingLabel = new TextView(this);
        loadingLabel.setText("OpenGGF …");
        loadingLabel.setTextSize(22);
        loadingLabel.setTextColor(android.graphics.Color.WHITE);
        loadingLabel.setVisibility(session.loading() ? View.VISIBLE : View.GONE);
        root.addView(loadingLabel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, android.view.Gravity.CENTER));
        setContentView(root);
        getSystemService(DisplayManager.class).registerDisplayListener(this, session.ui);
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::requestBack);
        }
    }

    @android.annotation.SuppressLint("GestureBackNavigation") // API 33+ registers the platform callback.
    @Override public void onBackPressed() {
        if (Build.VERSION.SDK_INT < 33) requestBack();
    }

    private void requestBack() {
        if (crashed) finish();
        else session.postEvent(HostWindow.Events::backRequested);
    }

    @SuppressWarnings("deprecation") // Android 10 supplies gesture and cutout insets separately.
    private static HostWindow.Insets safeArea(WindowInsets value) {
        var cutout = android.graphics.Insets.NONE;
        var gestures = value.getSystemGestureInsets();
        if (Build.VERSION.SDK_INT >= 30) {
            cutout = value.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout());
            gestures = value.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures());
        } else if (value.getDisplayCutout() != null) {
            var camera = value.getDisplayCutout();
            cutout = android.graphics.Insets.of(camera.getSafeInsetLeft(), camera.getSafeInsetTop(),
                    camera.getSafeInsetRight(), camera.getSafeInsetBottom());
        }
        var area = android.graphics.Insets.max(gestures, cutout);
        int left = 0, right = 0;
        if (Build.VERSION.SDK_INT >= 31) {
            left = cornerRadius(value, android.view.RoundedCorner.POSITION_TOP_LEFT,
                    android.view.RoundedCorner.POSITION_BOTTOM_LEFT);
            right = cornerRadius(value, android.view.RoundedCorner.POSITION_TOP_RIGHT,
                    android.view.RoundedCorner.POSITION_BOTTOM_RIGHT);
        }
        // A rectangle inset to the 45-degree point of the largest rounded corner
        // stays visible, without sacrificing a whole corner radius down either side.
        int corner = (int) Math.ceil(Math.max(left, right) * (1 - Math.sqrt(0.5)));
        var display = new HostWindow.DisplayEdges(Math.max(cutout.left, corner), Math.max(cutout.top, corner),
                Math.max(cutout.right, corner), Math.max(cutout.bottom, corner));
        return new HostWindow.Insets(Math.max(area.left, left), area.top,
                Math.max(area.right, right), area.bottom, display);
    }

    @android.annotation.TargetApi(31)
    private static int cornerRadius(WindowInsets insets, int first, int second) {
        var a = insets.getRoundedCorner(first);
        var b = insets.getRoundedCorner(second);
        return Math.max(a == null ? 0 : a.getRadius(), b == null ? 0 : b.getRadius());
    }

    @Override protected void onResume() {
        super.onResume();
        if (crashed) return;
        immersive();
        session.gamepads.refresh();
        session.host.speedSetup().permissionReturned();
        publish();
        var focus = session.host.audioFocus;
        var pending = focus.recovery();
        session.postEvent(events -> {
            focus.resume(pending);
            events.lifecycle(HostWindow.Lifecycle.RESUME);
        });
        if (decodeSpinner != null) decodeSpinner.post(decodeWatch);
    }

    @Override protected void onPause() {
        if (decodeSpinner != null) {
            decodeSpinner.removeCallbacks(decodeWatch);
            loadingLabel.setVisibility(View.GONE);
            decodeSpinner.setVisibility(View.GONE);
        }
        session.postEvent(events -> {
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
        if (session == null || crashed) return;
        if (focused && !game.editing()) immersive();
        session.postEvent(events -> {
            if (!focused) session.gamepads.clear();
            events.focused(focused);
        });
    }

    @SuppressWarnings("deprecation") // Legacy immersive flags are the Android 10 API.
    private void immersive() {
        if (Build.VERSION.SDK_INT < 30) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            return;
        }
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
            var display = currentDisplay();
            var metrics = getResources().getDisplayMetrics();
            double dpi = Math.sqrt((double) metrics.xdpi * metrics.ydpi);
            if (!Double.isFinite(dpi) || dpi <= 0) dpi = metrics.densityDpi;
            session.publish(this, new AndroidSession.Drawable(surface, new HostWindow.Size(width, height),
                    insets, display == null ? 0 : display.getRefreshRate(), dpi / 25.4));
        }
    }

    void applyFrameRate(double hz) {
        if (surface == null || !surface.isValid() || hz <= 0) return;
        if (Build.VERSION.SDK_INT >= 31) {
            surface.setFrameRate((float) hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS);
        } else if (Build.VERSION.SDK_INT == 30) {
            surface.setFrameRate((float) hz, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
        } else {
            var attributes = getWindow().getAttributes();
            if (attributes.preferredRefreshRate != (float) hz) {
                attributes.preferredRefreshRate = (float) hz;
                getWindow().setAttributes(attributes);
            }
        }
    }

    @SuppressWarnings("deprecation") // Activity.getDisplay was added in Android 11.
    private Display currentDisplay() {
        return Build.VERSION.SDK_INT >= 30 ? getDisplay() : getWindowManager().getDefaultDisplay();
    }

    @Override public void onDisplayAdded(int id) {}
    @Override public void onDisplayRemoved(int id) {}
    @Override public void onDisplayChanged(int id) {
        var display = currentDisplay();
        if (display != null && display.getDisplayId() == id) publish();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (!crashed && game != null && game.dispatchEngineKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (!crashed && event.isFromSource(InputDevice.SOURCE_JOYSTICK)
                && event.getActionMasked() == MotionEvent.ACTION_MOVE) {
            Runnable sample = session.gamepads.sample(event);
            if (sample != null) {
                session.postEvent(events -> sample.run());
                return true;
            }
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @SuppressWarnings("deprecation") // Activity owns delivery across recreation while the picker is open.
    void pickRoms(boolean folder) {
        try {
            if (folder) {
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK_FOLDER);
            } else {
                try {
                    startActivityForResult(filePicker(Intent.ACTION_OPEN_DOCUMENT), PICK_FILES);
                } catch (android.content.ActivityNotFoundException unavailable) {
                    startActivityForResult(filePicker(Intent.ACTION_GET_CONTENT), PICK_FILES);
                }
            }
        } catch (RuntimeException unavailable) {
            session.host.pickerFinished(Collections.emptyList());
            Log.w("OpenGGF", "Could not open the system file picker", unavailable);
            Toast.makeText(this, "The system file picker is unavailable.", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    void pickMod() {
        if (!session.host.acceptsExternalPackages()) {
            session.host.pickerFinished(Collections.emptyList());
            return;
        }
        try {
            startActivityForResult(filePicker(Intent.ACTION_OPEN_DOCUMENT)
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false), PICK_MOD);
        } catch (android.content.ActivityNotFoundException unavailable) {
            session.host.pickerFinished(Collections.emptyList());
        }
    }

    private static Intent filePicker(String action) {
        // Selected streams are copied during the activity's temporary read grant.
        return new Intent(action).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request >= ModPackagePicker.FIRST_REQUEST && request <= 0xffff) {
            if (session != null) session.host.packages.finish(request, getApplication(),
                    !crashed && result == RESULT_OK && data != null ? data.getData() : null);
            return;
        }
        if (request != PICK_FILES && request != PICK_FOLDER && request != PICK_MOD) return;
        if (crashed || !session.host.hasPendingPicker()) return;
        if (result != RESULT_OK || data == null) {
            session.host.pickerFinished(Collections.emptyList());
            return;
        }
        var application = getApplication();
        AndroidSession owner = session;
        var mod = request == PICK_MOD ? owner.host.beginModCopy() : null;
        if (request == PICK_MOD && mod == null) return;
        new Thread(() -> {
            List<Path> files = Collections.emptyList();
            String error = null;
            try {
                var copies = mod != null ? RomImport.mod(application, data, mod)
                        : RomImport.copy(application, data, request == PICK_FOLDER);
                files = copies.files();
                if (copies.failed() != 0) {
                    error = "Could not import " + copies.failed() + " selected file(s). " + copies.reason();
                }
            } catch (RuntimeException failure) {
                Log.e("OpenGGF", "Document import failed", failure);
                error = "Could not import the selected files.";
            } finally {
                String message = error;
                Runnable report = () -> {
                    if (message != null) owner.withActivity(activity ->
                            Toast.makeText(activity, message, Toast.LENGTH_LONG).show());
                };
                if (mod != null) owner.host.modCopyFinished(mod, files, report);
                else {
                    report.run();
                    owner.host.pickerFinished(files);
                }
            }
        }, "OpenGGF document import").start();
    }

    void editText(boolean editing) { game.editText(editing); }
    void resetComposition() { game.resetComposition(); }
    void caret(float x, float y, float height) { game.caret(x, y, height); }

    void showCrash(String message) {
        crashed = true;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        showSystemBars();
        var label = new TextView(this);
        label.setText("OpenGGF stopped\n\n" + message);
        label.setTextSize(18);
        label.setPadding(48, 48, 48, 48);
        label.setTextIsSelectable(true);
        var scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((view, value) -> {
            var padding = crashInsets(value);
            view.setPadding(padding.left, padding.top, padding.right, padding.bottom);
            return value;
        });

        var panel = new android.widget.LinearLayout(this);
        panel.setOrientation(android.widget.LinearLayout.VERTICAL);
        panel.addView(label);
        var close = new android.widget.Button(this);
        close.setText("Close OpenGGF");
        close.setOnClickListener(view -> finish());
        panel.addView(close);
        scroll.addView(panel);
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    @SuppressWarnings("deprecation") // Android 10 uses the legacy immersive flags.
    private void showSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            var controller = getWindow().getInsetsController();
            if (controller != null) controller.show(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @SuppressWarnings("deprecation") // Stable insets are the system bar bounds on Android 10.
    private static android.graphics.Insets crashInsets(WindowInsets value) {
        if (Build.VERSION.SDK_INT >= 30) {
            return value.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars()
                    | WindowInsets.Type.displayCutout() | WindowInsets.Type.systemGestures());
        }
        var safe = safeArea(value);
        return android.graphics.Insets.max(
                android.graphics.Insets.of(safe.left(), safe.top(), safe.right(), safe.bottom()),
                android.graphics.Insets.of(value.getStableInsetLeft(), value.getStableInsetTop(),
                        value.getStableInsetRight(), value.getStableInsetBottom()));
    }

}
