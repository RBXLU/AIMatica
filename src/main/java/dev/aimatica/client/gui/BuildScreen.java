package dev.aimatica.client.gui;

import dev.aimatica.client.BuildController;
import dev.aimatica.client.ClientConfig;
import dev.aimatica.client.ClientConfig.BuildSettings;
import dev.aimatica.client.Placer;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class BuildScreen extends Screen {
    private static final int W = 310, HALF = 153, THIRD = 102;
    private final BuildSettings s = ClientConfig.get().build;
    private EditBox customPalette;
    private Button generate;
    private int left, top;

    public BuildScreen() {
        super(Component.translatable("aimatica.gui.title"));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(18, (height - 214) / 2);
        int y = top;
        MultiLineEditBox prompt = addRenderableWidget(MultiLineEditBox.builder().setX(left).setY(y)
            .setPlaceholder(Component.translatable("aimatica.gui.prompt_hint"))
            .build(font, W, 44, Component.translatable("aimatica.gui.prompt")));
        prompt.setCharacterLimit(2000);
        prompt.setValue(s.prompt);
        prompt.setValueListener(v -> s.prompt = v);
        y += 50;
        addRenderableWidget(cycle(left, y, HALF, "type", ClientConfig.StructureType.values(), s.type, v -> s.type = v));
        addRenderableWidget(cycle(left + W - HALF, y, HALF, "style", ClientConfig.Style.values(), s.style, v -> s.style = v));
        y += 24;
        addRenderableWidget(cycle(left, y, HALF, "palette", ClientConfig.Palette.values(), s.palette, v -> {
            s.palette = v;
            customPalette.setVisible(v == ClientConfig.Palette.CUSTOM);
        }));
        customPalette = addRenderableWidget(new EditBox(font, left + W - HALF, y, HALF, 20, Component.translatable("aimatica.gui.custom_palette")));
        customPalette.setMaxLength(500);
        customPalette.setValue(s.customPalette);
        customPalette.setHint(Component.translatable("aimatica.gui.custom_palette_hint"));
        customPalette.setResponder(v -> s.customPalette = v);
        customPalette.setVisible(s.palette == ClientConfig.Palette.CUSTOM);
        y += 24;
        addRenderableWidget(new IntSlider(left, y, THIRD, Component.translatable("aimatica.gui.width"), 4, 64, s.width, v -> s.width = v));
        addRenderableWidget(new IntSlider(left + THIRD + 2, y, THIRD, Component.translatable("aimatica.gui.length"), 4, 64, s.length, v -> s.length = v));
        addRenderableWidget(new IntSlider(left + W - THIRD, y, THIRD, Component.translatable("aimatica.gui.height"), 4, 96, s.height, v -> s.height = v));
        y += 24;
        addRenderableWidget(cycle(left, y, THIRD, "detail", ClientConfig.Detail.values(), s.detail, v -> s.detail = v));
        addRenderableWidget(CycleButton.onOffBuilder(s.interior).create(left + THIRD + 2, y, THIRD, 20, Component.translatable("aimatica.gui.interior"), (b, v) -> s.interior = v));
        addRenderableWidget(CycleButton.onOffBuilder(s.clearArea).create(left + W - THIRD, y, THIRD, 20, Component.translatable("aimatica.gui.clear_area"), (b, v) -> s.clearArea = v));
        y += 24;
        addRenderableWidget(cycle(left, y, HALF, "mode", ClientConfig.Mode.values(), s.mode, v -> s.mode = v));
        addRenderableWidget(Button.builder(Component.translatable("aimatica.gui.provider_settings"), b -> minecraft.gui.setScreen(new ProviderScreen(this)))
            .bounds(left + W - HALF, y, HALF, 20).build());
        y += 28;
        generate = addRenderableWidget(Button.builder(Component.empty(), b -> {
            if (BuildController.busy()) {
                BuildController.cancel();
                return;
            }
            ClientConfig.save();
            BuildController.generate(s);
            onClose();
        }).bounds(left, y, THIRD, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("aimatica.gui.undo"), b -> Placer.undo()).bounds(left + THIRD + 2, y, THIRD, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(left + W - THIRD, y, THIRD, 20).build());
        tick();
    }

    private static <T extends Enum<T>> CycleButton<T> cycle(int x, int y, int width, String name, T[] values, T value, Consumer<T> onChange) {
        return CycleButton.builder(ClientConfig::label, value).withValues(values)
            .create(x, y, width, 20, Component.translatable("aimatica.gui." + name), (button, v) -> onChange.accept(v));
    }

    @Override
    public void tick() {
        generate.setMessage(Component.translatable(BuildController.busy() ? "aimatica.gui.stop" : "aimatica.gui.generate"));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, top - 12, 0xFFFFFFFF);
        ClientConfig config = ClientConfig.get();
        Component status = BuildController.status() != null ? BuildController.status()
            : Component.translatable("aimatica.gui.using", config.provider.title, config.settings().model);
        graphics.centeredText(font, status, width / 2, top + 202, 0xFFB0B0B0);
    }

    @Override
    public void removed() {
        ClientConfig.save();
    }
}
