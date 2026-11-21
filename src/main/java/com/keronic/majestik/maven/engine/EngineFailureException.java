package com.keronic.majestik.maven.engine;

/** The engine run did not produce a successful build. The message carries the cause and the output tail. */
public class EngineFailureException extends Exception {

    private static final long serialVersionUID = 1L;

    public EngineFailureException(String message) {
        super(message);
    }
}
