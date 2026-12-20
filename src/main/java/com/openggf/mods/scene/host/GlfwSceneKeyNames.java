package com.openggf.mods.scene.host;

import org.lwjgl.glfw.GLFW;

/**
 * Desktop {@link SceneKeyNames}: GLFW's layout-aware key names ({@code glfwGetKeyName(key, 0)}),
 * which GLFW keeps current as the player switches layout. GLFW requires its main thread; the
 * scene host only asks from the thread that installed it.
 */
public final class GlfwSceneKeyNames implements SceneKeyNames {
    @Override public boolean available() { return true; }

    @Override public String keyName(int key) {
        return GLFW.glfwGetKeyName(key, 0);
    }
}
