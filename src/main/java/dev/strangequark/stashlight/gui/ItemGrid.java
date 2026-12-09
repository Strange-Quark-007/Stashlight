package dev.strangequark.stashlight.gui;

import dev.strangequark.stashlight.model.IndexedItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static dev.strangequark.stashlight.gui.UIStyle.*;

public class ItemGrid {
    private final Consumer<IndexedItem> onItemClick;

    private int x;
    private int y;
    private int width;
    private int height;
    private int slotsPerRow = 1;

    private List<IndexedItem> items = Collections.emptyList();
    private double smoothScrollOffset;
    private double targetScrollOffset;
    private long lastFrameNanos;
    private boolean draggingScrollbar;
    private int scrollbarDragOffset;

    public ItemGrid(Consumer<IndexedItem> onItemClick) {
        this.onItemClick = onItemClick;
    }

    public void setBounds(int x, int y, int width, int height, int slotsPerRow) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.slotsPerRow = Math.max(1, slotsPerRow);
    }

    public void setItems(List<IndexedItem> items) {
        this.items = items;
        this.targetScrollOffset = 0;
        this.smoothScrollOffset = 0;
    }

    // --- Rendering ---

    public void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        updateSmoothScroll();

        int viewLeft = x + BORDER;
        int viewTop = y + BORDER;
        int viewRight = x + width - BORDER;
        int viewBottom = y + height - BORDER;

        renderScrollbar(graphics, viewTop, viewRight, viewBottom);

        if (items.isEmpty()) {
            return;
        }

        int hoveredIndex = slotIndexAt(mouseX, mouseY);
        IndexedItem hoveredItem = null;
        int offset = (int) Math.round(smoothScrollOffset);

        graphics.enableScissor(viewLeft, viewTop, viewRight - SCROLL_WIDTH, viewBottom);

        for (int i = 0; i < items.size(); i++) {
            int row = i / slotsPerRow;
            int col = i % slotsPerRow;

            int slotX = viewLeft + GAP + col * (SLOT_SIZE + GAP);
            int slotY = viewTop + GAP + row * (SLOT_SIZE + GAP) - offset;

            if (slotY + SLOT_SIZE <= viewTop) {
                continue;
            }
            if (slotY >= viewBottom) {
                break;
            }

            boolean hovered = (i == hoveredIndex);
            graphics.fill(slotX, slotY, slotX + SLOT_SIZE, slotY + SLOT_SIZE, hovered ? SLOT_HOVER : SLOT_BG);
            if (hovered) {
                graphics.outline(slotX, slotY, SLOT_SIZE, SLOT_SIZE, SLOT_OUTLINE);
                hoveredItem = items.get(i);
            }

            ItemStack stack = items.get(i).stack();
            int iconX = slotX + (SLOT_SIZE - 16) / 2;
            int iconY = slotY + (SLOT_SIZE - 16) / 2;
            graphics.item(stack, iconX, iconY);

            int count = stack.getCount();
            if (count > 1) {
                String countText = String.valueOf(count);
                float scale = count > 999 ? 0.75f : 0.85f;
                float labelX = slotX + SLOT_SIZE - font.width(countText) * scale - 1;
                float labelY = slotY + SLOT_SIZE - font.lineHeight * scale - 1;

                graphics.pose().pushMatrix();
                graphics.pose().translate(labelX, labelY);
                graphics.pose().scale(scale, scale);
                graphics.text(font, countText, 0, 0, COUNT_COLOR, false);
                graphics.pose().popMatrix();
            }
        }

        graphics.disableScissor();

        if (hoveredItem != null) {
            renderSlotTooltip(graphics, font, hoveredItem, mouseX, mouseY);
        }
    }

    private void renderScrollbar(GuiGraphicsExtractor graphics, int viewTop, int viewRight, int viewBottom) {
        int trackX = viewRight - SCROLL_WIDTH;
        graphics.fill(trackX, viewTop, viewRight, viewBottom, SCROLL_TRACK);

        int maxScroll = maxScroll();
        if (maxScroll <= 0) {
            return;
        }

        int trackHeight = viewBottom - viewTop;
        int thumbHeight = thumbHeight(trackHeight);
        int thumbY = viewTop + (int) (smoothScrollOffset / maxScroll * (trackHeight - thumbHeight));
        graphics.fill(trackX, thumbY, viewRight, thumbY + thumbHeight, SCROLL_THUMB);
    }

    private void renderSlotTooltip(GuiGraphicsExtractor graphics, Font font, IndexedItem item, int mouseX, int mouseY) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }

        double dist = Math.sqrt(mc.player.blockPosition().distSqr(item.pos()));
        String formattedDist = String.format("%.1f", dist);
        String posText = String.format("%d, %d, %d",
                item.pos().getX(), item.pos().getY(), item.pos().getZ());

        List<Component> lines = new ArrayList<>(item.stack().getTooltipLines(
                Item.TooltipContext.of(mc.level),
                mc.player,
                mc.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL
        ));

        lines.add(Component.empty());
        lines.add(Component.translatable("gui.stashlight.label.container").withStyle(ChatFormatting.GRAY)
                .append(": ")
                .append(Component.literal(item.containerName()).withStyle(ChatFormatting.WHITE)));
        lines.add(Component.translatable("gui.stashlight.label.location").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(posText).withStyle(ChatFormatting.AQUA))
                .append(Component.translatable("gui.stashlight.label.blocksAway", formattedDist).withStyle(ChatFormatting.GRAY)));
        lines.add(Component.translatable("gui.stashlight.label.dimension").withStyle(ChatFormatting.GRAY).append(": ")
                .append(Component.literal(item.dimension()).withStyle(ChatFormatting.GREEN)));

        graphics.setTooltipForNextFrame(
                font, lines,
                item.stack().getTooltipImage(),
                mouseX, mouseY,
                item.stack().get(DataComponents.TOOLTIP_STYLE)
        );
    }

    // --- Input ---

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (!isInside(mouseX, mouseY) || maxScroll() <= 0) {
            return false;
        }
        targetScrollOffset = Math.clamp(targetScrollOffset - scrollY * SCROLL_STEP, 0, maxScroll());
        return true;
    }

    public boolean mouseClicked(MouseButtonEvent event) {
        if (event.button() != 1) {
            return false;
        }

        if (maxScroll() > 0) {
            int trackLeft = x + width - BORDER - SCROLL_WIDTH;
            int trackRight = x + width - BORDER;
            int viewTop = y + BORDER;
            int viewBottom = y + height - BORDER;

            if (event.x() >= trackLeft && event.x() < trackRight && event.y() >= viewTop && event.y() < viewBottom) {
                int trackHeight = viewBottom - viewTop;
                int thumbHeight = thumbHeight(trackHeight);
                int thumbY = viewTop + (int) (smoothScrollOffset / maxScroll() * (trackHeight - thumbHeight));

                draggingScrollbar = true;
                if (event.y() >= thumbY && event.y() < thumbY + thumbHeight) {
                    scrollbarDragOffset = (int) event.y() - thumbY;
                } else {
                    scrollbarDragOffset = thumbHeight / 2;
                    scrollToThumbY((int) event.y() - scrollbarDragOffset, viewTop, trackHeight, thumbHeight);
                }
                return true;
            }
        }

        int clickedIndex = slotIndexAt((int) event.x(), (int) event.y());
        if (clickedIndex >= 0) {
            onItemClick.accept(items.get(clickedIndex));
            return true;
        }
        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event) {
        if (!draggingScrollbar || event.button() != 1) {
            return false;
        }
        int viewTop = y + BORDER;
        int trackHeight = height - BORDER * 2;
        int thumbHeight = thumbHeight(trackHeight);
        scrollToThumbY((int) event.y() - scrollbarDragOffset, viewTop, trackHeight, thumbHeight);
        return true;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 1 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return false;
    }

    // --- Scroll & Grid Math ---

    private void updateSmoothScroll() {
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0 ? 0.0 : (now - lastFrameNanos) / 1_000_000_000.0;
        lastFrameNanos = now;

        if (Math.abs(targetScrollOffset - smoothScrollOffset) < 0.5) {
            smoothScrollOffset = targetScrollOffset;
            return;
        }
        double factor = 1.0 - Math.exp(-SCROLL_SMOOTHING * Math.min(dt, 0.1));
        smoothScrollOffset += (targetScrollOffset - smoothScrollOffset) * factor;
    }

    private void scrollToThumbY(int thumbY, int viewTop, int trackHeight, int thumbHeight) {
        int travel = trackHeight - thumbHeight;
        if (travel <= 0) {
            return;
        }
        double ratio = Math.clamp((double) (thumbY - viewTop) / travel, 0.0, 1.0);
        double offset = ratio * maxScroll();
        targetScrollOffset = offset;
        smoothScrollOffset = offset;
    }

    private int slotIndexAt(int mouseX, int mouseY) {
        int viewLeft = x + BORDER;
        int viewTop = y + BORDER;
        int viewRight = x + width - BORDER - SCROLL_WIDTH;
        int viewBottom = y + height - BORDER;

        if (mouseX < viewLeft || mouseX >= viewRight) {
            return -1;
        }
        if (mouseY < viewTop || mouseY >= viewBottom) {
            return -1;
        }

        int relX = mouseX - (viewLeft + GAP);
        int relY = mouseY - (viewTop + GAP) + (int) Math.round(smoothScrollOffset);
        if (relX < 0 || relY < 0) {
            return -1;
        }

        int stride = SLOT_SIZE + GAP;
        int col = relX / stride;
        int row = relY / stride;

        if (relX % stride >= SLOT_SIZE || relY % stride >= SLOT_SIZE) {
            return -1;
        }
        if (col >= slotsPerRow) {
            return -1;
        }

        int index = row * slotsPerRow + col;
        return index < items.size() ? index : -1;
    }

    private int contentHeight() {
        if (items.isEmpty()) {
            return 0;
        }
        int rows = Math.ceilDiv(items.size(), slotsPerRow);
        return rows * (SLOT_SIZE + GAP) + GAP;
    }

    private int maxScroll() {
        int viewportHeight = height - BORDER * 2;
        return Math.max(0, contentHeight() - viewportHeight);
    }

    private int thumbHeight(int trackHeight) {
        int contentHeight = contentHeight();
        if (contentHeight <= 0) {
            return trackHeight;
        }
        return Math.max(MIN_THUMB_HEIGHT, (int) ((double) trackHeight * trackHeight / contentHeight));
    }

    private boolean isInside(double mouseX, double mouseY) {
        return mouseX >= x + BORDER && mouseX < x + width - BORDER
                && mouseY >= y + BORDER && mouseY < y + height - BORDER;
    }
}
