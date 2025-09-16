package com.gt.jdbcbackup.db.writers;

import com.gt.jdbcbackup.db.ConnectionHelper;
import com.gt.jdbcbackup.db.JdbcBackupException;

public class WriterBuilder {

    public static ZipWriter zip(String filename) {
        return new ZipWriter(filename);
    }

    public static StdoutWriter stdout() {
        return new StdoutWriter();
    }

    public static DbWriter db(String driverClass, String jdbc, String username,
            String password) throws JdbcBackupException {
        var conn = ConnectionHelper.buildConnection(driverClass, jdbc, username, password);
        return new DbWriter(conn);
    }

    public static JdbcBackupWriter file(String file) {
        return new FileWriter(file);
    }
}
