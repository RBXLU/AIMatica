package dev.aimatica.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class PlanCompiler {
    public static final int MAX_BLOCKS = 1 << 18;
    private static final int MAX_COORD = 512;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final Map<String, String> RENAMED = Map.of("grass", "short_grass", "chain", "iron_chain", "grass_path", "dirt_path");

    private final Map<String, BlockState> palette = new HashMap<>();
    private final Map<String, BlockState> parsed = new HashMap<>();
    private final Map<BlockPos, BlockState> blocks = new HashMap<>();
    private final Set<String> warnings = new LinkedHashSet<>();
    private int ox, oy, oz;

    public record Result(Structure structure, List<String> warnings) {}

    public static Result compile(String text) {
        JsonObject root = extractJson(text);
        PlanCompiler compiler = new PlanCompiler();
        if (root.has("palette")) {
            root.getAsJsonObject("palette").entrySet().forEach(e -> compiler.palette.put(e.getKey(), compiler.state(e.getValue().getAsString())));
        }
        if (!root.has("ops")) throw new IllegalArgumentException("plan has no \"ops\" array");
        compiler.run(root.getAsJsonArray("ops"));
        compiler.completeMultiBlocks();
        Structure structure = Structure.of(root.has("name") ? root.get("name").getAsString() : "AI build", compiler.blocks);
        if (structure.solidCount() == 0) throw new IllegalArgumentException("plan produced no blocks");
        return new Result(structure, new ArrayList<>(compiler.warnings));
    }

    public static JsonObject extractJson(String text) {
        int start = text.indexOf('{'), end = text.lastIndexOf('}');
        if (start < 0 || end <= start) throw new IllegalArgumentException("response contains no JSON object");
        JsonReader reader = new JsonReader(new StringReader(text.substring(start, end + 1)));
        reader.setStrictness(Strictness.LENIENT);
        return JsonParser.parseReader(reader).getAsJsonObject();
    }

    private void run(JsonArray ops) {
        for (JsonElement element : ops) {
            if (blocks.size() >= MAX_BLOCKS) {
                warnings.add("block limit " + MAX_BLOCKS + " reached, remaining ops skipped");
                return;
            }
            try {
                op(element.getAsJsonObject());
            } catch (RuntimeException e) {
                warnings.add("skipped op " + element + ": " + e.getMessage());
            }
        }
    }

    private void op(JsonObject o) {
        String op = o.get("op").getAsString().toLowerCase(Locale.ROOT);
        switch (op) {
            case "fill", "box" -> { BlockState s = block(o, "block"); box(o, (x, y, z, ex, ey, ez) -> put(x, y, z, s)); }
            case "hollow" -> { BlockState s = block(o, "block"); box(o, (x, y, z, ex, ey, ez) -> { if (ex || ey || ez) put(x, y, z, s); }); }
            case "walls" -> { BlockState s = block(o, "block"); box(o, (x, y, z, ex, ey, ez) -> { if (ex || ez) put(x, y, z, s); }); }
            case "outline", "frame" -> { BlockState s = block(o, "block"); box(o, (x, y, z, ex, ey, ez) -> { if ((ex ? 1 : 0) + (ey ? 1 : 0) + (ez ? 1 : 0) >= 2) put(x, y, z, s); }); }
            case "clear" -> box(o, (x, y, z, ex, ey, ez) -> put(x, y, z, AIR));
            case "replace" -> {
                Block target = block(o, "target").getBlock();
                BlockState s = block(o, "block");
                box(o, (x, y, z, ex, ey, ez) -> {
                    BlockState current = blocks.get(new BlockPos(x + ox, y + oy, z + oz));
                    if (current != null && current.getBlock() == target) put(x, y, z, s);
                });
            }
            case "set" -> {
                BlockState s = block(o, "block");
                if (o.has("positions")) o.getAsJsonArray("positions").forEach(p -> put(vec(p.getAsJsonArray()), s));
                else put(vec(o, "pos"), s);
            }
            case "line" -> line(vec(o, "from"), vec(o, "to"), block(o, "block"));
            case "cylinder" -> cylinder(o);
            case "sphere", "dome" -> sphere(o, op.equals("dome") ? "top" : str(o, "half", "full"));
            case "roof" -> roof(o);
            case "layer" -> layer(o);
            case "repeat" -> repeat(o);
            default -> throw new IllegalArgumentException("unknown op '" + op + "'");
        }
    }

    private interface BoxVisitor {
        void visit(int x, int y, int z, boolean edgeX, boolean edgeY, boolean edgeZ);
    }

    private void box(JsonObject o, BoxVisitor visitor) {
        int[] a = vec(o, "from"), b = vec(o, "to");
        int x0 = Math.min(a[0], b[0]), x1 = Math.max(a[0], b[0]);
        int y0 = Math.min(a[1], b[1]), y1 = Math.max(a[1], b[1]);
        int z0 = Math.min(a[2], b[2]), z1 = Math.max(a[2], b[2]);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MAX_BLOCKS) throw new IllegalArgumentException("box too large");
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++)
                    visitor.visit(x, y, z, x == x0 || x == x1, y == y0 || y == y1, z == z0 || z == z1);
    }

    private void line(int[] a, int[] b, BlockState s) {
        int steps = Math.max(Math.abs(b[0] - a[0]), Math.max(Math.abs(b[1] - a[1]), Math.abs(b[2] - a[2])));
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : (double) i / steps;
            put((int) Math.round(a[0] + (b[0] - a[0]) * t), (int) Math.round(a[1] + (b[1] - a[1]) * t), (int) Math.round(a[2] + (b[2] - a[2]) * t), s);
        }
    }

    private void cylinder(JsonObject o) {
        int[] c = vec(o, "center");
        double r = o.get("radius").getAsDouble();
        int height = o.has("height") ? o.get("height").getAsInt() : 1, R = (int) Math.ceil(r);
        boolean hollow = o.has("hollow") && o.get("hollow").getAsBoolean();
        String axis = str(o, "axis", "y");
        BlockState s = block(o, "block");
        for (int w = 0; w < height; w++)
            for (int u = -R; u <= R; u++)
                for (int v = -R; v <= R; v++) {
                    if (!inRing(u * u + v * v, r, hollow)) continue;
                    switch (axis) {
                        case "x" -> put(c[0] + w, c[1] + u, c[2] + v, s);
                        case "z" -> put(c[0] + u, c[1] + v, c[2] + w, s);
                        default -> put(c[0] + u, c[1] + w, c[2] + v, s);
                    }
                }
    }

    private void sphere(JsonObject o, String half) {
        int[] c = vec(o, "center");
        double r = o.get("radius").getAsDouble();
        int R = (int) Math.ceil(r);
        boolean hollow = o.has("hollow") && o.get("hollow").getAsBoolean();
        BlockState s = block(o, "block");
        for (int dx = -R; dx <= R; dx++)
            for (int dy = half.equals("top") ? 0 : -R; dy <= (half.equals("bottom") ? 0 : R); dy++)
                for (int dz = -R; dz <= R; dz++)
                    if (inRing(dx * dx + dy * dy + dz * dz, r, hollow)) put(c[0] + dx, c[1] + dy, c[2] + dz, s);
    }

    private static boolean inRing(int d2, double r, boolean hollow) {
        return d2 <= (r + 0.5) * (r + 0.5) && (!hollow || d2 > (r - 0.5) * (r - 0.5));
    }

    private void roof(JsonObject o) {
        int[] a = vec(o, "from"), b = vec(o, "to");
        int h = o.has("overhang") ? o.get("overhang").getAsInt() : 0;
        int wx0 = Math.min(a[0], b[0]), wx1 = Math.max(a[0], b[0]), wz0 = Math.min(a[2], b[2]), wz1 = Math.max(a[2], b[2]);
        int x0 = wx0 - h, x1 = wx1 + h, z0 = wz0 - h, z1 = wz1 + h;
        BlockState s = block(o, "block"), top = o.has("top") ? block(o, "top") : s, gable = o.has("gable") ? block(o, "gable") : null;
        String style = str(o, "style", "gable_x");
        for (int k = 0; ; k++) {
            int ax = x0 + k, bx = x1 - k, az = z0 + k, bz = z1 - k, y = a[1] + k;
            switch (style) {
                case "gable_z" -> {
                    if (ax > bx) return;
                    for (int z = z0; z <= z1; z++) {
                        if (ax == bx) put(ax, y, z, top);
                        else { put(ax, y, z, facing(s, Direction.EAST)); put(bx, y, z, facing(s, Direction.WEST)); }
                    }
                    if (gable != null) for (int x = Math.max(ax + 1, wx0); x <= Math.min(bx - 1, wx1); x++) { putIfEmpty(x, y, wz0, gable); putIfEmpty(x, y, wz1, gable); }
                }
                case "pyramid", "hip" -> {
                    if (ax > bx || az > bz) return;
                    if (ax == bx || az == bz) {
                        for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) put(x, y, z, top);
                        return;
                    }
                    for (int x = ax; x <= bx; x++) { put(x, y, az, facing(s, Direction.SOUTH)); put(x, y, bz, facing(s, Direction.NORTH)); }
                    for (int z = az + 1; z < bz; z++) { put(ax, y, z, facing(s, Direction.EAST)); put(bx, y, z, facing(s, Direction.WEST)); }
                }
                default -> {
                    if (az > bz) return;
                    for (int x = x0; x <= x1; x++) {
                        if (az == bz) put(x, y, az, top);
                        else { put(x, y, az, facing(s, Direction.SOUTH)); put(x, y, bz, facing(s, Direction.NORTH)); }
                    }
                    if (gable != null) for (int z = Math.max(az + 1, wz0); z <= Math.min(bz - 1, wz1); z++) { putIfEmpty(wx0, y, z, gable); putIfEmpty(wx1, y, z, gable); }
                }
            }
        }
    }

    private void layer(JsonObject o) {
        int y = o.get("y").getAsInt(), x0 = o.has("x") ? o.get("x").getAsInt() : 0, z0 = o.has("z") ? o.get("z").getAsInt() : 0;
        JsonArray rows = o.getAsJsonArray("rows");
        for (int r = 0; r < rows.size(); r++) {
            String row = rows.get(r).getAsString();
            for (int c = 0; c < row.length(); c++) {
                char ch = row.charAt(c);
                if (ch != '.' && ch != ' ') put(x0 + c, y, z0 + r, ch == '_' ? AIR : state(String.valueOf(ch)));
            }
        }
    }

    private void repeat(JsonObject o) {
        int times = Math.min(o.get("times").getAsInt(), 256), sx = ox, sy = oy, sz = oz;
        int[] d = vec(o, "offset");
        for (int i = 0; i < times; i++) {
            ox = sx + d[0] * i; oy = sy + d[1] * i; oz = sz + d[2] * i;
            run(o.getAsJsonArray("ops"));
        }
        ox = sx; oy = sy; oz = sz;
    }

    private void completeMultiBlocks() {
        for (Map.Entry<BlockPos, BlockState> e : List.copyOf(blocks.entrySet())) {
            BlockState s = e.getValue();
            if (s.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.LOWER) {
                blocks.put(e.getKey().above(), s.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
            } else if (s.getOptionalValue(BlockStateProperties.BED_PART).orElse(null) == BedPart.FOOT) {
                blocks.put(e.getKey().relative(s.getValue(BlockStateProperties.HORIZONTAL_FACING)), s.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
            }
        }
    }

    private static BlockState facing(BlockState s, Direction d) {
        return s.trySetValue(BlockStateProperties.HORIZONTAL_FACING, d);
    }

    private void putIfEmpty(int x, int y, int z, BlockState s) {
        if (!blocks.containsKey(new BlockPos(x + ox, y + oy, z + oz))) put(x, y, z, s);
    }

    private void put(int[] p, BlockState s) {
        put(p[0], p[1], p[2], s);
    }

    private void put(int x, int y, int z, BlockState s) {
        x += ox; y += oy; z += oz;
        if (Math.abs(x) > MAX_COORD || Math.abs(y) > MAX_COORD || Math.abs(z) > MAX_COORD) {
            warnings.add("coordinates outside ±" + MAX_COORD + " ignored");
            return;
        }
        if (blocks.size() < MAX_BLOCKS || blocks.containsKey(new BlockPos(x, y, z))) blocks.put(new BlockPos(x, y, z), s);
    }

    private static int[] vec(JsonObject o, String key) {
        if (!o.has(key)) throw new IllegalArgumentException("missing \"" + key + "\"");
        return vec(o.getAsJsonArray(key));
    }

    private static int[] vec(JsonArray a) {
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()};
    }

    private static String str(JsonObject o, String key, String fallback) {
        return o.has(key) ? o.get(key).getAsString().toLowerCase(Locale.ROOT) : fallback;
    }

    private BlockState block(JsonObject o, String key) {
        if (!o.has(key)) throw new IllegalArgumentException("missing \"" + key + "\"");
        return state(o.get(key).getAsString());
    }

    private BlockState state(String ref) {
        BlockState fromPalette = palette.get(ref);
        return fromPalette != null ? fromPalette : parsed.computeIfAbsent(ref.trim().toLowerCase(Locale.ROOT), this::parse);
    }

    private BlockState parse(String ref) {
        String id = ref.contains("[") ? ref.substring(0, ref.indexOf('[')) : ref;
        String renamed = RENAMED.get(id.substring(id.indexOf(':') + 1));
        if (renamed != null) {
            ref = renamed + ref.substring(id.length());
            id = renamed;
        }
        BlockState state;
        try {
            state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, ref, false).blockState();
        } catch (CommandSyntaxException e) {
            Block exact = BuiltInRegistries.BLOCK.getOptional(Identifier.tryParse(id)).orElse(null);
            Block block = exact != null ? exact : nearest(id);
            warnings.add(exact != null ? "invalid properties in '" + ref + "', defaults used" : "unknown block '" + ref + "' replaced with " + BuiltInRegistries.BLOCK.getKey(block));
            state = block.defaultBlockState();
        }
        return state.trySetValue(BlockStateProperties.PERSISTENT, true);
    }

    private static Block nearest(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        return BuiltInRegistries.BLOCK.keySet().stream()
            .min(Comparator.comparingInt((Identifier k) -> distance(path, k.getPath())).thenComparingInt(k -> k.getPath().length()))
            .map(BuiltInRegistries.BLOCK::getValue)
            .orElse(Blocks.STONE);
    }

    private static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                cur[j] = Math.min(Math.min(cur[j - 1], prev[j]) + 1, prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
