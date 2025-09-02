package com.gt.jdbcbackup.db;

import java.io.Closeable;

public interface SqlStatementProcessor extends Closeable {
    void addStatement(String statement);
}
