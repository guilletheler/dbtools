/*
 * To change this license header, choose License Headers in Project Properties. To change this
 * template file, choose Tools | Templates and open the template in the editor.
 */
package com.gt.jdbcbackup.db.readers;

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
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.gt.jdbcbackup.db.ConnectionHelper;
import com.gt.jdbcbackup.db.JdbcBackupException;
import com.gt.jdbcbackup.db.writers.JdbcBackupWriter;
import com.gt.jdbcutils.components.SqlDialect;

public class DbReader implements Runnable {

	private static final Logger LOG = LoggerFactory.getLogger(DbReader.class);

	private Connection conn;
	private SqlDialect readerSqlDialect;


	private boolean generateDdl = false;
	private boolean dropTable = false;

	private JdbcBackupWriter writer;
	private SqlDialect writerSqlDialect;
	private String databaseName;
	private boolean lowerNames = false;

	public DbReader() {}

	public DbReader(Connection conn, boolean generateDdl, boolean lowerNames, boolean dropTable,
			String databaseName,
			JdbcBackupWriter writer) throws JdbcBackupException {
		this(conn, generateDdl, lowerNames, dropTable, databaseName,
				(SqlDialect) null, writer);
	}

	public DbReader(Connection conn, boolean ddl, boolean lowerNames, boolean dropTable,
			String databaseName,
			String writerSqlDialect, JdbcBackupWriter writer) throws JdbcBackupException {
		this(conn, ddl, lowerNames, dropTable, databaseName, SqlDialect.fromName(writerSqlDialect),
				writer);
	}

	public DbReader(Connection conn, boolean generateDdl,
			boolean lowerNames, boolean dropTable,
			String databaseName, SqlDialect writerSqlDialect, JdbcBackupWriter writer)
			throws JdbcBackupException {

		this.conn = conn;
		this.generateDdl = generateDdl;
		this.dropTable = dropTable;
		this.databaseName = databaseName;
		this.writerSqlDialect = writerSqlDialect;
		this.lowerNames = true;

		readerSqlDialect = SqlDialect.fromConnection(conn.getClass().getName());

		if (readerSqlDialect == null) {
			throw new JdbcBackupException(
					"No se puede determinar el dialecto de la base de datos " + conn
							.getClass().getName());
		}

		this.writer = writer;

		if (databaseName == null) {
			this.databaseName = ConnectionHelper.getDbName(conn);
		}

		if (writerSqlDialect == null) {
			this.writerSqlDialect = readerSqlDialect;
		}
	}

	@Override
	public void run() {

		LOG.info("Ejecutando backup");

		try {
			createTablesScript();

			if (!generateDdl) {
				createInsertsScript();
			}

			createIndexesScript();

			createFKsScript();

			createAutoIncNextValues();

			LOG.info("Lectura de DB de origen finalizada");

		} catch (SQLException ex) {
			LOG.error("Error en backup", ex);
		}
	}

