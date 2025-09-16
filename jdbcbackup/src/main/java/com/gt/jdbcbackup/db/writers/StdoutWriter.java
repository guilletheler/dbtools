package com.gt.jdbcbackup.db.writers;

import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.LogManager;
import com.gt.jdbcutils.components.SqlDialect;

public class StdoutWriter implements JdbcBackupWriter {

    public StdoutWriter() {
        Arrays.stream(LogManager.getLogManager().getLogger("").getHandlers())
                .forEach(h -> h.setLevel(Level.OFF));
    }

    @Override
    public void addStatement(String statement) {
        System.out.print(statement);
    }

    @Override
    public void close() {
        // no hace nada
    }

    @Override
    public SqlDialect getDialect() {
        return null;
    }
}
