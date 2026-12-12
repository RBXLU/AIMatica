package dev.aimatica.client;

import dev.aimatica.Json;
import dev.aimatica.client.ai.Provider;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

public final class ClientConfig {
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("aimatica.json");
    private static ClientConfig instance;

    public Provider provider = Provider.OPENAI;
    public Map<Provider, ProviderSettings> providers = new LinkedHashMap<>();
    public BuildSettings build = new BuildSettings();
    public int requestTimeoutSeconds = 600;
    public int maxOutputTokens = 64000;
    public int fixAttempts = 1;
    public int commandsPerTick = 20;
    public float hologramOpacity = 0.55f;
    public boolean hologramHideBuilt = true;

    public static ClientConfig get() {
        if (instance == null) instance = Json.load(PATH, ClientConfig.class, ClientConfig::new);
        return instance;
    }

    public static void save() {
        Json.save(PATH, get());
    }

    public ProviderSettings settings(Provider p) {
        return providers.computeIfAbsent(p, k -> new ProviderSettings(k.baseUrl, k.model));
    }

    public ProviderSettings settings() {
        return settings(provider);
    }

    public static Component label(Enum<?> value) {
        return Component.translatable("aimatica.option." + value.getDeclaringClass().getSimpleName().toLowerCase(Locale.ROOT) + "." + value.name().toLowerCase(Locale.ROOT));
    }

    public static String english(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    public static final class ProviderSettings {
        public String apiKey = "";
        public String baseUrl;
        public String model;

        public ProviderSettings(String baseUrl, String model) {
            this.baseUrl = baseUrl;
            this.model = model;
        }
    }

    public static final class BuildSettings {
        public String prompt = "";
        public StructureType type = StructureType.AUTO;
        public Style style = Style.AUTO;
        public Palette palette = Palette.AUTO;
        public String customPalette = "";
        public int width = 16;
        public int length = 16;
        public int height = 14;
        public Detail detail = Detail.MEDIUM;
        public boolean interior = true;
        public boolean clearArea = false;
        public Mode mode = Mode.HOLOGRAM;

        public BuildSettings copy() {
            return Json.GSON.fromJson(Json.GSON.toJson(this), BuildSettings.class);
        }
    }

    public enum StructureType { AUTO, HOUSE, MANSION, TOWER, CASTLE, TEMPLE, BRIDGE, WALL, GATE, SHIP, STATUE, TREE, FOUNTAIN, ARENA, FARM, MONUMENT }

    public enum Style { AUTO, MEDIEVAL, MODERN, FANTASY, JAPANESE, RUSTIC, NORDIC, DESERT, GOTHIC, STEAMPUNK, FUTURISTIC }

    public enum Detail { LOW, MEDIUM, HIGH }

    public enum Mode { INSTANT, HOLOGRAM }

    public enum Palette {
        AUTO(""),
        OAK_COBBLE("oak_planks, oak_log, stripped_oak_log, cobblestone, stone_bricks, spruce_stairs, glass_pane"),
        SPRUCE_STONE("spruce_planks, spruce_log, stone_bricks, mossy_stone_bricks, andesite, dark_oak_stairs"),
        DARK_OAK_DEEPSLATE("dark_oak_planks, dark_oak_log, deepslate_bricks, deepslate_tiles, polished_deepslate, blackstone"),
        BIRCH_SANDSTONE("birch_planks, birch_log, sandstone, cut_sandstone, smooth_sandstone, terracotta"),
        QUARTZ_GLASS("quartz_block, smooth_quartz, quartz_pillar, white_concrete, light_gray_concrete, glass, sea_lantern"),
        BLACKSTONE_GOLD("polished_blackstone_bricks, gilded_blackstone, gold_block, crimson_planks, soul_lantern"),
        CHERRY_CALCITE("cherry_planks, cherry_log, calcite, white_terracotta, pink_terracotta, bamboo_mosaic"),
        MANGROVE_MUD("mangrove_planks, mangrove_log, mud_bricks, packed_mud, bricks"),
        PRISMARINE("prismarine, prismarine_bricks, dark_prismarine, sea_lantern, glass"),
        CUSTOM("");

        public final String blocks;

        Palette(String blocks) {
            this.blocks = blocks;
        }
    }
}
