package dev.zawarudo.holo.modules.minecraft;

import net.lenni0451.mcping.MCPing;
import net.lenni0451.mcping.ServerAddress;
import net.lenni0451.mcping.responses.MCPingResponse;

import java.io.UncheckedIOException;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Thin wrapper around MCPing to fetch a Java Edition server's status via Server List Ping.
 */
public class MinecraftServerClient {

    private static final int CONNECT_TIMEOUT_MS = 8_000;
    private static final int READ_TIMEOUT_MS = 8_000;
    private static final int PROTOCOL_VERSION = 763; // 1.20.1, servers reply with status regardless of match

    /**
     * Pings the given server and returns its status.
     * Follows the server's {@code _minecraft._tcp} SRV record like the game does.
     * Refuses servers in a private network, because any guild admin can configure the address
     * and must not reach the bot's own network through it.
     *
     * @throws IllegalArgumentException if the server resolves to a loopback, private or link-local address
     * @throws RuntimeException         if the server is unreachable or doesn't respond in time
     */
    public MCPingResponse ping(String host, int port) {
        ServerAddress address = ServerAddress.of(host, port, MinecraftServer.DEFAULT_PORT);
        address.resolve();
        requirePublic(address.getHost());

        MCPingResponse response = MCPing.pingModern(PROTOCOL_VERSION)
            .address(address)
            .noResolve()
            .timeout(CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS)
            .getSync();
        if (response == null) {
            throw new IllegalStateException("The ping to " + host + " was interrupted");
        }
        return response;
    }

    private static void requirePublic(String host) {
        InetAddress[] ips;
        try {
            ips = InetAddress.getAllByName(host);
        } catch (UnknownHostException ex) {
            throw new UncheckedIOException(ex);
        }
        for (InetAddress ip : ips) {
            if (!isPublic(ip)) {
                throw new IllegalArgumentException(host + " resolves to the non-public address " + ip.getHostAddress());
            }
        }
    }

    static boolean isPublic(InetAddress ip) {
        boolean uniqueLocalV6 = ip instanceof Inet6Address && (ip.getAddress()[0] & 0xfe) == 0xfc;
        return !(ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
            || ip.isSiteLocalAddress() || uniqueLocalV6);
    }
}
