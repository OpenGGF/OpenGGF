package com.openggf.platform;

import java.util.List;

/** Polled standard button and axis samples in GLFW layout order. */
@FunctionalInterface
public interface HostGamepads {
    List<Sample> pollDevices();

    record Sample(int id, String name, boolean[] buttons, float[] axes) { }
}
