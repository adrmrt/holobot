package dev.zawarudo.holo.modules.minecraft;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Uses IP literals only, which {@link InetAddress#getByName(String)} parses without a DNS lookup.
 */
class MinecraftServerClientTest {

    @ParameterizedTest
    @ValueSource(strings = {"0.0.0.0", "127.0.0.1", "10.1.2.3", "172.17.0.1", "192.168.1.10", "169.254.169.254",
        "::1", "fe80::1", "fd00::1", "::ffff:127.0.0.1"})
    void isPublic_privateAddresses_areRefused(String ip) throws UnknownHostException {
        assertFalse(MinecraftServerClient.isPublic(InetAddress.getByName(ip)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "1.1.1.1", "2606:4700:4700::1111"})
    void isPublic_publicAddresses_areAllowed(String ip) throws UnknownHostException {
        assertTrue(MinecraftServerClient.isPublic(InetAddress.getByName(ip)));
    }
}
