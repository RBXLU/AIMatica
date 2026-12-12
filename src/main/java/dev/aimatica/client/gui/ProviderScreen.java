package dev.aimatica.client.gui;

import dev.aimatica.client.ClientConfig;
import dev.aimatica.client.ClientConfig.ProviderSettings;
import dev.aimatica.client.ai.AiClient;
import dev.aimatica.client.ai.Provider;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

public class ProviderScreen extends Screen {
    private static final int W = 310;
    private final Screen parent;
    private final ClientConfig config = ClientConfig.get();
    private Provider provider = config.provider;
    private EditBox url, key, model;
    private List<String> models = List.of();
    private int modelIndex;
    private Component info = Component.empty();
    private int left, top;

    public ProviderScreen(Screen parent) {
        super(Component.translatable("aimatica.gui.provider_title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(24, (height - 190) / 2);
        ProviderSettings s = config.settings(provider);
        addRenderableWidget(CycleButton.builder((Provider p) -> Component.literal(p.title), provider).withValues(Provider.values())
            .create(left, top, W, 20, Component.translatable("aimatica.gui.provider"), (b, p) -> switchTo(p)));
        url = field(top + 36, W, s.baseUrl);
        key = field(top + 72, W, s.apiKey);
        key.addFormatter((text, offset) -> FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
        key.setHint(Component.translatable(provider.needsKey() ? "aimatica.gui.key_hint" : "aimatica.gui.key_optional"));
        model = field(top + 108, W - 104, s.model);
        addRenderableWidget(Button.builder(Component.translatable("aimatica.gui.fetch_models"), b -> fetchModels()).bounds(left + W - 100, top + 108, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(left + (W - 150) / 2, top + 156, 150, 20).build());
    }

    private EditBox field(int y, int width, String value) {
        EditBox box = addRenderableWidget(new EditBox(font, left, y, width, 20, Component.empty()));
        box.setMaxLength(1000);
        box.setValue(value);
        return box;
    }

    private void store() {
        ProviderSettings s = config.settings(provider);
        s.baseUrl = url.getValue().trim();
        s.apiKey = key.getValue().trim();
        s.model = model.getValue().trim();
    }

    private void switchTo(Provider next) {
        store();
        provider = config.provider = next;
        models = List.of();
        info = Component.empty();
        rebuildWidgets();
    }

    private void fetchModels() {
        if (!models.isEmpty()) {
            modelIndex = (modelIndex + 1) % models.size();
            model.setValue(models.get(modelIndex));
            info = Component.translatable("aimatica.gui.model_n", modelIndex + 1, models.size());
            return;
        }
        store();
        Provider p = provider;
        ProviderSettings snapshot = new ProviderSettings(url.getValue().trim(), model.getValue().trim());
        snapshot.apiKey = key.getValue().trim();
        info = Component.translatable("aimatica.gui.loading_models");
        CompletableFuture.supplyAsync(() -> AiClient.listModels(p, snapshot)).whenComplete((list, error) -> minecraft.execute(() -> {
            if (p != provider) return;
            if (error != null) {
                info = Component.translatable("aimatica.gui.models_failed", String.valueOf((error.getCause() != null ? error.getCause() : error).getMessage())).withStyle(ChatFormatting.RED);
            } else {
                models = list;
                modelIndex = Math.max(0, list.indexOf(model.getValue()));
                info = Component.translatable("aimatica.gui.models_loaded", list.size());
            }
        }));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, top - 16, 0xFFFFFFFF);
        graphics.text(font, Component.translatable("aimatica.gui.base_url"), left, top + 26, 0xFFA0A0A0);
        graphics.text(font, Component.translatable("aimatica.gui.api_key"), left, top + 62, 0xFFA0A0A0);
        graphics.text(font, Component.translatable("aimatica.gui.model"), left, top + 98, 0xFFA0A0A0);
        graphics.centeredText(font, info, width / 2, top + 136, 0xFFE0E0E0);
    }

    @Override
    public void onClose() {
        store();
        ClientConfig.save();
        minecraft.gui.setScreen(parent);
    }
}
