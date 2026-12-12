package dev.aimatica.server;

import dev.aimatica.Json;
import net.fabricmc.loader.api.FabricLoader;

public final class ServerConfig {
    public int blocksPerTick = 4000;
    public int maxBlocks = 262144;
    public int maxDistance = 512;
    public int undoHistory = 5;
    public boolean allowCreativeNonOps = true;

    private static ServerConfig instance;

    public static ServerConfig get() {
        if (instance == null) {
            instance = Json.load(FabricLoader.getInstance().getConfigDir().resolve("aimatica-server.json"), ServerConfig.class, ServerConfig::new);
        }
        return instance;
    }
}
