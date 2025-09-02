package com.gt.jdbcutils.components;

import java.sql.Connection;
import java.util.logging.Level;
import java.util.logging.Logger;

public enum SqlDialect {
	POSTGRES, MYSQL, HSQL, H2, SQLSERVER;

	public static SqlDialect find(Class<? extends Connection> connClass) {
		return find(connClass.getName());
	}

	public static SqlDialect find(String str) {

		if (str == null) {
			return null;
		}

		SqlDialect ret = null;

		if (str.toLowerCase().startsWith("postgre")
				|| str.equals("org.postgresql.Driver")
				|| str.equals("org.postgresql.jdbc.PgConnection")) {
			ret = POSTGRES;
		} else if (str.toLowerCase().startsWith("mysql")
				|| str.equals("org.mariadb.jdbc.MariaDbConnection")
				|| str.equals("com.mysql.jdbc.Driver")) {
			ret = MYSQL;
		} else if (str.toLowerCase().startsWith("maria")) {
			ret = MYSQL;
		} else if (str.toLowerCase().startsWith("hsql")
				|| str.equals("org.hsqldb.jdbc.JDBCConnection")) {
			ret = HSQL;
		} else if (str.toLowerCase().startsWith("sqls")
				|| str.equals("com.microsoft.sqlserver.jdbc.SQLServerConnection")
				|| str.equals("com.microsoft.sqlserver.jdbc.SQLServerDriver")) {
			ret = SQLSERVER;
		} else if (str.toLowerCase().startsWith("h2")
				|| str.equals("org.h2.Driver")) {
			ret = H2;
		} else {
			Logger.getLogger(SqlDialect.class.getName()).log(Level.WARNING,
					"no se encontró dialecto sql para '" + str + "'");
		}

		return ret;
	}
}
