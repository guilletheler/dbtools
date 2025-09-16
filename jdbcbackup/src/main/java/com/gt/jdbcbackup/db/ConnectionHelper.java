package com.gt.jdbcbackup.db;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLClassLoader;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.gt.jdbcbackup.MainClass;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

public class ConnectionHelper {

    private static final Logger LOG = LoggerFactory.getLogger(ConnectionHelper.class);

    private ConnectionHelper() {
        // prevent instantiate singleton class
    }

    public static Connection buildConnection(String jdbc, String username,
            String password) throws JdbcBackupException {
        return buildConnection(null, jdbc, username, password, null);
    }

    public static Connection buildConnection(String driverClass, String jdbc, String username,
            String password) throws JdbcBackupException {
        return buildConnection(driverClass, jdbc, username, password, null);
    }

    public static Connection buildConnection(String driverClassName, String jdbc, String username,
            String password, String catalog) throws JdbcBackupException {

        var drivers = getDriverJars().stream().map(f -> {
            try {
                return getDriverProps(f);
            } catch (IOException e) {
                return null;
            }
        }).toList();

        Connection conn = null;

        for (var driver : drivers) {
            conn = loadAndConnect(driver.getDriverUrl(), driver.getDriverClassName(), jdbc,
                    username, password);
            if (conn != null) {
                break;
            }
        }

        if (conn == null) {
            throw new JdbcBackupException(
                    "Failed to create a database connection for jdbc: " + jdbc);
        }

        return conn;
    }

    public static Connection loadAndConnect(
            URL driverUrl, String driverClassName, String jdbcUrl,
            String username, String password) {

        // Save the original context class loader to restore later
        ClassLoader originalClassLoader = Thread.currentThread().getContextClassLoader();

        try {
            // 1. Create a custom URLClassLoader.
            // Crucially, we set its parent to the current thread's context class loader.

            URLClassLoader driverClassLoader =
                    new URLClassLoader(new URL[] {driverUrl}, originalClassLoader);

            // 3. Load the driver class *using the custom class loader*.
            // The 3-argument version of Class.forName is key here.
            Class.forName(driverClassName, true, driverClassLoader);

            var driverClass = driverClassLoader.loadClass(driverClassName);

            Driver jdbcDriver =
                    (Driver) driverClass.getDeclaredConstructor().newInstance();

            var properties = new Properties();
            properties.setProperty("user", username);
            properties.setProperty("password", password);

            // 4. Now, DriverManager.getConnection() will use the current context class loader
            // to find the driver it needs.
            // Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
            var conn = jdbcDriver.connect(jdbcUrl, properties);
            if (conn != null) {
                LOG.info("Connection successful with driver " + driverClassName);
            } else {
                LOG.warn("No se conecta con el driver " + driverClassName);
            }
            return conn;

        } catch (Exception e) {
            LOG.warn("No se conecta con el driver " + driverClassName);
        }

        return null;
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

    public static String getDbName(Connection connection) {
        if (connection == null) {
            return null;
        }


        try {
            if (!connection.isClosed()) {
                return connection.getCatalog();
            }

            DatabaseMetaData metaData = connection.getMetaData();
            String url = metaData.getURL();

            int lastSlashIndex = url.lastIndexOf("/");
            int lastQuestionMarkIndex = url.lastIndexOf("?");

            if (lastSlashIndex != -1) {
                if (lastQuestionMarkIndex != -1 && lastQuestionMarkIndex > lastSlashIndex) {
                    return url.substring(lastSlashIndex + 1, lastQuestionMarkIndex);
                } else {
                    return url.substring(lastSlashIndex + 1);
                }
            }

        } catch (SQLException e) {
            LOG.warn("No se puede determinar el nombre de la base de datos", e);
        }
        return null;
    }

    public static List<File> getDriverJars() {

        var files = new ArrayList<File>();

        var driverDir = new File(MainClass.getJarPath() + "/drivers");
        if (!driverDir.exists()) {
            driverDir = new File(MainClass.getJarPath() + "/driver");
        }

        if (driverDir != null && driverDir.listFiles() != null) {
            LOG.info("Se encontraron " + driverDir.listFiles().length + " drivers en la ruta "
                    + MainClass.getJarPath() + "/driver");
            for (var driverFile : driverDir.listFiles()) {
                if (driverFile.getName().endsWith(".jar")) {
                    files.add(driverFile);
                }
            }
        } else {
            LOG.warn("No se encontraron drivers en la ruta " + MainClass.getJarPath() + "/driver");
        }

        return files;
    }

    private static DriverProps getDriverProps(File driverFile) throws IOException {

        var driverClassName = getDriverClassName(driverFile);

        // Create a new URLClassLoader with the driver JAR
        URL driverUrl = driverFile.toURI().toURL();

        return new DriverProps(driverClassName, driverUrl);

    }

    private static String getDriverClassName(File driverFile) throws IOException {
        String driverClassName = null;
        try (JarFile jarFile = new JarFile(driverFile)) {
            JarEntry entry = jarFile.getJarEntry("META-INF/services/java.sql.Driver");
            if (entry != null) {
                try (InputStream is = jarFile.getInputStream(entry);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(is))) {

                    // Read the first line, which should be the driver class name
                    driverClassName = reader.readLine();
                    // Remove any leading/trailing whitespace
                    if (driverClassName != null) {
                        driverClassName = driverClassName.trim();
                    }
                    return driverClassName;
                }
            }
        }
        return null;
    }

    @Getter
    @Setter
    @AllArgsConstructor
    @NoArgsConstructor
    private static class DriverProps {
        String driverClassName;
        URL driverUrl;
    }
}
