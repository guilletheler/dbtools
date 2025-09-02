package com.gt.jdbcbackup;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URISyntaxException;
import java.security.CodeSource;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.commons.cli.CommandLine;
import org.apache.commons.cli.CommandLineParser;
import org.apache.commons.cli.DefaultParser;
import org.apache.commons.cli.Option;
import org.apache.commons.cli.Options;
import org.apache.commons.cli.ParseException;
import org.apache.commons.cli.help.HelpFormatter;
import com.gt.jdbcbackup.db.Backup;
import com.gt.jdbcbackup.db.ConnectionHelper;
import com.gt.jdbcbackup.db.ScriptExecutor;

public class MainClass {

	public static void main(String[] args)
			throws SQLException, ClassNotFoundException, FileNotFoundException, IOException {

		CommandLineParser parser = new DefaultParser();
		CommandLine commandLine = null;
		try {
			commandLine = parser.parse(MainClass.buildOptions(), args);
		} catch (ParseException ex) {
			Logger.getLogger(MainClass.class.getName()).log(Level.SEVERE,
					"Error al leer las opciones", ex);
			return;
		}


		if (commandLine.hasOption("help")) {
			HelpFormatter formatter = HelpFormatter.builder().get();
			formatter.printHelp("java -jar jdbcbackup.jar [opciones]",
					"Ayuda de jdbcbackup", MainClass.buildOptions(), null, true);
		} else if (commandLine.hasOption("exec")) {
			ScriptExecutor.runFile(commandLine.getOptionValue("d"), commandLine.getOptionValue("j"),
					commandLine.getOptionValue("u"), commandLine.getOptionValue("p"),
					commandLine.getOptionValue("file"));
		} else {
			var ddl = commandLine.hasOption("ddl");

			var sourceDriver = commandLine.getOptionValue("driverclass");
			var sourceJdbc = commandLine.getOptionValue("jdbc");
			var sourceUid = commandLine.getOptionValue("uid");
			var sourcePass = commandLine.getOptionValue("pass");

			var destDriver = commandLine.getOptionValue("destdriver");
			var destJdbc = commandLine.getOptionValue("destjdbc");
			var destUid = commandLine.getOptionValue("destuid");
			var destPass = commandLine.getOptionValue("destpass");

			var stdio = commandLine.hasOption("stdio");
			var file = commandLine.getOptionValue("file");
			var databaseName = commandLine.getOptionValue("databaseName");
			var destDialect = commandLine.getOptionValue("dialect");
			var dropTable = commandLine.hasOption("dropTable");

			var catalog = commandLine.getOptionValues("catalog");
			var schema = commandLine.getOptionValues("schema");

			if (catalog == null || catalog.length == 0) {
				backup(ddl, dropTable)
			}
			
		}
	}

	private static void backup(String driverClassName, String jdbc, String uid, String pwd,
			String[] catalogs, boolean ddl, boolean dropTable, String destDbName,
			String destDialect, String stdio, String fileName, String destJdbc, String destUid,
			String destPwd) {
		if (catalogs == null || catalogs.length == 0) {
			catalogs = new String[] {null};
		}
		for (String catalog : catalogs) {
			backup(driverClassName, jdbc, uid, pwd, catalog, ddl, dropTable, destDbName,
					destDialect, stdio, fileName, destJdbc, destUid, destPwd);
		}
	}

	private static void backup(String driverClassName, String jdbc, String uid, String pwd,
			String catalog, boolean ddl, boolean dropTable, String destDbName,
			String destDialect, String stdio, String fileName, String destJdbc, String destUid,
			String destPwd) {

	}

	private static Options buildOptions() {

		Options options = new Options();

		options.addOption(Option.builder("h").longOpt("help").argName("comando").get());

		// Base de datos origen

		options.addOption(
				Option.builder("d").longOpt("driverclass").hasArg()
						.desc("Clase java del driver jdbc de origen").get());

		options.addOption(Option.builder("j").longOpt("jdbc").hasArg()
				.desc("jdbc connection string de origen").get());

		options.addOption(
				Option.builder("u").longOpt("uid").hasArg()
						.desc("Nombre de usuario de la db de origen").get());

		options.addOption(Option.builder("p").longOpt("pass").hasArg()
				.desc("contraseña de la db de origen").get());

		// Script

		options.addOption(Option.builder("s").longOpt("schema").hasArg()
				.desc("lista de schemas a copiar").numberOfArgs(Option.UNLIMITED_VALUES).get());

		options.addOption(Option.builder("c").longOpt("catalog").hasArg()
				.desc("lista de catalogos a copiar").numberOfArgs(Option.UNLIMITED_VALUES)
				.get());

		options.addOption(
				Option.builder("n").longOpt("databaseName").hasArg()
						.desc("Nombre de la base de datos de destino").get());

		options.addOption(Option.builder("a").longOpt("dialect").hasArg()
				.desc("Dialecto del script generado, puede ser postgre, mysql, hsql, h2 o sqlserver")
				.get());

		options.addOption(
				Option.builder("l").longOpt("ddl").optionalArg(true)
						.desc("indica que solo se creará el DDL").get());

		options.addOption(
				Option.builder("r").longOpt("dropTable").optionalArg(true)
						.desc("agrega comandos drop table").get());

		// Destino

		options.addOption(Option.builder("t").longOpt("stdio").optionalArg(true)
				.desc("escribe en la salida standard").get());

		options.addOption(Option.builder("f").longOpt("file").hasArg()
				.desc("nombre del archivo sql").get());

		options.addOption(Option.builder("e").longOpt("exec").optionalArg(true).desc(
				"indica que se debe ejecutar el script SQL indicado en file en vez de realizar un backup, cada línea se separa con ;\n")
				.get());

		// Base de datos destino

		options.addOption(
				Option.builder().longOpt("destdriver").hasArg()
						.desc("Clase java del driver jdbc de destino").get());

		options.addOption(Option.builder().longOpt("destjdbc").hasArg()
				.desc("jdbc connection string de destino").get());

		options.addOption(
				Option.builder().longOpt("destuid").hasArg()
						.desc("Nombre de usuario de la db de destino").get());

		options.addOption(Option.builder().longOpt("destpass").hasArg()
				.desc("contraseña de la db de destino").get());

		return options;
	}

	public static String getJarPath() {
		CodeSource codeSource = MainClass.class.getProtectionDomain().getCodeSource();

		String jarDir = "";
		try {
			File jarFile = new File(codeSource.getLocation().toURI().getPath());
			jarDir = jarFile.getParentFile().getPath();
		} catch (URISyntaxException ex) {
			java.util.logging.Logger.getLogger(MainClass.class.getName()).log(
					java.util.logging.Level.SEVERE,
					"Error buscando jar path", ex);
		}
		return jarDir;
	}

}
