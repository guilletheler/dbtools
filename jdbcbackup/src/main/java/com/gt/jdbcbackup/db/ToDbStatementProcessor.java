package com.gt.jdbcbackup.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

public class ToDbStatementProcessor implements SqlStatementProcessor {

    private Connection conn;
    private final String flag = "";
    private boolean running = false;
    private boolean executing = false;
    private boolean error = false;
    private long runDelay = 1000;

    private ConcurrentLinkedQueue<String> statementQueue = new ConcurrentLinkedQueue<>();
    private Timer tickTimer;

    public ToDbStatementProcessor(Connection conn) {
        this.conn = conn;
        start();
    }

    @Override
    public void addStatement(String statement) {
        statementQueue.add(statement);
    }

    public void start() {
        synchronized (flag) {
            this.running = true;
        }
        tickTimer = new Timer(true);
        this.scheduleRun();
    }

    private void scheduleRun() {
        if (this.tickTimer != null) {
            this.tickTimer.schedule(new TimerTask() {
                @Override
                public void run() {
                    if (running) {
                        scheduleRun();
                    }
                }
            }, this.runDelay);
        }
    }

    private void execute() {
        if (!error && !executing) {
            synchronized (flag) {
                executing = true;
            }

            while (!this.statementQueue.isEmpty()) {
                var statement = statementQueue.poll();
                if (statement != null) {
                    try {
                        this.conn.createStatement().execute(statement);
                    } catch (SQLException e) {
                        Logger.getLogger(getClass().getName()).log(Level.SEVERE,
                                "Error executing statement " + statement, e);
                        this.error = true;
                        this.running = false;
                        this.executing = false;
                        throw new RuntimeException("error al ejecutar SQL", e);
                    }
                }
            }

            synchronized (flag) {
                executing = false;
            }
        }
    }

    @Override
    public void close() {
        synchronized (flag) {
            this.running = false;
        }
        this.execute();
    }

}