	private void createIndexesScript() throws SQLException {
		write("-- CREATE INDEX " + this.conn.getCatalog() + ";\n\n");

		try (ResultSet rs =
				this.conn.getMetaData().getTables(this.conn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {

			while (rs.next()) {
				createIndexScript(this.conn.getMetaData().getIndexInfo(null,
						rs.getString("TABLE_SCHEM"),
						rs.getString("TABLE_NAME"), false, false));

			}
		}
	}

	private void createIndexScript(ResultSet rs) throws SQLException {

		Map<String, String> indexDef = new HashMap<>();

		String table = null;

		rs.next();
		table = this.formatDestTableName(rs.getString("TABLE_SCHEM"),
				rs.getString("TABLE_NAME"));

		rs.beforeFirst();

		while (rs.next()) {

			if (rs.getString("INDEX_NAME") == null || rs.getString("INDEX_NAME").equals("null")) {
				continue;
			}

			if (rs.getString("TABLE_NAME") == null || rs.getString("TABLE_NAME").equals("null")) {
				continue;
			}

			switch (readerSqlDialect) {
				case HSQL:
					if (rs.getString("INDEX_NAME").startsWith("SYS_IDX_SYS_PK_")
							|| rs.getString("INDEX_NAME").startsWith("SYS_IDX_FK")) {
						continue;
					}
					break;
				default:
					break;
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

			LOG.debug(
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

		write("-- CREATE FK " + this.conn.getCatalog() + ";\n\n");

		try (ResultSet rs =
				this.conn.getMetaData().getTables(this.conn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {
			while (rs.next()) {
				writeFks(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}
		}
	}

	private void createInsertsScript() throws SQLException {
		try (ResultSet rs =
				this.conn.getMetaData().getTables(this.conn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {

			while (rs.next()) {
				createInsertScript(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}

		}

		write("\n\n");
	}

	private void createTablesScript() throws SQLException {
		write("-- CREATE DATABASE " + databaseName + ";\n");

		switch (writerSqlDialect) {
			case SQLSERVER:
			case MYSQL:
			case MARIADB:
				write("-- USE " + databaseName + ";\n\n");
				break;
			default:
				break;
		}

		write("\n");

		try (ResultSet rs =
				this.conn.getMetaData().getTables(this.conn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {
			while (rs.next()) {
				createTableScript(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}
		} catch (Exception ex) {
			LOG.error("No se puede obtener el nombre de las tablas", ex);
		}
		write("\n\n");
	}

	private void createAutoIncNextValues() throws SQLException {
		write("-- CREATE AUTO INCREMENT NEXT VALUES " + this.conn.getCatalog() + ";\n\n");

		try (ResultSet rs =
				this.conn.getMetaData().getTables(this.conn.getCatalog(), null, "%",
						new String[] {"TABLE"})) {
			while (rs.next()) {
				createAutoIncNextValue(rs.getString("TABLE_SCHEM"), rs.getString("TABLE_NAME"));
			}
		}
		write("\n\n");
	}

	private void enableIdentityInsert(String schemaName, String tableName) throws SQLException {
		LOG.debug("Generando auto inc next value de tabla " + schemaName + "." + tableName);

		DatabaseMetaData metaData = this.conn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.conn.getCatalog(), schemaName, tableName, "%")) {
			while (rs.next()) {
				if ((rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					switch (writerSqlDialect) {
						case SQLSERVER:
							write("\n\nSET IDENTITY_INSERT ");
							write(formatDestTableName(schemaName, tableName));
							write(" ON; --\n");
							break;
						default:
							break;
					}
				}
			}
		}
	}

	private void disableIdentityInsert(String schemaName, String tableName) throws SQLException {
		LOG.debug("Generando auto inc next value de tabla " + schemaName + "." + tableName);

		DatabaseMetaData metaData = this.conn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.conn.getCatalog(), schemaName, tableName, "%")) {
			while (rs.next()) {
				if ((rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					switch (writerSqlDialect) {
						case SQLSERVER:
							write("\nSET IDENTITY_INSERT ");
							write(formatDestTableName(schemaName, tableName));
							write(" OFF;\n\n");
							break;
						default:
							break;
					}
				}
			}
		}
	}

	private void createAutoIncNextValue(String schemaName, String tableName) throws SQLException {
		LOG.debug("Generando auto inc next value de tabla " + schemaName + "." + tableName);

		DatabaseMetaData metaData = this.conn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.conn.getCatalog(), schemaName, tableName, "%")) {
			while (rs.next()) {
				if ((rs.getString("IS_AUTOINCREMENT") != null)
						&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"))) {
					Long nextValue =
							getNextValue(schemaName, tableName, rs.getString("COLUMN_NAME"));

					switch (writerSqlDialect) {
						case MARIADB:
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
						case POSTGRE:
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

		try (PreparedStatement stmt = conn.prepareStatement(sqlCmd);
				ResultSet rs = stmt.executeQuery()) {

			rs.next();
			ret = rs.getLong(1);
		}

		return ret;
	}

	private void createTableScript(String schemaName, String tableName) throws SQLException {
		LOG.debug("Generando script create de tabla " + schemaName + "." + tableName);

		if (!dropTable) {
			write("-- ");
		}

		write("DROP TABLE ");

		switch (writerSqlDialect) {
			case MARIADB:
			case MYSQL:
			case POSTGRE:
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
		DatabaseMetaData metaData = this.conn.getMetaData();

		try (ResultSet rs =
				metaData.getColumns(this.conn.getCatalog(), schemaName, tableName, "%")) {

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
				if (isAutoInc(rs, tieneIsAutoinc)) {
					esAutoInc = true;

					autoIncColumnDdl(rs);
				} else {
					String tipoSQL = getTipoSQL(rs);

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

				columnDefaultValueDdl(rs, esAutoInc);
			}
		}

		tablePksDdl(schemaName, tableName, metaData);

		write(");\n\n");
	}

	private void tablePksDdl(String schemaName, String tableName, DatabaseMetaData metaData)
			throws SQLException {
		try (ResultSet rs =
				metaData.getPrimaryKeys(this.conn.getCatalog(), schemaName, tableName)) {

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
	}

	private void columnDefaultValueDdl(ResultSet rs, boolean esAutoInc) throws SQLException {
		switch (writerSqlDialect) {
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
			default:
				if (rs.getInt("NULLABLE") == 0) {
					if (!(writerSqlDialect == SqlDialect.SQLSERVER && esAutoInc)) {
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

	private String getTipoSQL(ResultSet rs) throws SQLException {
		String tipoSQL = rs.getString("TYPE_NAME").toUpperCase();

		if (readerSqlDialect == writerSqlDialect) {
			return tipoSQL;
		}

		if (tipoSQL.equals("BOOLEAN") || tipoSQL.equals("BIT")) {
			switch (writerSqlDialect) {
				case SQLSERVER:
					tipoSQL = "BIT";
					break;
				default:
					break;
			}

		} else if (tipoSQL.equals("TINYINT")) {
			tipoSQL = switch (writerSqlDialect) {
				case POSTGRE -> "SMALLINT";
				default -> tipoSQL;
			};
		} else if (tipoSQL.equals("TIMESTAMP")) {
			switch (writerSqlDialect) {
				case SQLSERVER:
					tipoSQL = "DATETIME";
					break;
				default:
					break;
			}
		} else if (tipoSQL.equals("CLOB")) {
			tipoSQL = "TEXT";
		} else if (tipoSQL.equals("VARBINARY") || tipoSQL.equals("BLOB")) {
			switch (writerSqlDialect) {
				case HSQL:
					tipoSQL = "BLOB";
					break;
				case MARIADB:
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
				default:
					tipoSQL = "BYTEA";
					break;
			}
		} else if (tipoSQL.equals("DOUBLE")) {
			tipoSQL = "DOUBLE PRECISION";
		} else if (tipoSQL.equals("VARCHAR") && rs.getInt("COLUMN_SIZE") > 1000) {
			switch (writerSqlDialect) {
				case HSQL:
					break;
				default:
					tipoSQL = "TEXT";
					break;

			}
		}
		return tipoSQL;
	}

	private void autoIncColumnDdl(ResultSet rs) throws SQLException {
		switch (writerSqlDialect) {
			case SQLSERVER:
				write(rs.getString("TYPE_NAME").toUpperCase());
				write(" IDENTITY(1, 1)");
				break;
			case H2:
			case POSTGRE:
				write("SERIAL");
				break;
			case HSQL:
				write(rs.getString("TYPE_NAME"));
				write(" IDENTITY");
				break;
			case MARIADB:
			case MYSQL:
				write(rs.getString("TYPE_NAME"));
				write(" AUTO_INCREMENT");
				break;
			default:
				LOG.info("no se encuentra script para autoincrement de columna "
						+ rs.getString("COLUMN_NAME")
						+ " driver " + conn.getClass().getName());
				write(rs.getString("TYPE_NAME"));
				write("(");
				write(rs.getInt("COLUMN_SIZE") + "");
				write(")");
		}
	}

	private boolean isAutoInc(ResultSet rs, boolean tieneIsAutoinc) throws SQLException {
		return (tieneIsAutoinc) && (rs.getString("IS_AUTOINCREMENT") != null)
				&& (rs.getString("IS_AUTOINCREMENT").equalsIgnoreCase("yes"));
	}

	private void writeFks(String schemaName, String tableName) throws SQLException {
		LOG.debug("Generando script FK de tabla " + formatDestTableName(schemaName, tableName));

		DatabaseMetaData metaData = this.conn.getMetaData();
		try (ResultSet rs =
				metaData.getImportedKeys(this.conn.getCatalog(), schemaName, tableName)) {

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
				writeFk(fkTableFrom, fkTableTo, fkColumnFrom, fkColumnTo, kfk);
			}
		}
	}

	private void writeFk(Map<String, String> fkTableFrom, Map<String, String> fkTableTo,
			Map<String, String> fkColumnFrom, Map<String, String> fkColumnTo, String kfk) {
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

	private List<String> getTableColumns(String schemaName, String tableName) throws SQLException {
		List<String> ret = new ArrayList<String>();

		try (ResultSet rs =
				this.conn.getMetaData().getColumns(this.conn.getCatalog(), schemaName,
						tableName, "%")) {
			while (rs.next()) {
				ret.add(rs.getString("COLUMN_NAME"));
			}
		}
		return ret;
	}

	private void createInsertScript(String schemaName, String tableName) throws SQLException {

		int pos = 0;

		List<String> lstCol = getTableColumns(schemaName, tableName);
		String sourceColumns = "";
		String columns = "";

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

		int cantRow = 100;
		if (lstCol.size() > 0) {
			cantRow = 50000 / Double.valueOf(Math.pow(lstCol.size(), 3.0D)).intValue();
		}
		if (cantRow < 100) {
			LOG.debug("cantidad de registros muy pequeña " + cantRow + ", cambiando a 100");
			cantRow = 100;
		}
		if (writerSqlDialect == SqlDialect.SQLSERVER && cantRow > 1000) {
			cantRow = 999;
		}

		Long total = -1L;
		Long cur = 0L;

		Statement stmt = this.conn.createStatement(ResultSet.TYPE_FORWARD_ONLY,
				ResultSet.CONCUR_READ_ONLY);
		stmt.setFetchSize(100);
		ResultSet rs = stmt
				.executeQuery("SELECT COUNT(*) AS cant FROM "
						+ formatSourceTableName(schemaName, tableName));

		if (rs.next()) {
			total = rs.getLong("cant");
		}
		rs.close();
		stmt.close();

		LOG.info("Generando insercion de datos de tabla "
				+ formatDestTableName(schemaName, tableName)
				+ ", Tomando de a "
				+ cantRow + " registros de un total de " + total);

		stmt = this.conn.createStatement(ResultSet.TYPE_FORWARD_ONLY,
				ResultSet.CONCUR_READ_ONLY);
		stmt.setFetchSize(cantRow);

		SimpleDateFormat sqlDateFormat = new SimpleDateFormat("yyyy-MM-dd");
		SimpleDateFormat sqlTimeFormat = new SimpleDateFormat("HH:mm:ss.SSS");
		SimpleDateFormat sqlTimestampFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");

		String sqlSelect =
				"SELECT " + sourceColumns + " FROM " + formatSourceTableName(schemaName, tableName);

		LOG.info("Obteniendo datos con\n" + sqlSelect);

		rs = stmt.executeQuery(sqlSelect);

		while (rs.next()) {
			cur++;
			if (pos == 0) {
				LOG.debug("tabla " + formatDestTableName(schemaName, tableName) + " registro " + cur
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
							LOG.warn("No se pueden leer los datos de columna CLOB " + col);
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
							java.util.logging.Logger.getLogger(DbReader.class.getName())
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
							java.util.logging.Logger.getLogger(DbReader.class.getName())
									.log(java.util.logging.Level.SEVERE, "Error leyendo valor clob",
											ex);
						}

					} else if (columnClassName.equals("java.sql.Timestamp")) {
						write("'" + sqlTimestampFormat.format((java.sql.Timestamp) val)
								+ "'");
					} else if (columnClassName.equals("java.sql.Time")) {
						write("'" + sqlTimeFormat.format((java.sql.Time) val) + "'");
					} else if (columnClassName.equals("java.sql.Date")) {
						write("'" + sqlDateFormat.format((java.sql.Date) val) + "'");
					} else if (val.getClass().equals(Boolean.class)) {
						switch (writerSqlDialect) {
							case SQLSERVER:
								write(((boolean) val) ? "1" : "0");
								break;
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
							java.util.logging.Logger.getLogger(DbReader.class.getName()).log(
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
		this.writer.addStatement(content);
	}

	private String formatSourceTableName(String schemaName, String tableName) {
		return formatTableName(readerSqlDialect, schemaName, tableName, false);
	}

	private String formatDestTableName(String schemaName, String tableName) {
		return formatTableName(writerSqlDialect, schemaName, tableName, lowerNames);
	}

	private static String formatTableName(SqlDialect dialect, String schemaName, String tableName,
			boolean lowerNames) {
		String ret = "";


		if (schemaName != null && !schemaName.equalsIgnoreCase("public")) {
			ret = formatName(dialect, schemaName, lowerNames) + switch (dialect) {
				case SQLSERVER -> "";
				default -> ".";
			};
		}

		ret += formatName(dialect, tableName, lowerNames);

		return ret;
	}

	private String formatSrcName(String columnName) {
		return formatName(readerSqlDialect, columnName, false);
	}

	private String formatDstName(String name) {
		return formatName(writerSqlDialect, name, lowerNames);
	}

	private static String formatName(SqlDialect dialect, String name, boolean lowerNames) {
		if (lowerNames) {
			name = name.toLowerCase();
		}
		return switch (dialect) {
			case MYSQL, MARIADB -> "`" + name + "`";
			case HSQL, POSTGRE, H2 -> name;
			case SQLSERVER -> "[" + name + "]";
		};
	}
}
