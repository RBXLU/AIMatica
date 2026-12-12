package dev.aimatica.build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public record Structure(String name, Map<BlockPos, BlockState> blocks, BlockPos min, BlockPos max) {
    public static Structure of(String name, Map<BlockPos, BlockState> blocks) {
        if (blocks.isEmpty()) return new Structure(name, blocks, BlockPos.ZERO, BlockPos.ZERO);
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : blocks.keySet()) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        return new Structure(name, blocks, new BlockPos(x0, y0, z0), new BlockPos(x1, y1, z1));
    }

    public Vec3i size() {
        return max.subtract(min).offset(1, 1, 1);
    }

    public long solidCount() {
        return blocks.values().stream().filter(s -> !s.isAir()).count();
    }

    public Structure transform(Rotation rotation, Mirror mirror) {
        if (rotation == Rotation.NONE && mirror == Mirror.NONE) return this;
        List<BlockPos> positions = new ArrayList<>(blocks.size());
        List<BlockState> states = new ArrayList<>(blocks.size());
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockPos p = e.getKey();
            p = switch (mirror) {
                case LEFT_RIGHT -> new BlockPos(p.getX(), p.getY(), -p.getZ());
                case FRONT_BACK -> new BlockPos(-p.getX(), p.getY(), p.getZ());
                default -> p;
            };
            p = p.rotate(rotation);
            positions.add(p);
            states.add(e.getValue().mirror(mirror).rotate(rotation));
            minX = Math.min(minX, p.getX());
            minZ = Math.min(minZ, p.getZ());
        }
        Map<BlockPos, BlockState> out = new HashMap<>(blocks.size());
        for (int i = 0; i < positions.size(); i++) {
            out.put(positions.get(i).offset(min.getX() - minX, 0, min.getZ() - minZ), states.get(i));
        }
        return of(name, out);
    }

    public Map<Block, Integer> materials(BiPredicate<BlockPos, BlockState> include) {
        Map<Block, Integer> counts = new LinkedHashMap<>();
        blocks.forEach((p, s) -> {
            if (!s.isAir() && !isSecondaryPart(s) && include.test(p, s)) counts.merge(s.getBlock(), 1, Integer::sum);
        });
        return counts;
    }

    private static boolean isSecondaryPart(BlockState s) {
        return s.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER
            || s.getOptionalValue(BlockStateProperties.BED_PART).orElse(null) == BedPart.HEAD;
    }
}
