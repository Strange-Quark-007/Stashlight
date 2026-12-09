package dev.strangequark.stashlight.gui;

import dev.strangequark.stashlight.config.Config;
import dev.strangequark.stashlight.logic.filter.RadiusFilter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

public class SearchRangeSlider extends AbstractSliderButton {
    private static final int MAX_RADIUS_INDEX = 5;

    private int currentIndex;
    private final Runnable onChanged;

    public SearchRangeSlider(int x, int y, int width, int height, int initialIndex, Runnable onChanged) {
        super(x, y, width, height, Component.empty(), initialIndex / (double) MAX_RADIUS_INDEX);
        this.currentIndex = initialIndex;
        this.onChanged = onChanged;
        updateMessage();
    }

    @Override
    protected void handleCursor(GuiGraphicsExtractor graphics) {
    }

    @Override
    protected void updateMessage() {
        this.setMessage(RadiusFilter.getLabelForIndex(currentIndex));
    }

    @Override
    protected void applyValue() {
        int snappedIndex = (int) Math.round(this.value * MAX_RADIUS_INDEX);
        this.value = snappedIndex / (double) MAX_RADIUS_INDEX;
        if (snappedIndex == currentIndex) {
            return;
        }

        currentIndex = snappedIndex;
        Config.get().setSearchRadiusIndex(snappedIndex);
        updateMessage();
        onChanged.run();
    }
}
