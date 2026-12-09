package dev.strangequark.stashlight.screen;

import dev.strangequark.stashlight.config.Config;
import dev.strangequark.stashlight.gui.ItemGrid;
import dev.strangequark.stashlight.gui.SearchRangeSlider;
import dev.strangequark.stashlight.logic.filter.*;
import dev.strangequark.stashlight.logic.sort.SortManager;
import dev.strangequark.stashlight.model.IndexedItem;
import dev.strangequark.stashlight.render.HighlightManager;
import dev.strangequark.stashlight.repository.ContainerRepository;
import dev.strangequark.stashlight.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static dev.strangequark.stashlight.gui.UIStyle.*;

public class SearchScreen extends Screen {
    private static final long DEBOUNCE_MS = 150;

    private final ContainerRepository repository;
    private final FilterManager filterManager = new FilterManager();
    private final SortManager sortManager;
    private final ItemGrid itemGrid;

    private int panelX;
    private int panelY;
    private int panelWidth;
    private int panelHeight;

    private int gridX;
    private int gridY;
    private int gridWidth;
    private int gridHeight;

    private EditBox searchField;
    private String pendingQuery;
    private long lastQueryChangeTime;

    public SearchScreen(ContainerRepository repository) {
        super(Component.translatable("screen.stashlight.label.searchContainers"));
        this.repository = repository;
        this.sortManager = new SortManager(Config.get().sortKey());
        this.itemGrid = new ItemGrid(this::onItemClicked);
        setupFilters();
    }

    private void setupFilters() {
        List<FilterStrategy> strategies = new ArrayList<>();
        var level = Minecraft.getInstance().level;
        if (level != null) {
            strategies.add(new DimensionFilter("Current", Util.getDimensionName(level)));
        }
        strategies.add(new DimensionFilter("All", null));
        repository.getDimensions().forEach(dim -> strategies.add(new DimensionFilter(dim, dim)));

        filterManager.setCyclingStrategies(strategies);
        filterManager.addAlwaysOn(new SmallContainerFilter());
        filterManager.addAlwaysOn(new RadiusFilter());
    }

    // --- Layout & Widgets ---

    @Override
    protected void init() {
        super.init();

        int maxPanelWidth = (int) (this.width * (SCREEN_FILL_PERCENT / 100.0));
        int reservedWidth = (PADDING * 2) + SCROLL_WIDTH + GAP + (BORDER * 2);
        int slotsPerRow = Math.max(1, (maxPanelWidth - reservedWidth) / (SLOT_SIZE + GAP));
        int contentWidth = slotsPerRow * (SLOT_SIZE + GAP) + GAP;

        panelWidth = contentWidth + reservedWidth;
        panelHeight = (int) (this.height * (SCREEN_FILL_PERCENT / 100.0));
        panelX = (this.width - panelWidth) / 2;
        panelY = (this.height - panelHeight) / 2;

        int searchBarY = panelY + PADDING + this.font.lineHeight + GAP;
        int footerY = panelY + panelHeight - PADDING - COMPONENT_HEIGHT;

        gridX = panelX + PADDING;
        gridY = searchBarY + COMPONENT_HEIGHT + GAP;
        gridWidth = panelWidth - PADDING * 2;
        gridHeight = footerY - GAP - gridY;
        itemGrid.setBounds(gridX, gridY, gridWidth, gridHeight, slotsPerRow);

        initSearchBar(searchBarY);
        initFooter(footerY);

        this.setInitialFocus(searchField);
        refreshGrid();
    }

    private void initSearchBar(int y) {
        var config = Config.get();
        int totalWidth = COMPONENT_HEIGHT + GAP + SEARCH_WIDTH + GAP + FILTER_WIDTH;
        int x = panelX + (panelWidth - totalWidth) / 2;

        Button sortButton = Button.builder(Component.literal(sortManager.getCurrent().getLabel()), button -> {
                    sortManager.cycle();
                    button.setMessage(Component.literal(sortManager.getCurrent().getLabel()));
                    button.setTooltip(Tooltip.create(sortManager.getCurrent().getTooltip()));
                    config.setSortKey(sortManager.getCurrent().key());
                    refreshGrid();
                })
                .bounds(x, y, COMPONENT_HEIGHT, COMPONENT_HEIGHT)
                .tooltip(Tooltip.create(sortManager.getCurrent().getTooltip()))
                .build();
        this.addRenderableWidget(sortButton);

        x += COMPONENT_HEIGHT + GAP;
        searchField = new EditBox(this.font, x, y, SEARCH_WIDTH, COMPONENT_HEIGHT, Component.empty());
        searchField.setMaxLength(100);
        searchField.setValue(config.searchQuery());
        searchField.setHighlightPos(0);
        searchField.moveCursorToEnd(false);
        searchField.setResponder(text -> {
            config.setSearchQuery(text);
            pendingQuery = text;
            lastQueryChangeTime = System.currentTimeMillis();
        });
        this.addRenderableWidget(searchField);

        x += SEARCH_WIDTH + GAP;
        Button dimensionButton = Button.builder(dimensionLabel(), button -> {
                    filterManager.cycle();
                    button.setMessage(dimensionLabel());
                    refreshGrid();
                })
                .bounds(x, y, FILTER_WIDTH, COMPONENT_HEIGHT)
                .build();
        this.addRenderableWidget(dimensionButton);
    }

