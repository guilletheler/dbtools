package com.gt.jdbcutils.components;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public enum SqlDialect {


	/**
	 * 
	 */
	POSTGRE("org.postgresql.Driver"),
	/**
	 * 
	 */
	MYSQL("com.mysql.jdbc.Driver"),
	/**
	 * 
	 */
	MARIADB("org.mariadb.jdbc.Driver"),
	/**
	 * 
	 */
	HSQL("org.hsqldb.jdbc.JDBCDriver"),
	/**
	 * 
	 */
	H2("org.h2.Driver"),
	/**
	 * 
	 */
	SQLSERVER("com.microsoft.sqlserver.jdbc.SQLServerDriver");

	private static final Logger LOG = LoggerFactory.getLogger(SqlDialect.class);

	private String driverClassName;

	private SqlDialect(String driverClassName) {
		this.driverClassName = driverClassName;
	}

	public String getDriverClassName() {
		return driverClassName;
	}

	public void loadDriverClass() throws ClassNotFoundException {
		Class.forName(driverClassName);
	}

	private SqlDialect() {}

	public static SqlDialect fromDriver(String driver) {
		for (var dialect : values()) {
			if (dialect.getDriverClassName().equals(driver)) {
				return dialect;
			}
		}
		return null;
	}

	public static SqlDialect fromName(String name) {
		for (var dialect : values()) {
			if (dialect.name().equalsIgnoreCase(name)) {
				return dialect;
			}
		}
		return null;
	}

	public static SqlDialect fromConnection(String str) {

		return switch (str) {
			case "org.postgresql.jdbc.PgConnection" -> POSTGRE;
			case "org.mariadb.jdbc.MariaDbConnection" -> MYSQL;
			case "com.mysql.cj.jdbc.JdbcConnection" -> MYSQL;
			case "org.hsqldb.jdbc.JDBCConnection" -> HSQL;
			case "org.h2.jdbc.JdbcConnection" -> H2;
			case "com.microsoft.sqlserver.jdbc.SQLServerConnection" -> SQLSERVER;
			default -> {
				LOG.warn("Connection class " + str + " not supported");
				yield null;
			}
		};
	}

	public static SqlDialect fromJdbcUrl(String jdbc) {
		if (jdbc.startsWith("jdbc:postgresql")) {
			return POSTGRE;
		} else if (jdbc.startsWith("jdbc:mysql")) {
			return MYSQL;
		} else if (jdbc.startsWith("jdbc:mariadb")) {
			return MARIADB;
		} else if (jdbc.startsWith("jdbc:hsqldb")) {
			return HSQL;
		} else if (jdbc.startsWith("jdbc:h2")) {
			return H2;
		} else if (jdbc.startsWith("jdbc:sqlserver")) {
			return SQLSERVER;
		}
		return null;
	}
}
