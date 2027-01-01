package io.oncalllens.http;

public class ConnectorException extends RuntimeException {
    private final int status;

    public ConnectorException(String message) {
        this(message, 0);
    }

    public ConnectorException(String message, int status) {
        super(message);
        this.status = status;
    }

    public ConnectorException(String message, Throwable cause) {
        super(message, cause);
        this.status = 0;
    }

    public int status() {
        return status;
    }

    public boolean notFound() {
        return status == 404;
    }
}
