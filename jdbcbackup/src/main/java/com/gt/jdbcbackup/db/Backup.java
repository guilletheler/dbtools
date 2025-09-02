/*
 * To change this license header, choose License Headers in Project Properties. To change this
 * template file, choose Tools | Templates and open the template in the editor.
 */
package com.gt.jdbcbackup.db;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Blob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.commons.lang3.StringUtils;
import com.gt.jdbcutils.components.SqlDialect;

public class Backup implements Runnable {

	Connection sourceConn;

	SqlStatementProcessor statementProcessor;

	private boolean ddl = false;

	private boolean dropTable = false;

	private SqlDialect sourceSqlDialect;

	private SqlDialect destSqlDialect;

	private String destDatabaseName;

	public Backup() {}

	public Backup(boolean ddl, boolean dropTable, String destDatabaseName, Connection conn,
			SqlStatementProcessor statementProcessor) {
		this(ddl, dropTable, destDatabaseName,
				(SqlDialect) null,
				(SqlDialect) null, conn,
				statementProcessor);
	}

	public Backup(boolean ddl, boolean dropTable, String destDatabaseName,
			String destSqlDialect, Connection conn,
			SqlStatementProcessor statementProcessor) {
		this(ddl, dropTable, destDatabaseName, null,
				SqlDialect.find(destSqlDialect), conn,
				statementProcessor);
	}

	public Backup(boolean ddl, boolean dropTable, String destDatabaseName,
			SqlDialect sourceSqlDialect, SqlDialect destSqlDialect, Connection conn,
			SqlStatementProcessor statementProcessor) {

		this.sourceConn = conn;
		this.ddl = ddl;
		this.dropTable = dropTable;
		this.destDatabaseName = destDatabaseName;
		this.sourceSqlDialect = sourceSqlDialect;
		this.destSqlDialect = destSqlDialect;

		if (sourceSqlDialect == null) {
			sourceSqlDialect = SqlDialect.find(sourceConn.getClass().getName());
		}

		this.statementProcessor = statementProcessor;
	}

	@Override
	public void run() {

		Logger.getLogger(Backup.class.getName()).log(Level.INFO,
				"Ejecutando backup");

		try {
			createTablesScript();

			if (!ddl) {
				createInsertsScript();
			}

			createIndexesScript();

			createFKsScript();

			createAutoIncNextValues();

			Logger.getLogger(Backup.class.getName()).log(Level.INFO,
					"Backup finalizado correctamente");

		} catch (SQLException ex) {
			Logger.getLogger(Backup.class.getName()).log(Level.SEVERE, "Error en backup", ex);
		}
	}

