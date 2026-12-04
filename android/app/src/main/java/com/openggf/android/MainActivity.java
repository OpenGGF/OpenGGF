package com.openggf.android;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

import android.opengl.GLSurfaceView;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView.Renderer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public final class MainActivity extends Activity {
    private GLSurfaceView surface;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        surface = new GLSurfaceView(this);
        surface.setEGLContextClientVersion(3);
        surface.setRenderer(new ClearRenderer());
        surface.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        setContentView(surface);
        hideSystemUi();
    }

    @Override protected void onResume() { super.onResume(); surface.onResume(); hideSystemUi(); }
    @Override protected void onPause() { surface.onPause(); super.onPause(); }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private static final class ClearRenderer implements Renderer {
        @Override public void onSurfaceCreated(GL10 ignored, EGLConfig config) {
            GLES30.glClearColor(0.04f, 0.12f, 0.24f, 1.0f);
        }
        @Override public void onSurfaceChanged(GL10 ignored, int width, int height) {
            GLES30.glViewport(0, 0, width, height);
        }
        @Override public void onDrawFrame(GL10 ignored) {
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT);
        }
    }
}
