package com.codecommitai.support;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Owns one private cluster per test JVM. Never accepts a datasource URL. */
final class DisposablePostgres {
    static final DisposablePostgres INSTANCE = start();
    final String password = UUID.randomUUID().toString();
    final String url;
    private final Path directory;
    private final Path data;
    private final String bin;
    private boolean running;

    private DisposablePostgres() throws Exception {
        bin = System.getenv().getOrDefault("TEST_PG_BIN",
                System.getProperty("os.name").startsWith("Windows") ? "C:/Program Files/PostgreSQL/18/bin" : "");
        directory = Files.createTempDirectory(Path.of("target").toAbsolutePath(), "pg-fixture-");
        data = directory.resolve("data");
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = socket.getLocalPort();
        }
        url = "jdbc:postgresql://127.0.0.1:" + port + "/postgres";
        try {
            Path pw = Files.writeString(directory.resolve("password"), password);
            command("initdb", "-D", data.toString(), "-U", "fixture", "--encoding=UTF8",
                    "--no-locale", "--auth=scram-sha-256", "--pwfile=" + pw);
            Files.delete(pw);
            // This private cluster is discarded after the suite. Disk durability is outside its test contract.
            Files.writeString(data.resolve("postgresql.conf"),
                    "\nunix_socket_directories = ''\nlog_error_verbosity = terse\nfsync = off\n",
                    java.nio.file.StandardOpenOption.APPEND);
            command("pg_ctl", "-D", data.toString(), "-l", directory.resolve("postgres.log").toString(),
                    "-o", "-h 127.0.0.1 -p " + port, "-w", "start");
            running = true;
            try (var connection = DriverManager.getConnection(url, "fixture", password);
                 var sql = connection.createStatement()) {
                sql.execute("CREATE EXTENSION vector");
            }
        } catch (Exception failure) {
            close();
            throw failure;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(this::close));
    }

    private static DisposablePostgres start() {
        try {
            return new DisposablePostgres();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot initialize the private PostgreSQL/pgvector test cluster", e);
        }
    }

    private void command(String name, String... args) throws Exception {
        var command = new ArrayList<String>();
        command.add(bin.isEmpty() ? name : Path.of(bin, name).toString());
        command.addAll(List.of(args));
        Path log = directory.resolve("command.log");
        var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IOException(name + " timed out");
        }
        if (process.exitValue() != 0) throw new IOException(name + " failed: " + Files.readString(log));
    }

    private void close() {
        try {
            if (running || Files.exists(data.resolve("postmaster.pid"))) command("pg_ctl", "-D", data.toString(), "-m", "fast", "-w", "stop");
            // Only this JVM's freshly generated directory; never follow symlinks.
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        } catch (Exception e) {
            System.err.println("Private test cluster cleanup incomplete: " + directory);
        }
    }
}
