package dev.aimatica.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.aimatica.AIMatica;
import dev.aimatica.client.gui.BuildScreen;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public class AIMaticaClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(AIMatica.id("main"));
    static final KeyMapping MENU = key("menu", InputConstants.KEY_B);
    static final KeyMapping PASTE = key("paste", InputConstants.KEY_V);
    static final KeyMapping ROTATE = key("rotate", InputConstants.KEY_R);
    static final KeyMapping MIRROR = key("mirror", InputConstants.KEY_M);
    static final KeyMapping FOLLOW = key("follow", InputConstants.KEY_G);
    static final KeyMapping REMOVE = key("remove", InputConstants.KEY_DELETE);
    static final KeyMapping UNDO = key("undo", InputConstants.UNKNOWN.getValue());
    static final KeyMapping FORWARD = key("forward", InputConstants.KEY_UP);
    static final KeyMapping BACK = key("back", InputConstants.KEY_DOWN);
    static final KeyMapping LEFT = key("left", InputConstants.KEY_LEFT);
    static final KeyMapping RIGHT = key("right", InputConstants.KEY_RIGHT);
    static final KeyMapping UP = key("up", InputConstants.KEY_PAGEUP);
    static final KeyMapping DOWN = key("down", InputConstants.KEY_PAGEDOWN);
    private static boolean openMenu;

    @Override
    public void onInitializeClient() {
        ClientConfig.get();
        ClientTickEvents.END_CLIENT_TICK.register(AIMaticaClient::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(HologramRenderer::submit);
        HudElementRegistry.addLast(AIMatica.id("status"), AIMaticaClient::hud);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> AIMaticaCommands.register(dispatcher));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> Hologram.clear());
    }

    private static KeyMapping key(String name, int key) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.aimatica." + name, key, CATEGORY), KeyMappingContext.IN_GAME);
    }

    public static void say(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(Component.literal("[AIMatica] ").withStyle(ChatFormatting.AQUA).append(message));
    }

    public static void openMenuLater() {
        openMenu = true;
    }

    private static int clicks(KeyMapping key) {
        int n = 0;
        while (key.consumeClick()) n++;
        return n;
    }

    private static void tick(Minecraft mc) {
        Placer.tick(mc);
        if (mc.player == null) return;
        if (clicks(MENU) > 0 || openMenu) mc.gui.setScreen(new BuildScreen());
        openMenu = false;
        if (clicks(UNDO) > 0) Placer.undo();
        int forward = clicks(FORWARD) - clicks(BACK), right = clicks(RIGHT) - clicks(LEFT), up = clicks(UP) - clicks(DOWN);
        int rotate = clicks(ROTATE), mirror = clicks(MIRROR), follow = clicks(FOLLOW), remove = clicks(REMOVE), paste = clicks(PASTE);
        Hologram hologram = Hologram.get();
        if (hologram == null) return;
        for (int i = 0; i < rotate % 4; i++) hologram.rotate();
        for (int i = 0; i < mirror % 3; i++) hologram.mirror();
        if (follow % 2 == 1) hologram.toggleFollow();
        if (forward != 0 || right != 0 || up != 0) hologram.move(forward, right, up);
        hologram.tick();
        if (remove > 0) Hologram.clear();
        else if (paste > 0) hologram.paste();
    }

    private static void hud(GuiGraphicsExtractor graphics) {
        Minecraft mc = Minecraft.getInstance();
        List<Component> lines = new ArrayList<>();
        if (BuildController.status() != null) lines.add(BuildController.status());
        if (Placer.pendingCommands() > 0) lines.add(Component.translatable("aimatica.hud.commands", Placer.pendingCommands()));
        Hologram h = Hologram.get();
        if (h != null) {
            var size = h.view().size();
            lines.add(Component.translatable("aimatica.hud.hologram", h.view().name(), size.getX(), size.getY(), size.getZ(), h.rotation.ordinal() * 90));
            lines.add(Component.translatable(h.follow ? "aimatica.hud.follow" : "aimatica.hud.locked", FOLLOW.getTranslatedKeyMessage()).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("aimatica.hud.keys", PASTE.getTranslatedKeyMessage(), ROTATE.getTranslatedKeyMessage(), MIRROR.getTranslatedKeyMessage(), REMOVE.getTranslatedKeyMessage()).withStyle(ChatFormatting.GRAY));
        }
        for (int i = 0; i < lines.size(); i++) graphics.text(mc.font, lines.get(i), 4, 4 + i * 10, 0xFFFFFFFF, true);
    }
}
