SELECT guild_id, name, host, port
FROM MinecraftServers
WHERE guild_id = ?
ORDER BY name;