    private void initFooter(int y) {
        var config = Config.get();
        int x = panelX + PADDING;

        var rangeSlider = new SearchRangeSlider(x, y, SLIDER_WIDTH, COMPONENT_HEIGHT, config.searchRadiusIndex(), this::refreshGrid);
        this.addRenderableWidget(rangeSlider);

        x += SLIDER_WIDTH + GAP;
        Checkbox lookAtCheckbox = Checkbox.builder(Component.translatable("screen.stashlight.lookAtTarget"), this.font)
                .pos(x, y + BORDER)
                .selected(config.lookAtTarget())
                .onValueChange((_, checked) -> config.setLookAtTarget(checked))
                .build();
        this.addRenderableWidget(lookAtCheckbox);

        x += lookAtCheckbox.getWidth() + GAP;
        Checkbox showSmallCheckbox = Checkbox.builder(Component.translatable("screen.stashlight.showSmallContainers"), this.font)
                .pos(x, y + BORDER)
                .selected(config.showSmallContainers())
                .onValueChange((_, checked) -> {
                    config.setShowSmallContainers(checked);
                    refreshGrid();
                })
                .build();
        this.addRenderableWidget(showSmallCheckbox);
    }

    // --- Rendering ---

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        graphics.blurBeforeThisStratum();
        graphics.fillGradient(panelX, panelY, panelX + panelWidth, panelY + panelHeight, PANEL_BG_TOP, PANEL_BG_BOTTOM);
        graphics.outline(gridX, gridY, gridWidth, gridHeight, GRID_BORDER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        if (pendingQuery != null && System.currentTimeMillis() - lastQueryChangeTime >= DEBOUNCE_MS) {
            refreshGrid();
            pendingQuery = null;
        }
        super.extractRenderState(graphics, mouseX, mouseY, delta);
        graphics.centeredText(this.font, this.title, panelX + panelWidth / 2, panelY + PADDING, 0xFFFFFFFF);
        itemGrid.render(graphics, this.font, mouseX, mouseY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // --- Input ---

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return itemGrid.mouseScrolled(mouseX, mouseY, scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        return itemGrid.mouseClicked(event) || super.mouseClicked(event, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return itemGrid.mouseDragged(event) || super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return itemGrid.mouseReleased(event) || super.mouseReleased(event);
    }

    // --- Grid & Actions ---

    private void refreshGrid() {
        String lowerQuery = searchField != null ? searchField.getValue().toLowerCase() : "";
        List<IndexedItem> filtered = repository.getSearchIndex().stream()
                .filter(item -> matchesDeep(item, lowerQuery) && filterManager.matches(item))
                .collect(Collectors.toCollection(ArrayList::new));

        if (sortManager.getCurrent() != null) {
            sortManager.getCurrent().sort(filtered);
        }
        itemGrid.setItems(filtered);
    }

    public static boolean matchesDeep(IndexedItem item, String lowerQuery) {
        if (lowerQuery.isEmpty()) {
            return true;
        }

        if (item.searchKey().contains(lowerQuery)) {
            return true;
        }

        var container = item.stack().get(DataComponents.CONTAINER);
        if (container != null) {
            boolean found = container.nonEmptyItemCopyStream()
                    .anyMatch(inner -> inner.getHoverName().getString().toLowerCase().contains(lowerQuery));
            if (found) {
                return true;
            }
        }

        var bundle = item.stack().get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            return bundle
                    .itemCopies()
                    .anyMatch(inner -> inner.getHoverName().getString().toLowerCase().contains(lowerQuery));
        }

        return false;
    }

    private void onItemClicked(IndexedItem item) {
        if (!HighlightManager.tryHighlight(item)) {
            return;
        }
        if (Config.get().lookAtTarget() && this.minecraft.player != null) {
            lookAt(this.minecraft.player, item.pos());
        }
        this.onClose();
    }

    private void lookAt(Player player, BlockPos target) {
        double dx = target.getX() + 0.5 - player.getX();
        double dy = target.getY() + 0.5 - player.getEyeY();
        double dz = target.getZ() + 0.5 - player.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        player.setYRot((float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f);
        player.setXRot((float) (-(Math.atan2(dy, dist) * 180.0 / Math.PI)));
    }

    private Component dimensionLabel() {
        return Component.translatable("gui.stashlight.label.dimension")
                .append(": ")
                .append(filterManager.getCurrentLabel());
    }
}
