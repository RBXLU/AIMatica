package dev.aimatica.build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.aimatica.client.ai.Prompts;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class PlanCompilerTest {
    private static PlanCompiler.Result result;

    @BeforeAll
    static void setup() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        result = PlanCompiler.compile(new String(Objects.requireNonNull(PlanCompilerTest.class.getResourceAsStream("/cottage.json")).readAllBytes(), StandardCharsets.UTF_8));
    }

    private static BlockState at(Structure s, int x, int y, int z) {
        return s.blocks().get(new BlockPos(x, y, z));
    }

    @Test
    void compilesShapesAndPalette() {
        Structure s = result.structure();
        assertEquals("Test Cottage", s.name());
        assertEquals(Blocks.COBBLESTONE, at(s, 4, 0, 3).getBlock());
        assertEquals(Blocks.OAK_LOG, at(s, 0, 2, 0).getBlock());
        assertEquals(Blocks.OAK_PLANKS, at(s, 3, 3, 0).getBlock());
        assertEquals(null, at(s, 4, 2, 3));
        assertEquals(Blocks.GLASS_PANE, at(s, 2, 2, 0).getBlock());
        assertEquals(Blocks.GLASS_PANE, at(s, 6, 2, 0).getBlock());
        assertEquals(Blocks.TORCH, at(s, 7, 1, 1).getBlock());
        assertEquals(new BlockPos(-1, 0, -1), s.min());
        assertEquals(new BlockPos(9, 9, 7), s.max());
    }

    @Test
    void roofStairsFaceTheRidge() {
        Structure s = result.structure();
        assertEquals(Direction.SOUTH, at(s, 0, 5, -1).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Direction.NORTH, at(s, 0, 5, 7).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Blocks.OAK_SLAB, at(s, 4, 9, 3).getBlock());
    }

    @Test
    void completesDoorsAndBeds() {
        Structure s = result.structure();
        assertEquals(DoubleBlockHalf.UPPER, at(s, 4, 2, 0).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF));
        assertEquals(BedPart.HEAD, at(s, 7, 1, 4).getValue(BlockStateProperties.BED_PART));
    }

    @Test
    void fixesTyposAndReportsBadOps() {
        assertEquals(Blocks.OAK_PLANKS, at(result.structure(), 1, 1, 5).getBlock());
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("oak_plank")));
        assertTrue(result.warnings().stream().anyMatch(w -> w.contains("teleport")));
    }

    @Test
    void transformKeepsBlocksAndFootprint() {
        Structure s = result.structure(), r = s.transform(Rotation.CLOCKWISE_90, Mirror.NONE);
        assertEquals(s.blocks().size(), r.blocks().size());
        assertEquals(s.size().getX(), r.size().getZ());
        assertEquals(s.min().getX(), r.min().getX());
        assertEquals(s.min().getZ(), r.min().getZ());
        assertEquals(s.blocks().size(), s.transform(Rotation.NONE, Mirror.FRONT_BACK).blocks().size());
    }

    @Test
    void promptExampleCompilesCleanly() {
        PlanCompiler.Result example = PlanCompiler.compile(Prompts.EXAMPLE);
        Structure s = example.structure();
        assertEquals(java.util.List.of(), example.warnings());
        assertEquals(new Vec3i(11, 9, 9), s.size());
        assertEquals(new BlockPos(0, 0, 0), s.min());
        assertEquals("white_terracotta", BuiltInRegistries.BLOCK.getKey(at(s, 1, 7, 4).getBlock()).getPath());
        assertEquals(at(s, 1, 1, 2), at(s, 9, 5, 2));
        assertEquals(Blocks.SPRUCE_LOG, at(s, 1, 4, 4).getBlock());
        assertEquals(null, at(s, 0, 5, 4));
        assertEquals(Direction.SOUTH, at(s, 0, 4, 0).getValue(BlockStateProperties.HORIZONTAL_FACING));
        assertEquals(Blocks.DARK_OAK_SLAB, at(s, 5, 8, 4).getBlock());
    }

    @Test
    void fixesRenamedBlocksAndKeepsLeaves() {
        PlanCompiler.Result r = PlanCompiler.compile("{\"ops\": [{\"op\": \"set\", \"pos\": [0,0,0], \"block\": \"minecraft:chain[axis=x]\"}, {\"op\": \"set\", \"pos\": [1,0,0], \"block\": \"oak_leaves\"}]}");
        assertEquals(java.util.List.of(), r.warnings());
        assertEquals(Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X), at(r.structure(), 0, 0, 0));
        assertTrue(at(r.structure(), 1, 0, 0).getValue(BlockStateProperties.PERSISTENT));
    }

    @Test
    void rejectsGarbage() {
        assertThrows(RuntimeException.class, () -> PlanCompiler.compile("I cannot build that"));
        assertThrows(RuntimeException.class, () -> PlanCompiler.compile("{\"ops\": []}"));
    }
}
