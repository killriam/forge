package forge.view;

import javax.swing.SwingUtilities;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Single-instance handoff for {@code gui ...} launches. An open Forge window listens on a loopback port and
 * notes the port and a random token in {@link #instanceFile()}. A later {@code gui ...} launch that finds that
 * window sends it its arguments instead of opening a second Forge; the open Forge reloads the deck folders and
 * starts the match (see {@link Main#runHandedOffLaunch(String[])}), and the launching process exits with the
 * code the open Forge reports: 0 with {@code Forge handoff: ...} on stdout and stderr when it took the launch
 * over, otherwise the same codes and stderr lines a fresh launch would give (3 = unknown card), plus
 * 2 = deck not found and 4 = the player kept the running match.
 *
 * <p>A file left behind by a Forge that crashed points at a port no Forge listens on; the connection fails and
 * the launch carries on as a normal start. Any program that answers on that port without the greeting is
 * ignored the same way.
 */
final class InstanceHandoff {
    private static final String HELLO = "FORGE-HANDOFF 1";
    private static final String ACCEPTED = "FORGE-HANDOFF 1 ACCEPTED";
    private static final int MAX_ARGS = 64;
    /** The open Forge may wait on the player (concede the running game?), so the result can take a while. */
    private static final int RESULT_TIMEOUT_MS = 10 * 60_000;

    private InstanceHandoff() {
    }

    /**
     * Where an open Forge notes its port and token. In the OS temp folder, which on Windows is per user and the
     * same folder other programs (the MaMo Connector) get from their own temp-dir call.
     */
    static Path instanceFile() {
        return Paths.get(System.getProperty("java.io.tmpdir"), "forge-gui-instance.txt");
    }

    /** Hands the launch to an open Forge and exits with its result; returns when no Forge is open. */
    static void handOffIfRunning(final String[] args) {
        final Path file = instanceFile();
        if (!Files.isRegularFile(file)) {
            return;
        }
        final String[] parts;
        try {
            parts = Files.readString(file, StandardCharsets.UTF_8).trim().split(" ");
        } catch (IOException | RuntimeException e) {
            return;
        }
        if (parts.length != 2) {
            return;
        }
        final int port;
        try {
            port = Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return;
        }

        final List<String> lines = new ArrayList<>();
        final int exitCode;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 1000);
            socket.setSoTimeout(5000);
            final Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            out.write(HELLO + "\n" + parts[1] + "\n" + args.length + "\n");
            for (final String arg : args) {
                out.write(URLEncoder.encode(arg, StandardCharsets.UTF_8) + "\n");
            }
            out.flush();
            final BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            if (!ACCEPTED.equals(in.readLine())) {
                return; // not a Forge that took the request (wrong token, another program on the port)
            }
            socket.setSoTimeout(RESULT_TIMEOUT_MS);
            final String code = in.readLine();
            if (code == null) {
                // The open Forge closed mid-way (it was exiting). Say so rather than open a second window unasked.
                System.err.println("Forge handoff failed: the open Forge closed before it answered");
                System.exit(1);
                return;
            }
            exitCode = Integer.parseInt(code.trim());
            String line;
            while ((line = in.readLine()) != null) {
                lines.add(line);
            }
        } catch (IOException | NumberFormatException e) {
            return; // no Forge listening (a stale file): start normally
        }

        for (final String line : lines) {
            if (exitCode == 0) {
                System.out.println(line);
            }
            System.err.println(line);
        }
        System.out.flush();
        System.err.flush();
        System.exit(exitCode);
    }

    /** Starts taking over later launches. Called once the main window is up. */
    static void startListening() {
        final ServerSocket server;
        final String token;
        try {
            server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
            final byte[] bytes = new byte[16];
            new SecureRandom().nextBytes(bytes);
            token = HexFormat.of().formatHex(bytes);
            final Path file = instanceFile();
            final String content = server.getLocalPort() + " " + token;
            Files.writeString(file, content, StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // Windows: the temp folder is the user's own already
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    // Only our own file: a Forge opened later may have replaced it with its port.
                    if (content.equals(Files.readString(file, StandardCharsets.UTF_8).trim())) {
                        Files.deleteIfExists(file);
                    }
                } catch (IOException | RuntimeException ignored) {
                    // a stale file is harmless, see the class comment
                }
            }, "Forge-Handoff-Cleanup"));
        } catch (IOException e) {
            System.err.println("[Handoff] Not taking over later launches: " + e.getMessage());
            return;
        }

        final Thread thread = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    serve(socket, token);
                } catch (IOException | RuntimeException e) {
                    System.err.println("[Handoff] " + e);
                }
            }
        }, "Forge-Handoff");
        thread.setDaemon(true);
        thread.start();
    }

    private static void serve(final Socket socket, final String token) throws IOException {
        socket.setSoTimeout(5000);
        final BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        if (!HELLO.equals(in.readLine())) {
            return;
        }
        final String sentToken = in.readLine();
        if (sentToken == null || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), sentToken.getBytes(StandardCharsets.UTF_8))) {
            return;
        }
        final int count;
        try {
            count = Integer.parseInt(String.valueOf(in.readLine()).trim());
        } catch (NumberFormatException e) {
            return;
        }
        if (count < 0 || count > MAX_ARGS) {
            return;
        }
        final String[] args = new String[count];
        for (int i = 0; i < count; i++) {
            final String line = in.readLine();
            if (line == null) {
                return;
            }
            args[i] = URLDecoder.decode(line, StandardCharsets.UTF_8);
        }

        final Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
        out.write(ACCEPTED + "\n");
        out.flush();
        System.err.println("[Handoff] Taking over a launch: " + String.join(" ", args));

        final Main.HandoffResult[] result = new Main.HandoffResult[1];
        try {
            SwingUtilities.invokeAndWait(() -> result[0] = Main.runHandedOffLaunch(args));
        } catch (Exception e) {
            final Throwable cause = e.getCause() != null ? e.getCause() : e;
            cause.printStackTrace();
            result[0] = new Main.HandoffResult(1, List.of("Forge handoff failed: " + cause));
        }
        out.write(result[0].exitCode + "\n");
        for (final String line : result[0].lines) {
            out.write(line.replace('\n', ' ') + "\n");
        }
        out.flush();
    }
}
