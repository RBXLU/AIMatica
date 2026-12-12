package dev.aimatica;

import dev.aimatica.net.PlacePayload;
import dev.aimatica.net.UndoPayload;
import dev.aimatica.server.BuildQueue;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AIMatica implements ModInitializer {
    public static final String MOD_ID = "aimatica";
    public static final Logger LOG = LoggerFactory.getLogger("AIMatica");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.serverboundPlay().registerLarge(PlacePayload.TYPE, PlacePayload.CODEC, PlacePayload.MAX_BYTES);
        PayloadTypeRegistry.serverboundPlay().register(UndoPayload.TYPE, UndoPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(PlacePayload.TYPE, (payload, ctx) -> BuildQueue.submit(ctx.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(UndoPayload.TYPE, (payload, ctx) -> BuildQueue.undo(ctx.player()));
        ServerTickEvents.END_SERVER_TICK.register(server -> BuildQueue.tick());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> BuildQueue.clear());
    }
}
