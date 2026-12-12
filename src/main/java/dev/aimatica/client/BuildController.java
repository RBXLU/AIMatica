package dev.aimatica.client;

import dev.aimatica.AIMatica;
import dev.aimatica.Json;
import dev.aimatica.build.PlanCompiler;
import dev.aimatica.build.Structure;
import dev.aimatica.client.ClientConfig.BuildSettings;
import dev.aimatica.client.ai.AiClient;
import dev.aimatica.client.ai.Prompts;
import dev.aimatica.client.ai.Provider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Mirror;

public final class BuildController {
    public static final Path BUILDS = FabricLoader.getInstance().getGameDir().resolve("aimatica").resolve("builds");

    private static volatile Component status;
    private static volatile boolean busy, cancelled;

    private record Generated(String json, PlanCompiler.Result result) {}

    public static boolean busy() {
        return busy;
    }

    public static Component status() {
        return status;
    }

    public static void cancel() {
        cancelled = true;
    }

    public static void generate(BuildSettings settings) {
        ClientConfig config = ClientConfig.get();
        Provider provider = config.provider;
        ClientConfig.ProviderSettings ps = config.settings();
        if (busy) {
            AIMaticaClient.say(Component.translatable("aimatica.msg.busy").withStyle(ChatFormatting.YELLOW));
            return;
        }
        if (provider.needsKey() && ps.apiKey.isBlank()) {
            AIMaticaClient.say(Component.translatable("aimatica.msg.no_key", provider.title).withStyle(ChatFormatting.RED));
            return;
        }
        BuildSettings snapshot = settings.copy();
        busy = true;
        cancelled = false;
        status = Component.translatable("aimatica.status.waiting", provider.title, ps.model);
        CompletableFuture.supplyAsync(() -> run(provider, ps, snapshot)).whenComplete((generated, error) -> Minecraft.getInstance().execute(() -> {
            busy = false;
            status = null;
            if (error != null) fail(error);
            else finish(generated, snapshot);
        }));
    }

    private static Generated run(Provider provider, ClientConfig.ProviderSettings ps, BuildSettings settings) {
        List<AiClient.Message> messages = new ArrayList<>(List.of(new AiClient.Message("user", Prompts.user(settings))));
        for (int attempt = 0; ; attempt++) {
            String text = AiClient.complete(provider, ps, Prompts.SYSTEM, messages,
                chars -> status = Component.translatable("aimatica.status.generating", provider.title, chars), () -> cancelled);
            try {
                return new Generated(Json.GSON.toJson(PlanCompiler.extractJson(text)), PlanCompiler.compile(text));
            } catch (RuntimeException e) {
                if (attempt >= ClientConfig.get().fixAttempts) throw new AiClient.AiException(e.getMessage());
                messages.add(new AiClient.Message("assistant", text));
                messages.add(new AiClient.Message("user", Prompts.fix(e.getMessage())));
                status = Component.translatable("aimatica.status.fixing");
            }
        }
    }

    private static void fail(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
        if (cause instanceof CancellationException) {
            AIMaticaClient.say(Component.translatable("aimatica.msg.cancelled").withStyle(ChatFormatting.YELLOW));
            return;
        }
        AIMatica.LOG.warn("Generation failed", cause);
        AIMaticaClient.say(Component.translatable("aimatica.msg.failed", String.valueOf(cause.getMessage())).withStyle(ChatFormatting.RED));
    }

    private static void finish(Generated generated, BuildSettings settings) {
        if (Minecraft.getInstance().player == null) return;
        PlanCompiler.Result result = generated.result();
        String file = save(result.structure().name(), generated.json());
        AIMaticaClient.say(Component.translatable("aimatica.msg.generated", result.structure().name(), result.structure().solidCount(), file).withStyle(ChatFormatting.GREEN));
        result.warnings().stream().limit(3).forEach(w -> AIMaticaClient.say(Component.literal(w).withStyle(ChatFormatting.GOLD)));
        if (settings.mode == ClientConfig.Mode.INSTANT) {
            Structure structure = result.structure().transform(Placer.facingPlayer(), Mirror.NONE);
            Placer.place(structure, Placer.originFor(structure), settings.clearArea);
        } else {
            Hologram.show(result.structure());
            AIMaticaClient.say(Component.translatable("aimatica.msg.hologram_help").withStyle(ChatFormatting.GRAY));
        }
    }

    private static String save(String name, String json) {
        String slug = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9а-яё]+", "_").replaceAll("^_|_$", "");
        String file = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + (slug.isEmpty() ? "" : "-" + slug);
        try {
            Files.createDirectories(BUILDS);
            Files.writeString(BUILDS.resolve(file + ".json"), json);
        } catch (IOException e) {
            AIMatica.LOG.warn("Failed to save build", e);
        }
        return file;
    }

    public static List<String> savedBuilds() {
        try (Stream<Path> files = Files.list(BUILDS)) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).map(n -> n.substring(0, n.length() - 5)).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    public static void load(String name) {
        try {
            PlanCompiler.Result result = PlanCompiler.compile(Files.readString(BUILDS.resolve(name + ".json")));
            Hologram.show(result.structure());
            AIMaticaClient.say(Component.translatable("aimatica.msg.loaded", result.structure().name(), result.structure().solidCount()).withStyle(ChatFormatting.GREEN));
        } catch (IOException | RuntimeException e) {
            AIMaticaClient.say(Component.translatable("aimatica.msg.failed", String.valueOf(e.getMessage())).withStyle(ChatFormatting.RED));
        }
    }
}