	private void createIndexesScript() throws SQLException {
		write("-- CREATE INDEX " + this.sourceConn.getCatalog() + ";\n\n");

		try (ResultSet rs =
				this.sourceConn.getMetaData().getTables(this.sourceConn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {

			while (rs.next()) {
				createIndexScript(this.sourceConn.getMetaData().getIndexInfo(null,
						rs.getString("TABLE_SCHEM"),
						rs.getString("TABLE_NAME"), false, false));

			}
		}
	}

	private void createIndexScript(ResultSet rs) throws SQLException {

		Map<String, String> indexDef = new HashMap<>();

		String table = null;

		while (rs.next()) {

			if (rs.getString("INDEX_NAME") == null || rs.getString("INDEX_NAME").equals("null")) {
				continue;
			}

			if (rs.getString("TABLE_NAME") == null || rs.getString("TABLE_NAME").equals("null")) {
				continue;
			}

			switch (getSourceSqlDialect()) {
				case HSQL:
					if (rs.getString("INDEX_NAME").startsWith("SYS_IDX_SYS_PK_")
							|| rs.getString("INDEX_NAME").startsWith("SYS_IDX_FK")) {
						continue;
					}
					break;
				case MYSQL:
				case SQLSERVER:
				case POSTGRES:
				case H2:
				default:
			}

			if (table == null) {
				table = this.formatDestTableName(rs.getString("TABLE_SCHEM"),
						rs.getString("TABLE_NAME"));
			}

			if (indexDef.containsKey(rs.getString("INDEX_NAME"))) {
				indexDef.put(rs.getString("INDEX_NAME"),
						indexDef.get(rs.getString("INDEX_NAME")) + ", "
								+ rs.getString("COLUMN_NAME"));
			} else {
				String idx = "CREATE ";
				if (!rs.getBoolean("NON_UNIQUE")) {
					idx += "UNIQUE ";
				}
				idx += "INDEX " + this.formatDstName(rs.getString("INDEX_NAME")) + "\n\tON ";

				idx += this.formatDestTableName(rs.getString("TABLE_SCHEM"),
						rs.getString("TABLE_NAME"))
						+ "("
						+ this.formatDstName(rs.getString("COLUMN_NAME"));

				indexDef.put(rs.getString("INDEX_NAME"), idx);
			}

			Logger.getLogger(getClass().getName()).log(Level.INFO,
					"indice para " + rs.getString("TABLE_SCHEM") + "." + rs.getString("TABLE_NAME")
							+ " "
							+ rs.getBoolean("NON_UNIQUE") + " " + rs.getString("INDEX_QUALIFIER")
							+ " "
							+ rs.getString("INDEX_NAME") + " " + rs.getString("TYPE") + " "
							+ rs.getShort("ORDINAL_POSITION") + " " + rs.getString("COLUMN_NAME")
							+ " "
							+ rs.getString("ASC_OR_DESC") + " " + rs.getLong("CARDINALITY") + " "
							+ rs.getLong("PAGES")
							+ " " + rs.getString("FILTER_CONDITION"));
		}

		if (!indexDef.isEmpty()) {
			write("-- CREATE INDEX TABLA " + table + "\n\n");

			for (Map.Entry<String, String> entry : indexDef.entrySet()) {
				write(entry.getValue() + ");\n\n");
			}
		}
	}

	private void createFKsScript() throws SQLException {

		write("-- CREATE FK " + this.sourceConn.getCatalog() + ";\n\n");

		try (ResultSet rs =
				this.sourceConn.getMetaData().getTables(this.sourceConn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {
			while (rs.next()) {
				getFkScript(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}
		}
	}

	private void createInsertsScript() throws SQLException {
		try (ResultSet rs =
				this.sourceConn.getMetaData().getTables(this.sourceConn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {

			while (rs.next()) {
				createInsertScript(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}

		}

		write("\n\n");
	}

	private void createTablesScript() throws SQLException {
		write("-- CREATE DATABASE " + getDestDatabaseName() + ";\n");

		if (getDestSqlDialect() == SqlDialect.SQLSERVER
				|| getDestSqlDialect() == SqlDialect.MYSQL) {
			write("-- USE " + getDestDatabaseName() + ";\n\n");
		}

		write("\n");

		try (ResultSet rs =
				this.sourceConn.getMetaData().getTables(this.sourceConn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {
			while (rs.next()) {
				createTableScript(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}
		}
		write("\n\n");
	}

	private String getDestDatabaseName() throws SQLException {
		return Optional.ofNullable(this.destDatabaseName).orElse(this.sourceConn.getCatalog());
	}

	private void createAutoIncNextValues() throws SQLException {
		write("-- CREATE AUTO INCREMENT NEXT VALUES " + this.sourceConn.getCatalog() + ";\n\n");

		try (ResultSet rs =
				this.sourceConn.getMetaData().getTables(this.sourceConn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {
			while (rs.next()) {
				createAutoIncNextValue(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}
		}
		write("\n\n");
	}

	private void enableIdentityInsert(String schemaName, String tableName) throws SQLException {
		Logger.getLogger(Backup.class.getName()).log(Level.FINE,
				"Generando auto inc next value de tabla " + schemaName + "." + tableName);

		DatabaseMetaData metaData = this.sourceConn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.sourceConn.getCatalog(), schemaName, tableName, "%")) {
			while (rs.next()) {
				if ((rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					switch (getDestSqlDialect()) {
						case MYSQL:
						case HSQL:
						case POSTGRES:
						case H2:
							break;
						case SQLSERVER:
							write("\n\nSET IDENTITY_INSERT ");
							write(formatDestTableName(schemaName, tableName));
							write(" ON; --\n");
							break;
					}
				}
			}
		}
	}

	private void disableIdentityInsert(String schemaName, String tableName) throws SQLException {
		Logger.getLogger(Backup.class.getName()).log(Level.FINE,
				"Generando auto inc next value de tabla " + schemaName + "." + tableName);

		DatabaseMetaData metaData = this.sourceConn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.sourceConn.getCatalog(), schemaName, tableName, "%")) {
			while (rs.next()) {
				if ((rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					switch (getDestSqlDialect()) {
						case MYSQL:
						case HSQL:
						case POSTGRES:
						case H2:
							break;
						case SQLSERVER:
							write("\nSET IDENTITY_INSERT ");
							write(formatDestTableName(schemaName, tableName));
							write(" OFF;\n\n");
							break;
					}
				}
			}
		}
	}

	private void createAutoIncNextValue(String schemaName, String tableName) throws SQLException {
		Logger.getLogger(Backup.class.getName()).log(Level.FINE,
				"Generando auto inc next value de tabla " + schemaName + "." + tableName);

		DatabaseMetaData metaData = this.sourceConn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.sourceConn.getCatalog(), schemaName, tableName, "%")) {
			while (rs.next()) {
				if ((rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					Long nextValue =
							getNextValue(schemaName, tableName, rs.getString("COLUMN_NAME"));

					switch (getDestSqlDialect()) {
						case MYSQL:
							write("ALTER TABLE " + formatDestTableName(schemaName, tableName)
									+ " AUTO_INCREMENT = " + nextValue
									+ ";\n\n");
							write("ALTER TABLE " + formatDestTableName(schemaName, tableName)
									+ " AUTO_INCREMENT = " + nextValue
									+ ";\n\n");
							break;
						case HSQL:
							write("ALTER TABLE " + formatDestTableName(schemaName, tableName)
									+ "ALTER COLUMN "
									+ rs.getString("COLUMN_NAME") + " RESTART WITH " + nextValue
									+ ";\n\n");
							break;
						case H2:
						case POSTGRES:
							write("SELECT setval(pg_get_serial_sequence('"
									+ formatDestTableName(schemaName, tableName) + "', '"
									+ rs.getString("COLUMN_NAME") + "'), coalesce(max("
									+ rs.getString("COLUMN_NAME")
									+ "),0) + 1, false) FROM "
									+ formatDestTableName(schemaName, tableName) + ";\n\n");
						case SQLSERVER:
							write("DBCC checkident ('" + formatDestTableName(schemaName, tableName)
									+ "', reseed);\n\n");
							break;
						default:
							break;
					}
				}
			}
		}

	}

	private Long getNextValue(String schemaName, String tableName, String colName)
			throws SQLException {

		String sqlCmd =
				"SELECT MAX(COALESCE(" + formatSrcName(colName) + ", 0)) + 1 as max " + "FROM "
						+ formatSourceTableName(schemaName, tableName);

		Long ret = 1L;

		try (PreparedStatement stmt = this.getSourceConn().prepareStatement(sqlCmd);
				ResultSet rs = stmt.executeQuery()) {

			rs.next();

			ret = rs.getLong(1);
		}

		return ret;
	}

	private void createTableScript(String schemaName, String tableName) throws SQLException {
		Logger.getLogger(Backup.class.getName()).log(Level.FINE,
				"Generando script create de tabla " + schemaName + "." + tableName);

		if (!dropTable) {
			write("-- ");
		}

		write("DROP TABLE ");

		switch (getDestSqlDialect()) {
			case MYSQL:
			case POSTGRES:
			case H2:
			case SQLSERVER:
				write("IF EXISTS ");
				break;
			case HSQL:
				break;
		}
		write(formatDestTableName(schemaName, tableName));
		write(";\n");
		write("CREATE TABLE ");
		write(formatDestTableName(schemaName, tableName));
		write(" (\n");
		DatabaseMetaData metaData = this.sourceConn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.sourceConn.getCatalog(), schemaName, tableName, "%")) {

			boolean first = true;

			boolean tieneIsAutoinc = false;
			for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
				if (rs.getMetaData().getColumnName(i).equalsIgnoreCase("IS_AUTOINCREMENT")) {
					tieneIsAutoinc = true;
					break;
				}
			}

			var esAutoInc = false;

			while (rs.next()) {

				esAutoInc = false;


				if (first) {
					first = false;
				} else {
					write(",\n");
				}
				write("\t");

				write(formatDstName(rs.getString("COLUMN_NAME")));

				write(" ");
				if ((tieneIsAutoinc) && (rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					esAutoInc = true;

					switch (getDestSqlDialect()) {
						case SQLSERVER:
							write(rs.getString("TYPE_NAME").toUpperCase());
							write(" IDENTITY(1, 1)");
							break;
						case H2:
						case POSTGRES:
							write("SERIAL");
							break;
						case HSQL:
							write(rs.getString("TYPE_NAME"));
							write(" IDENTITY");
							break;
						case MYSQL:
							write(rs.getString("TYPE_NAME"));
							write(" AUTO_INCREMENT");
							break;
						default:
							Logger.getLogger(getClass().getName()).log(Level.INFO,
									"no se encuentra script para autoincrement de columna "
											+ rs.getString("COLUMN_NAME")
											+ " driver " + getSourceConn().getClass().getName());
							write(rs.getString("TYPE_NAME"));
							write("(");
							write(rs.getInt("COLUMN_SIZE") + "");
							write(")");
					}
				} else {
					String tipoSQL = rs.getString("TYPE_NAME").toUpperCase();

					if (tipoSQL.equals("BOOLEAN") || tipoSQL.equals("BIT")) {
						switch (getDestSqlDialect()) {
							case HSQL:
							case MYSQL:
							case H2:
							case POSTGRES:
								break;
							case SQLSERVER:
								tipoSQL = "BIT";
								break;
						}

					} else if (tipoSQL.equals("TIMESTAMP")) {
						switch (getDestSqlDialect()) {
							case HSQL:
							case MYSQL:
							case H2:
							case POSTGRES:
								break;
							case SQLSERVER:
								tipoSQL = "DATETIME";
								break;
						}
					} else if (tipoSQL.equals("CLOB")) {
						tipoSQL = "TEXT";
					} else if (tipoSQL.equals("VARBINARY") || tipoSQL.equals("BLOB")) {
						switch (getDestSqlDialect()) {
							case HSQL:
								tipoSQL = "BLOB";
								break;
							case MYSQL:
								if (rs.getInt("COLUMN_SIZE") < 256) {
									tipoSQL = "TINYBLOB";
								} else if (rs.getInt("COLUMN_SIZE") < 65536) {
									tipoSQL = "BLOB";
								} else if (rs.getInt("COLUMN_SIZE") < 16777216) {
									tipoSQL = "MEDIUMBLOB";
								} else {
									tipoSQL = "LONGBLOB";
								}
								break;
							case H2:
							case POSTGRES:
							case SQLSERVER:
							default:
								tipoSQL = "BYTEA";
								break;
						}
					} else if (tipoSQL.equals("DOUBLE")) {
						tipoSQL = "DOUBLE PRECISION";
					} else if (tipoSQL.equals("VARCHAR") && rs.getInt("COLUMN_SIZE") > 1000) {
						switch (getDestSqlDialect()) {
							case HSQL:
								break;
							case MYSQL:
							case H2:
							case POSTGRES:
							case SQLSERVER:
								tipoSQL = "TEXT";
						}
					}

					write(tipoSQL);

					if ((tipoSQL.equals("VARCHAR") || tipoSQL.equals("CHAR")
							|| tipoSQL.equals("DECIMAL")
							|| tipoSQL.equals("NUMERIC")) && rs.getInt("COLUMN_SIZE") > 0) {
						write("(");
						write(rs.getInt("COLUMN_SIZE") + "");
						if (rs.getInt("DECIMAL_DIGITS") > 0) {
							write(",");
							write(rs.getInt("DECIMAL_DIGITS") + "");
						}
						write(")");
					}

				}

				switch (getDestSqlDialect()) {
					case HSQL:
						if ((rs.getString("COLUMN_DEF") != null)
								&& (!rs.getString("COLUMN_DEF").isEmpty())) {
							write(" DEFAULT '");
							write(rs.getString("COLUMN_DEF"));
							write("'");
						}
						if (rs.getInt("NULLABLE") == 0) {
							write(" NOT NULL");
						}
						break;
					case POSTGRES:
					case H2:
					case SQLSERVER:
					case MYSQL:
					default:
						if (rs.getInt("NULLABLE") == 0) {
							if (!(getDestSqlDialect() == SqlDialect.SQLSERVER && esAutoInc)) {
								write(" NOT NULL");
							}
						}
						if ((rs.getString("COLUMN_DEF") != null)
								&& (!rs.getString("COLUMN_DEF").isEmpty())) {

							String defVal = rs.getString("COLUMN_DEF");

							if (rs.getString("TYPE_NAME").equalsIgnoreCase("TEXT")
									|| rs.getString("TYPE_NAME").equalsIgnoreCase("VARCHAR")) {
								if (!defVal.startsWith("'")) {
									defVal = "'" + defVal;
								}
								if (!defVal.endsWith("'")) {
									defVal = defVal + "'";
								}
							}

							write(" DEFAULT ");
							write(defVal);
						}
						break;
				}
			}
		}
		try (ResultSet rs =
				metaData.getPrimaryKeys(this.sourceConn.getCatalog(), schemaName, tableName)) {

			boolean first = true;
			while (rs.next()) {
				if (first) {
					write(",\n");
					write("\t");
					write("PRIMARY KEY (");
					first = false;
				} else {
					write(", ");
				}
				write(formatDstName(rs.getString("COLUMN_NAME")));
			}
			if (!first) {
				write(")\n");
			}
		}

		write(");\n\n");
	}

	private void getFkScript(String schemaName, String tableName) throws SQLException {
		Logger.getLogger(Backup.class.getName()).log(Level.FINE,
				"Generando script FK de tabla " + formatDestTableName(schemaName, tableName));

		DatabaseMetaData metaData = this.sourceConn.getMetaData();
		try (ResultSet rs =
				metaData.getImportedKeys(this.sourceConn.getCatalog(), schemaName, tableName)) {

			Map<String, String> fkTableFrom = new HashMap<String, String>();
			Map<String, String> fkTableTo = new HashMap<String, String>();
			Map<String, String> fkColumnFrom = new HashMap<String, String>();
			Map<String, String> fkColumnTo = new HashMap<String, String>();
			while (rs.next()) {
				if (!fkTableFrom.containsKey(rs.getString("FK_NAME"))) {
					fkColumnFrom.put(rs.getString("FK_NAME"), "");
					fkColumnTo.put(rs.getString("FK_NAME"), "");
					fkTableFrom.put(rs.getString("FK_NAME"),
							formatDestTableName(rs.getString("FKTABLE_SCHEM"),
									rs.getString("FKTABLE_NAME")));
					fkTableTo.put(rs.getString("FK_NAME"),
							formatDestTableName(rs.getString("PKTABLE_SCHEM"),
									rs.getString("PKTABLE_NAME")));
				}
				if (!((String) fkColumnFrom.get(rs.getString("FK_NAME"))).isEmpty()) {
					fkColumnFrom.put(rs.getString("FK_NAME"),
							(String) fkColumnFrom.get(tableName) + ", ");
					fkColumnTo.put(rs.getString("FK_NAME"),
							(String) fkColumnTo.get(tableName) + ", ");
				}
				fkColumnFrom.put(rs.getString("FK_NAME"),
						(String) fkColumnFrom.get(rs.getString("FK_NAME"))
								+ formatDstName(rs.getString("FKCOLUMN_NAME")));
				fkColumnTo.put(rs.getString("FK_NAME"),
						(String) fkColumnTo.get(rs.getString("FK_NAME"))
								+ formatDstName(rs.getString("PKCOLUMN_NAME")));
			}
			for (String kfk : fkTableFrom.keySet()) {
				write("ALTER TABLE ");
				write((String) fkTableFrom.get(kfk));
				write("\n\tADD CONSTRAINT ");
				write(formatDstName(kfk));
				write("\n\tFOREIGN KEY (");
				write((String) fkColumnFrom.get(kfk));
				write(") ");
				write("\n\tREFERENCES ");
				write((String) fkTableTo.get(kfk));
				write("(");
				write((String) fkColumnTo.get(kfk));
				write(");\n\n");
			}
		}
	}

	private List<String> getTableColumns(String schemaName, String tableName) throws SQLException {
		List<String> ret = new ArrayList<String>();

		try (ResultSet rs =
				this.sourceConn.getMetaData().getColumns(this.sourceConn.getCatalog(), schemaName,
						tableName, "%")) {
			while (rs.next()) {
				ret.add(rs.getString("COLUMN_NAME"));
			}
		}
		return ret;
	}

	private void createInsertScript(String schemaName, String tableName) throws SQLException {

		int pos = 0;

		String sourceColumns = "";
		String columns = "";
		List<String> lstCol = getTableColumns(schemaName, tableName);

		boolean firstCol = true;
		for (String col : lstCol) {

			if (firstCol) {
				firstCol = false;
			} else {
				columns = columns + ", ";
				sourceColumns = sourceColumns + ", ";
			}
			sourceColumns = sourceColumns + formatSrcName(col);
			columns = columns + formatDstName(col);
		}
		Statement stmt = this.sourceConn.createStatement(ResultSet.TYPE_FORWARD_ONLY,
				ResultSet.CONCUR_READ_ONLY);
		stmt.setFetchSize(100);

		ResultSet rs = stmt
				.executeQuery("SELECT COUNT(*) AS cant FROM "
						+ formatSourceTableName(schemaName, tableName));

		Long total = -1L;
		Long cur = 0L;

		int cantRow = 100;
		if (lstCol.size() > 0) {
			cantRow = 50000 / Double.valueOf(Math.pow(lstCol.size(), 3.0D)).intValue();
		}
		if (cantRow < 100) {
			Logger.getLogger(Backup.class.getName()).log(Level.FINE,
					"cantidad de registros muy pequeña " + cantRow + ", cambiando a 100");
			cantRow = 100;
		}
		if (getDestSqlDialect() == SqlDialect.SQLSERVER && cantRow > 1000) {
			cantRow = 999;
		}

		if (rs.next()) {
			total = rs.getLong("cant");
		}
		rs.close();
		stmt.close();

		Logger.getLogger(Backup.class.getName()).log(Level.INFO,
				"Generando insercion de datos de tabla "
						+ formatDestTableName(schemaName, tableName)
						+ ", Tomando de a "
						+ cantRow + " registros de un total de " + total);

		stmt = this.sourceConn.createStatement(ResultSet.TYPE_FORWARD_ONLY,
				ResultSet.CONCUR_READ_ONLY);
		stmt.setFetchSize(cantRow);

		SimpleDateFormat sqlDateFormat = new SimpleDateFormat("yyyy-MM-dd");
		SimpleDateFormat sqlTimeFormat = new SimpleDateFormat("HH:mm:ss.SSS");
		SimpleDateFormat sqlTimestampFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");

		String sqlSelect =
				"SELECT " + sourceColumns + " FROM " + formatSourceTableName(schemaName, tableName);

		Logger.getLogger(Backup.class.getName()).log(Level.INFO,
				"Obteniendo datos con\n" + sqlSelect);

		rs = stmt.executeQuery(sqlSelect);

		while (rs.next()) {
			cur++;
			if (pos == 0) {
				Logger.getLogger(Backup.class.getName()).log(Level.FINE,
						"tabla " + formatDestTableName(schemaName, tableName) + " registro " + cur
								+ " de " + total);
				enableIdentityInsert(schemaName, tableName);
				write(";\nINSERT INTO " + formatDestTableName(schemaName, tableName));
				write(" (" + columns + ") VALUES \n");
			} else {
				write(",\n");
			}
			write("(");

			firstCol = true;
			for (String col : lstCol) {

				String columnClassName =
						rs.getMetaData().getColumnClassName(lstCol.indexOf(col) + 1);

				// java.util.logging.Logger.getLogger(Backup.class.getName())
				// .log(java.util.logging.Level.FINE, "Columna " + col + " tipo " +
				// columnClassName);

				if (firstCol) {
					firstCol = false;
				} else {
					write(", ");
				}
				Object val = rs.getObject(col);

				if (val == null) {
					write("NULL");
				} else {
					if (columnClassName.equals("java.sql.Clob")) {
						StringBuilder sb = new StringBuilder();
						sb.append("'");
						int c = 0;
						var reader = rs.getClob(col).getCharacterStream();
						try {
							while ((c = reader.read()) >= 0) {

								if (sb.length() == 0) {
									sb.append("'");
								}
								// java.util.logging.Logger.getLogger(Backup.class.getName()).log(java.util.logging.Level.SEVERE,
								// "Me la puso en la pera, " + b);
								var character = Character.valueOf((char) c);
								character.toString();
								sb.append(character.toString().replaceAll("\'", "\'\'").replaceAll(
										"\n",
										"\\\n"));

							}
						} catch (IOException e) {
							Logger.getLogger(getClass().getName()).log(Level.WARNING,
									"No se pueden leer los datos de columna CLOB " + col);
						}
						sb.append("'");
						write(sb.toString());

					} else if (columnClassName.equals("java.sql.Blob")) {
						InputStream is = ((Blob) val).getBinaryStream();

						try {
							StringBuilder sb = new StringBuilder();
							sb.append("'\\x");
							int i = is.read();
							while (i != -1) {
								sb.append(StringUtils.leftPad(Integer.toHexString(i), 2, '0')
										.toUpperCase());
								i = is.read();
							}
							sb.append("'");
							write(sb.toString());
						} catch (IOException ex) {
							java.util.logging.Logger.getLogger(Backup.class.getName())
									.log(java.util.logging.Level.SEVERE, "Error leyendo valor blob",
											ex);
						}
					} else if (columnClassName.equals("[B")) {
						InputStream is = new ByteArrayInputStream((byte[]) val);

						try {
							StringBuilder sb = new StringBuilder();
							sb.append("'\\x");
							int i = is.read();
							while (i != -1) {
								sb.append(StringUtils.leftPad(Integer.toHexString(i), 2, '0')
										.toUpperCase());
								i = is.read();
							}
							sb.append("'");
							write(sb.toString());
						} catch (IOException ex) {
							java.util.logging.Logger.getLogger(Backup.class.getName())
									.log(java.util.logging.Level.SEVERE, "Error leyendo valor clob",
											ex);
						}

					} else if (columnClassName.equals("java.sql.Timestamp")) {
						write("'" + sqlTimestampFormat.format((java.sql.Timestamp) val)
								+ "'");
					} else if (columnClassName.equals("java.sql.Time")) {
						write("'" + sqlTimeFormat.format((java.sql.Date) val) + "'");
					} else if (columnClassName.equals("java.sql.Date")) {
						write("'" + sqlDateFormat.format((java.sql.Date) val) + "'");
					} else if (val.getClass().equals(Boolean.class)) {
						switch (getDestSqlDialect()) {
							case SQLSERVER:
								write(((boolean) val) ? "1" : "0");
								break;
							case HSQL:
							case POSTGRES:
							case H2:
							case MYSQL:
							default:
								write(val.toString());
								break;
						}
					} else {
						if (val.getClass().equals(String.class)) {
							val = "'" + val.toString().replaceAll("\'", "\'\'").replaceAll("\n",
									"\\\n") + "'";
						} else if (!val.getClass().equals(Integer.class)
								&& !val.getClass().equals(Long.class)
								&& !val.getClass().equals(Double.class)
								&& !val.getClass().equals(java.math.BigDecimal.class)
								&& !val.getClass().equals(Short.class)) {
							java.util.logging.Logger.getLogger(Backup.class.getName()).log(
									java.util.logging.Level.WARNING,
									"clase desconocida " + val.getClass().getName());
						}

						write(val.toString());
					}
				}
			}
			write(")");

			pos++;
			if (pos > cantRow) {
				pos = 0;
			}
		}

		if (cur > 0) {
			write(";\n");
		}

		rs.close();
		stmt.close();

		disableIdentityInsert(schemaName, tableName);
	}

	private void write(String content) {
		Logger.getLogger(Backup.class.getName()).log(Level.FINEST,
				"Escribiendo " + content);
		this.statementProcessor.addStatement(content);
	}

	public Connection getSourceConn() {
		return this.sourceConn;
	}

	public void setSourceConn(Connection connection) {
		try {
			connection.setAutoCommit(false);
		} catch (SQLException ex) {
			Logger.getLogger(Backup.class.getName()).log(Level.SEVERE,
					"Error al setear autocommit en off", ex);
		}
		this.sourceConn = connection;
	}

	private String formatSourceTableName(String schemaName, String tableName) {
		return formatTableName(getSourceSqlDialect(), schemaName, tableName);
	}

	private String formatDestTableName(String schemaName, String tableName) {
		return formatTableName(getDestSqlDialect(), schemaName, tableName);
	}

	private String formatTableName(SqlDialect dialect, String schemaName, String tableName) {
		String ret = "";

		if (schemaName != null && !schemaName.equalsIgnoreCase("public")) {
			ret = switch (dialect) {
				case POSTGRES, HSQL, H2 -> schemaName + ".";
				case SQLSERVER -> "[" + schemaName + "]";
				default -> "";
			};
		}

		ret += switch (dialect) {
			case MYSQL -> "`" + tableName + "`";
			case SQLSERVER -> "[" + tableName + "]";
			default -> tableName;
		};

		return ret;
	}

	private String formatSrcName(String columnName) {
		return formatName(getSourceSqlDialect(), columnName);
	}

	private String formatDstName(String columnName) {
		return formatName(getDestSqlDialect(), columnName);
	}

	private String formatName(SqlDialect dialect, String columnName) {

		return switch (dialect) {
			case MYSQL -> "`" + columnName + "`";
			case HSQL, POSTGRES, H2 -> columnName;
			case SQLSERVER -> "[" + columnName + "]";
		};
	}

	public SqlDialect getSourceSqlDialect() {
		return sourceSqlDialect;
	}

	public SqlDialect getDestSqlDialect() {
		if (destSqlDialect == null) {
			destSqlDialect = SqlDialect.find(getSourceConn().getClass().getName());
		}
		return destSqlDialect;
	}

	public void setDestSqlDialect(SqlDialect sqlDialect) {
		this.destSqlDialect = sqlDialect;
	}
}
