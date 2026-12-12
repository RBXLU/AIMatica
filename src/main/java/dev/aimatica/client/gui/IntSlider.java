package dev.aimatica.client.gui;

import java.util.function.IntConsumer;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class IntSlider extends AbstractSliderButton {
    private final Component label;
    private final int min, max;
    private final IntConsumer onChange;

    public IntSlider(int x, int y, int width, Component label, int min, int max, int value, IntConsumer onChange) {
        super(x, y, width, 20, Component.empty(), (double) (value - min) / (max - min));
        this.label = label;
        this.min = min;
        this.max = max;
        this.onChange = onChange;
        updateMessage();
    }

    private int intValue() {
        return Mth.floor(Mth.clampedLerp(value, min, max) + 0.5);
    }

    @Override
    protected void updateMessage() {
        setMessage(label.copy().append(": " + intValue()));
    }

    @Override
    protected void applyValue() {
        onChange.accept(intValue());
    }
}
