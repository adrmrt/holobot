package dev.zawarudo.holo.database.dao;

import dev.zawarudo.holo.database.Database;
import dev.zawarudo.holo.database.SQLManager;
import dev.zawarudo.holo.modules.minecraft.MinecraftServer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class MinecraftServerDao {

    private final SQLManager sql;

    public MinecraftServerDao(SQLManager sql) {
        this.sql = sql;
    }

    /**
     * Returns the guild's servers sorted by name, so the unnamed server comes first.
     */
    public List<MinecraftServer> findByGuild(long guildId) throws SQLException {
        String stmt = sql.getStatement("minecraft/select-minecraft-servers-by-guild");

        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(stmt)) {
            ps.setLong(1, guildId);
            try (ResultSet rs = ps.executeQuery()) {
                List<MinecraftServer> servers = new ArrayList<>();
                while (rs.next()) {
                    servers.add(new MinecraftServer(
                        rs.getLong("guild_id"),
                        rs.getString("name"),
                        rs.getString("host"),
                        rs.getInt("port")
                    ));
                }
                return servers;
            }
        }
    }

    /**
     * Adds the server. Returns {@code false} if the guild already has a server with the same name.
     */
    public boolean insert(MinecraftServer server) throws SQLException {
        String stmt = sql.getStatement("minecraft/insert-minecraft-server");

        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(stmt)) {
            ps.setLong(1, server.guildId());
            ps.setString(2, server.name());
            ps.setString(3, server.host());
            ps.setInt(4, server.port());
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Removes the guild's server with the given name. Returns {@code false} if there was none.
     */
    public boolean delete(long guildId, String name) throws SQLException {
        String stmt = sql.getStatement("minecraft/delete-minecraft-server");

        try (Connection conn = Database.getConnection();
             PreparedStatement ps = conn.prepareStatement(stmt)) {
            ps.setLong(1, guildId);
            ps.setString(2, name);
            return ps.executeUpdate() == 1;
        }
    }
}
