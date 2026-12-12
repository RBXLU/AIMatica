package dev.aimatica.gametest;

import dev.aimatica.build.PlanCompiler;
import dev.aimatica.build.Structure;
import dev.aimatica.client.Hologram;
import dev.aimatica.client.ai.Prompts;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;

public class AIMaticaClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder()
                .adjustSettings(s -> s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE))
                .create()) {
            world.getServer().runCommand("setblock 0 -53 -18 stone");
            world.getServer().runCommand("tp @a 0 -52 -18 0 25");
            world.getConnection().waitForChunksRender();
            Structure plan = PlanCompiler.compile(Prompts.EXAMPLE).structure();
            context.runOnClient(mc -> Hologram.show(plan));
            context.waitTicks(20);
            context.takeScreenshot("aimatica-hologram");
            Structure view = context.computeOnClient(mc -> Hologram.get().view());
            BlockPos origin = context.computeOnClient(mc -> Hologram.get().origin);
            context.runOnClient(mc -> Hologram.get().paste());
            world.getServer().waitFor(server -> view.blocks().entrySet().stream()
                .allMatch(e -> server.overworld().getBlockState(origin.offset(e.getKey())).getBlock() == e.getValue().getBlock()), 200);
            context.waitTicks(20);
            context.takeScreenshot("aimatica-built");
            world.getServer().runCommand("setblock 20 -56 6 stone");
            world.getServer().runCommand("tp @a 20 -55 6 90 10");
            context.waitTicks(20);
            context.takeScreenshot("aimatica-built-side");
        }
    }
}
