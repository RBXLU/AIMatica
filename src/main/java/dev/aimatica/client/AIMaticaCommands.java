package dev.aimatica.client;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

public final class AIMaticaCommands {
    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(literal("aimatica")
            .executes(c -> run(AIMaticaClient::openMenuLater))
            .then(literal("build").then(argument("prompt", StringArgumentType.greedyString()).executes(c -> {
                ClientConfig.BuildSettings settings = ClientConfig.get().build.copy();
                settings.prompt = StringArgumentType.getString(c, "prompt");
                return run(() -> BuildController.generate(settings));
            })))
            .then(literal("stop").executes(c -> run(BuildController::cancel)))
            .then(literal("paste").executes(c -> hologram(Hologram::paste)))
            .then(literal("rotate").executes(c -> hologram(Hologram::rotate)))
            .then(literal("mirror").executes(c -> hologram(Hologram::mirror)))
            .then(literal("cancel").executes(c -> hologram(h -> Hologram.clear())))
            .then(literal("materials").executes(c -> hologram(AIMaticaCommands::materials)))
            .then(literal("undo").executes(c -> run(Placer::undo)))
            .then(literal("load").then(argument("name", StringArgumentType.greedyString())
                .suggests((c, b) -> SuggestionContext.suggest(BuildController.savedBuilds(), b))
                .executes(c -> run(() -> BuildController.load(StringArgumentType.getString(c, "name")))))));
    }

    private static int run(Runnable action) {
        action.run();
        return 1;
    }

    private static int hologram(Consumer<Hologram> action) {
        Hologram hologram = Hologram.get();
        if (hologram == null) AIMaticaClient.say(Component.translatable("aimatica.msg.no_hologram").withStyle(ChatFormatting.YELLOW));
        else action.accept(hologram);
        return 1;
    }

    private static void materials(Hologram h) {
        var level = Minecraft.getInstance().level;
        Map<Block, Integer> left = h.view().materials((p, s) -> level.getBlockState(h.origin.offset(p)) != s);
        AIMaticaClient.say(Component.translatable("aimatica.msg.materials", left.values().stream().mapToInt(Integer::intValue).sum()));
        left.entrySet().stream()
            .sorted(Map.Entry.<Block, Integer>comparingByValue().reversed())
            .limit(30)
            .forEach(e -> AIMaticaClient.say(Component.literal(e.getValue() + " × ").append(e.getKey().getName()).withStyle(ChatFormatting.GRAY)));
    }
}
