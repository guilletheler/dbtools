package com.gt.jdbcbackup.db.writers;

import java.io.FileOutputStream;
import java.io.IOException;
import com.gt.jdbcbackup.MainClass;
import com.gt.jdbcutils.components.SqlDialect;

public class FileWriter implements JdbcBackupWriter {

    String fileName;
    FileOutputStream fos;

    public FileWriter(String fileName) {
        this.fileName = fileName;
        start();
    }

    @Override
    public void addStatement(String statement) {
        try {
            fos.write(statement.getBytes());
        } catch (IOException e) {
            java.util.logging.Logger.getLogger(MainClass.class.getName()).log(
                    java.util.logging.Level.SEVERE,
                    "Error de entrada/salida", e);
        }
    }

    public void start() {
        if (!fileName.endsWith(".sql")) {
            fileName = fileName + ".sql";
        }

        try {
            fos = new FileOutputStream(fileName);
        } catch (IOException e) {
            java.util.logging.Logger.getLogger(MainClass.class.getName()).log(
                    java.util.logging.Level.SEVERE,
                    "Error de entrada/salida", e);
        }
    }

    @Override
    public void close() {
        try {
            fos.write("\r\n".getBytes());
            fos.close();
        } catch (IOException e) {
            java.util.logging.Logger.getLogger(MainClass.class.getName()).log(
                    java.util.logging.Level.SEVERE,
                    "Error cerrando zip", e);

        }
    }

    @Override
    public SqlDialect getDialect() {
        return null;
    }
}
