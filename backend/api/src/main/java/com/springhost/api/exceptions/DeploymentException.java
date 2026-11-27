package com.springhost.api.exceptions;

/** A deployment or management script exited with an error. */
public class DeploymentException extends RuntimeException {
    public DeploymentException(String message) {
        super(message);
    }
}
