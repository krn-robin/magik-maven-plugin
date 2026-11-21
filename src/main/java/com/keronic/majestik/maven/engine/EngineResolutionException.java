package com.keronic.majestik.maven.engine;

/** The engine artifacts could not be resolved, extracted or verified. */
public class EngineResolutionException extends Exception {

    private static final long serialVersionUID = 1L;

    public EngineResolutionException(String message) {
        super(message);
    }

    public EngineResolutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
