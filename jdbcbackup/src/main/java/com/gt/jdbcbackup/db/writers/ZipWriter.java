package com.gt.jdbcbackup.db.writers;

import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import com.gt.jdbcbackup.MainClass;
import com.gt.jdbcutils.components.SqlDialect;

public class ZipWriter implements JdbcBackupWriter {

    String fileName;
    FileOutputStream fos;
    ZipOutputStream zos;

    public ZipWriter(String fileName) {
        this.fileName = fileName;
        start();
    }

    @Override
    public void addStatement(String statement) {
        try {
            zos.write(statement.getBytes());
        } catch (IOException e) {
            java.util.logging.Logger.getLogger(MainClass.class.getName()).log(
                    java.util.logging.Level.SEVERE,
                    "Error de entrada/salida", e);
        }
    }

    public void start() {
        if (!fileName.endsWith(".sql.zip")) {
            fileName = fileName + ".sql.zip";
        }

        try {
            fos = new FileOutputStream(fileName);
            zos = new ZipOutputStream(fos);
            var ze = new ZipEntry(fileName + ".sql");
            zos.putNextEntry(ze);
        } catch (IOException e) {
            java.util.logging.Logger.getLogger(MainClass.class.getName()).log(
                    java.util.logging.Level.SEVERE,
                    "Error de entrada/salida", e);
        }
    }

    @Override
    public void close() {
        try {
            zos.write("\r\n".getBytes());
            zos.close();
            this.fos.close();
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
