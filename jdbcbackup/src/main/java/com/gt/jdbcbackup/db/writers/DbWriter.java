package com.gt.jdbcbackup.db.writers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.gt.jdbcutils.components.SqlDialect;

public class DbWriter implements JdbcBackupWriter {

    private static final Logger LOG = LoggerFactory.getLogger(DbWriter.class);

    private Connection conn;
    private boolean running = false;
    private StringBuilder curStmt = new StringBuilder();
    private StringBuilder curLine = new StringBuilder();

    public DbWriter(Connection conn) {
        this.conn = conn;
    }

    @Override
    public void addStatement(String token) {

        curLine.append(token);

        if (token.endsWith("\n")) {
            try {
                processLine(curLine.toString());
                curLine = new StringBuilder();
            } catch (Exception e) {
                LOG.error("Error ejecutando sentencia " + curStmt.toString(), e);
            }
        }
    }

    private void processLine(String line) throws SQLException {

        if (line.contains("--")) {
            line = line.substring(0, line.indexOf("--"));
        }

        if (line.isBlank() || line.startsWith("#")
                || line.equals("//")) {
            return;
        }

        if (curStmt.length() > 0 && !line.endsWith("\n")) {
            curStmt.append("\n");
        }

        curStmt.append(line);

        if (line.trim().endsWith(";")) {
            runStatement(curStmt.toString());
            curStmt = new StringBuilder();
        }

    }

    private void runStatement(String statement) throws SQLException {
        try (PreparedStatement pstmt = conn.prepareStatement(statement)) {
            LOG.debug("Ejecutando: " + statement);
            pstmt.execute();
        }
    }

    @Override
    public void close() {
        LOG.info("Cerrando DbWriter");
        try {
            if (curStmt.length() > 0) {
                runStatement(curStmt.toString());
            }
            this.conn.close();
        } catch (SQLException e) {
            LOG.error("Error cerrando conexión destino", e);
        }
    }

    @Override
    public SqlDialect getDialect() {
        return SqlDialect.fromConnection(this.conn.getClass().getName());
    }
}
