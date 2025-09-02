package com.gt.jdbcbackup.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;

public class ConnectionHelper {

    private ConnectionHelper() {
        // prevent instantiate singleton class
    }

    public static Connection buildConnection(String driverClass, String jdbc, String username,
            String password) {
        return buildConnection(driverClass, jdbc, username, password, null);
    }

    public static Connection buildConnection(String driverClass, String jdbc, String username,
            String password, String catalog) {
        try {
            Class.forName(driverClass);

            var conn = DriverManager.getConnection(jdbc, username, password);
            if (catalog != null) {
                conn.setCatalog(catalog);
            }
            return conn;
        } catch (ClassNotFoundException | SQLException e) {
            throw new RuntimeException("Failed to create a database connection for jdbc: " + jdbc,
                    e);
        }
    }

    public static String getFileName(Connection conn, String defaultName) throws SQLException {
        if (defaultName != null) {
            return defaultName;
        }
        return getFileName(conn);
    }

    public static String getFileName(Connection conn) throws SQLException {

        var fileName = conn.getCatalog();
        if (fileName == null) {
            try (ResultSet catalogsRs = conn.getMetaData().getCatalogs()) {
                catalogsRs.next();
                fileName = catalogsRs.getString("TABLE_CAT");
            }
        }

        return fileName;
    }
}
