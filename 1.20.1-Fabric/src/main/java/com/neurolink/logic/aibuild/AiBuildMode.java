package com.neurolink.logic.aibuild;

/**
 * Operating mode for AI-assisted construction inside Neural Network Space.
 */
public enum AiBuildMode {
    SCRATCH,
    REMODEL;

    public boolean isRemodel() {
        return this == REMODEL;
    }
}
