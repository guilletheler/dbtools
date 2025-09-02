package com.gt.jdbcbackup.db;

public class SqlStatementProcessorBuilder {

    public static ToZipStatementProcessor zip(String filename) {
        return new ToZipStatementProcessor(filename);
    }

    public static ToStdoutStatementProcessor stdout() {
        return new ToStdoutStatementProcessor();
    }

    public static ToDbStatementProcessor db(String driverClass, String jdbc, String username,
            String password) {
        var conn = ConnectionHelper.buildConnection(driverClass, jdbc, username, password);
        return new ToDbStatementProcessor(conn);
    }
}
