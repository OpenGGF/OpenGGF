package com.openggf.level.objects;

/**
 * A physical row of spikes that can be shattered by a hosted rolling boost.
 * Moving platforms, bosses and other hurt surfaces keep their own behaviour.
 */
public interface BreakableSpikes extends ObjectInstance {
    /** The removable object behind this contact, or null for a non-spike form. */
    default ObjectInstance spikeBody() { return this; }
}
