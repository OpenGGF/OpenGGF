package com.openggf.game.internal;

/** Engine-only policy for the object-control byte when an active Super form ends. */
public interface NativeSuperReversionPolicy {
    boolean preservesActiveObjectControl();
}
