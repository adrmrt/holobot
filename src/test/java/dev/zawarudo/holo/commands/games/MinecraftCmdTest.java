package dev.zawarudo.holo.commands.games;

import dev.zawarudo.holo.modules.minecraft.MinecraftServer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftCmdTest {

    @Test
    void parseServer_hostOnly_usesDefaultPortAndNoName() {
        assertEquals(Optional.of(new MinecraftServer(1L, "", "play.example.com", 25565)),
            MinecraftCmd.parseServer(1L, "Play.Example.com", ""));
    }

    @Test
    void parseServer_hostPortAndName_lowercasesBoth() {
        assertEquals(Optional.of(new MinecraftServer(1L, "survival", "10.0.0.5", 25566)),
            MinecraftCmd.parseServer(1L, "10.0.0.5:25566", "Survival"));
    }

    @Test
    void parseServer_invalidAddress_isRejected() {
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com:abc", "").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com:0", "").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com:65536", "").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, ":25565", "").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play example.com", "").isEmpty());
    }

    @Test
    void parseServer_invalidOrReservedName_isRejected() {
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com", "list").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com", "Add").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com", "tps").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com", "two words").isEmpty());
        assertTrue(MinecraftCmd.parseServer(1L, "play.example.com", "a".repeat(33)).isEmpty());
    }

    @Test
    void defaultServer_onlyServer_isShownEvenWithAName() {
        MinecraftServer survival = server("survival");
        assertEquals(Optional.of(survival), MinecraftCmd.defaultServer(List.of(survival)));
    }

    @Test
    void defaultServer_severalServers_isTheUnnamedOne() {
        MinecraftServer unnamed = server("");
        assertEquals(Optional.of(unnamed), MinecraftCmd.defaultServer(List.of(unnamed, server("survival"))));
    }

    @Test
    void defaultServer_severalNamedServers_isNone() {
        assertTrue(MinecraftCmd.defaultServer(List.of(server("creative"), server("survival"))).isEmpty());
    }

    @Test
    void displayName_unnamedServer_isTheAddress() {
        assertEquals("play.example.com", server("").displayName());
        assertEquals("play.example.com:25566", new MinecraftServer(1L, "", "play.example.com", 25566).displayName());
    }

    @Test
    void stripColorCodes_legacyCodes_areRemoved() {
        assertEquals("TPS 20.0", MinecraftCmd.stripColorCodes("§aTPS §L20.0"));
    }

    @Test
    void extractMotd_colorCodesAndCenteringSpaces_areRemoved() {
        assertEquals("Hypixel Network [1.8]\nHOLIDAY SALE", MinecraftCmd.extractMotd(
            "§f      §aHypixel Network §c[1.8]\n§f   §c§lHOLIDAY SALE"));
        assertEquals("A Minecraft Server", MinecraftCmd.extractMotd("{\"text\":\"§aA Minecraft Server\"}"));
        assertEquals("", MinecraftCmd.extractMotd(null));
    }

    private static MinecraftServer server(String name) {
        return new MinecraftServer(1L, name, "play.example.com", 25565);
    }
}
