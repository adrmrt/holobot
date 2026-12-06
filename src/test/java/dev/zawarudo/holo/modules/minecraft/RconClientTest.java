package dev.zawarudo.holo.modules.minecraft;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs the client against a fake RCON server on the loopback interface, so the tests stay offline.
 */
class RconClientTest {

    private static final String PASSWORD = "secret";
    private static final int TYPE_AUTH = 3;
    private static final int TYPE_COMMAND = 2;

    private final RconClient client = new RconClient();

    @Test
    void sendCommand_correctPassword_returnsTheCommandOutput() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Future<String> received = serve(server);

            assertEquals("TPS: 20.0", client.sendCommand("127.0.0.1", server.getLocalPort(), PASSWORD, "spark tps"));
            assertEquals(TYPE_COMMAND + ":spark tps", received.get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void sendCommand_wrongPassword_fails() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            serve(server);

            assertThrows(IOException.class,
                () -> client.sendCommand("127.0.0.1", server.getLocalPort(), "wrong", "spark tps"));
        }
    }

    @Test
    void sendCommand_malformedPacketLength_fails() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            CompletableFuture.runAsync(() -> {
                try (Socket socket = server.accept()) {
                    socket.getOutputStream().write(new byte[]{-5, -1, -1, -1});
                    socket.getOutputStream().flush();
                    socket.getInputStream().readAllBytes();
                } catch (IOException ex) {
                    throw new UncheckedIOException(ex);
                }
            });

            assertThrows(IOException.class,
                () -> client.sendCommand("127.0.0.1", server.getLocalPort(), PASSWORD, "spark tps"));
        }
    }

    /**
     * Accepts one connection and answers like a Minecraft server. Returns the type and text of the command it got.
     */
    private static Future<String> serve(ServerSocket server) {
        return CompletableFuture.supplyAsync(() -> {
            try (Socket socket = server.accept()) {
                InputStream in = socket.getInputStream();
                OutputStream out = socket.getOutputStream();

                Packet auth = read(in);
                if (auth.type() != TYPE_AUTH || !PASSWORD.equals(auth.body())) {
                    write(out, -1, TYPE_COMMAND, "");
                    return null;
                }
                write(out, auth.id(), TYPE_COMMAND, "");

                Packet command = read(in);
                write(out, command.id(), 0, "TPS: 20.0");
                return command.type() + ":" + command.body();
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        });
    }

    private static Packet read(InputStream in) throws IOException {
        int length = ByteBuffer.wrap(in.readNBytes(4)).order(ByteOrder.LITTLE_ENDIAN).getInt();
        ByteBuffer buffer = ByteBuffer.wrap(in.readNBytes(length)).order(ByteOrder.LITTLE_ENDIAN);
        int id = buffer.getInt();
        int type = buffer.getInt();
        byte[] body = new byte[length - 10];
        buffer.get(body);
        return new Packet(id, type, new String(body, StandardCharsets.UTF_8));
    }

    private static void write(OutputStream out, int id, int type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        out.write(ByteBuffer.allocate(14 + bytes.length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(10 + bytes.length).putInt(id).putInt(type).put(bytes).put((byte) 0).put((byte) 0).array());
        out.flush();
    }

    private record Packet(int id, int type, String body) {
    }
}
