package com.gt.jdbcbackup.db;

public class JdbcBackupException extends Exception {
    public JdbcBackupException() {}

    public JdbcBackupException(String message) {
        super(message);
    }

    public JdbcBackupException(String message, Throwable cause) {
        super(message, cause);
    }

    public JdbcBackupException(Throwable cause) {
        super(cause);
    }

    public JdbcBackupException(String message, Throwable cause, boolean enableSuppression,
            boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
    }

}
