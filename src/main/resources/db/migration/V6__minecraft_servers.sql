--- Minecraft servers that guilds configure for the mc command; an empty name marks a guild's unnamed server
CREATE TABLE MinecraftServers
(
    guild_id INTEGER NOT NULL,
    name     TEXT    NOT NULL,
    host     TEXT    NOT NULL,
    port     INTEGER NOT NULL,
    PRIMARY KEY (guild_id, name),
    FOREIGN KEY (guild_id) REFERENCES DiscordGuilds
);
