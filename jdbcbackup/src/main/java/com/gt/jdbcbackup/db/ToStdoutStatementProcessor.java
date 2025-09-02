package com.gt.jdbcbackup.db;

import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.LogManager;

public class ToStdoutStatementProcessor implements SqlStatementProcessor {

    public ToStdoutStatementProcessor() {
        Arrays.stream(LogManager.getLogManager().getLogger("").getHandlers())
                .forEach(h -> h.setLevel(Level.OFF));
    }

    @Override
    public void addStatement(String statement) {
        System.out.println(statement);
    }

    @Override
    public void close() {
        // no hace nada
    }
}
