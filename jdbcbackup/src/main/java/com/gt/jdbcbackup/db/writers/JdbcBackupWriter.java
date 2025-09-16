package com.gt.jdbcbackup.db.writers;

import java.io.Closeable;
import com.gt.jdbcutils.components.SqlDialect;

public interface JdbcBackupWriter extends Closeable {
    void addStatement(String statement);

    SqlDialect getDialect();
}
