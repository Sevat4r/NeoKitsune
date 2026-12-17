package com.sevatar.neokitsune.client.gui;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.sevatar.neokitsune.gift.GiftMark;
import com.sevatar.neokitsune.item.ModDataComponents;
import com.sevatar.neokitsune.menu.CompanionMenu;
import com.sevatar.neokitsune.mood.MoodBand;
import com.sevatar.neokitsune.memory.MemoryEntry;
import com.sevatar.neokitsune.memory.MemoryType;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Chest-style screen for the companion: its grid, health numbers and an armor
 * visibility toggle (a small button above the top-right corner).
 *
 * A side panel on the right holds the gift slot with a Give button under it. The slot glows
 * while something is offered, and equipment she was given gets a small gold corner.
 */
public class CompanionScreen extends AbstractContainerScreen<CompanionMenu> {

    private static final ResourceLocation CHEST_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int HEALTH_COLOR = 0xB02020;
    private static final int LABEL_COLOR = 0x404040;
    private static final int BUTTON_HEIGHT = 14;
    // Space between the panel's outer edge and the Give button (3 px bevel + 2 px of clear grey)
    private static final int PANEL_INSET = 5;
    // Order buttons: first one this far below the top of the order panel, then one per step
    private static final int ORDER_FIRST_BUTTON_Y = 18;
    private static final int ORDER_STEP = BUTTON_HEIGHT + 2;

    // Mood heart left of the HP text, using the vanilla HUD heart sprites
    private static final int HEART_SIZE = 9;
    private static final ResourceLocation HEART_CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation HEART_FULL = ResourceLocation.withDefaultNamespace("hud/heart/full");
    private static final ResourceLocation HEART_HALF = ResourceLocation.withDefaultNamespace("hud/heart/half");
    private static final ResourceLocation HEART_WITHERED_FULL =
            ResourceLocation.withDefaultNamespace("hud/heart/withered_full");
    private static final ResourceLocation HEART_WITHERED_HALF =
            ResourceLocation.withDefaultNamespace("hud/heart/withered_half");
    // Where the heart was last drawn (relative to the GUI), for its tooltip
    private int heartX;
    private int heartY;

    // Vanilla GUI palette, so the panel matches the chest texture
    private static final int PANEL_BORDER = 0xFF000000;
    private static final int PANEL_FILL = 0xFFC6C6C6;
    private static final int PANEL_LIGHT = 0xFFFFFFFF;
    private static final int PANEL_SHADOW = 0xFF555555;
    private static final int SLOT_DARK = 0xFF373737;
    private static final int SLOT_FILL = 0xFF8B8B8B;
    private static final int GOLD = 0xFFFFC21F;

    private static final ItemStack HINT_ITEM = new ItemStack(Items.POPPY);

    private Button armorButton;
    private Button memoriesButton;
    private boolean showingMemories;
    private MemoryType selectedMemoryType;
    private int memoryPage;
    private Button giveButton;
    private Button followButton;
    private Button stayButton;
    private Button stopButton;

    public CompanionScreen(CompanionMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = CompanionMenu.ORDER_PANEL_X + CompanionMenu.PANEL_WIDTH;
        this.imageHeight = Math.max(CompanionMenu.TASK_PANEL_Y + CompanionMenu.TASK_PANEL_HEIGHT + 4,
                CompanionMenu.ROWS * 18 + 17 + 96);
        this.inventoryLabelY = -1000;
    }

    @Override
    protected void init() {
        super.init();
        Component label = armorLabel();
        int width = this.font.width(label) + 10;
        this.armorButton = Button.builder(label, b -> {
                    // Server flips it; the synced data slot updates the label next frame
                    this.minecraft.gameMode.handleInventoryButtonClick(
                            this.menu.containerId, CompanionMenu.BUTTON_TOGGLE_ARMOR);
                })
                .bounds(this.leftPos + CompanionMenu.CHEST_WIDTH - width, this.topPos - BUTTON_HEIGHT - 2,
                        width, BUTTON_HEIGHT)
                .build();
        this.addRenderableWidget(this.armorButton);
        this.memoriesButton = Button.builder(Component.translatable("screen.neokitsune.companion.memories"), b ->
                        this.showingMemories = true)
                .bounds(this.leftPos + CompanionMenu.ORDER_PANEL_X + CompanionMenu.PANEL_WIDTH - 62,
                        this.topPos - BUTTON_HEIGHT - 2, 62, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("screen.neokitsune.companion.memories.tooltip")))
                .build();
        this.addRenderableWidget(this.memoriesButton);

        int giveWidth = CompanionMenu.PANEL_WIDTH - 2 * PANEL_INSET;
        this.giveButton = Button.builder(Component.translatable("screen.neokitsune.companion.give"), b ->
                        this.minecraft.gameMode.handleInventoryButtonClick(
                                this.menu.containerId, CompanionMenu.BUTTON_GIVE))
                .bounds(this.leftPos + CompanionMenu.GIFT_PANEL_X + PANEL_INSET,
                        this.topPos + CompanionMenu.GIFT_SLOT_Y + 21, giveWidth, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("screen.neokitsune.companion.give.tooltip")))
                .build();
        this.addRenderableWidget(this.giveButton);
        updateGiveButton();

        int orderWidth = CompanionMenu.PANEL_WIDTH - 2 * PANEL_INSET;
        int orderX = this.leftPos + CompanionMenu.ORDER_PANEL_X + PANEL_INSET;
        int orderY = this.topPos + CompanionMenu.ORDER_PANEL_Y + ORDER_FIRST_BUTTON_Y;
        this.followButton = orderButton("follow", CompanionMenu.BUTTON_FOLLOW, orderX, orderY, orderWidth);
        this.stayButton = orderButton("stay", CompanionMenu.BUTTON_STAY, orderX, orderY + ORDER_STEP, orderWidth);
        this.stopButton = orderButton("stop", CompanionMenu.BUTTON_STOP, orderX, orderY + 2 * ORDER_STEP, orderWidth);

        int taskX = this.leftPos + CompanionMenu.TASK_PANEL_X + PANEL_INSET;
        int taskY = this.topPos + CompanionMenu.TASK_PANEL_Y + ORDER_FIRST_BUTTON_Y;
        this.taskButton("farm", CompanionMenu.BUTTON_FARM, taskX, taskY, orderWidth);
        this.taskButton("wood", CompanionMenu.BUTTON_GATHER_WOOD, taskX, taskY + ORDER_STEP, orderWidth);
        this.taskButton("mine", CompanionMenu.BUTTON_MINE, taskX, taskY + 2 * ORDER_STEP, orderWidth);
    }

    /** One order button; the server applies the order, so the click only sends the button id. */
    private Button orderButton(String key, int buttonId, int x, int y, int width) {
        Button button = Button.builder(Component.translatable("screen.neokitsune.companion.order." + key), b ->
                        this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, buttonId))
                .bounds(x, y, width, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable("screen.neokitsune.companion.order." + key + ".tooltip")))
                .build();
        return this.addRenderableWidget(button);
    }

    /** Starts a server-side activity; the button only sends its menu action id. */
    private Button taskButton(String key, int buttonId, int x, int y, int width) {
        Button button = Button.builder(Component.translatable("screen.neokitsune.companion.task." + key), b ->
                        this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, buttonId))
                .bounds(x, y, width, BUTTON_HEIGHT)
                .tooltip(Tooltip.create(Component.translatable(
                        "screen.neokitsune.companion.task." + key + ".tooltip")))
                .build();
        return this.addRenderableWidget(button);
    }

    private Component armorLabel() {
        return Component.translatable(this.menu.isArmorVisible()
                ? "screen.neokitsune.companion.armor_shown"
                : "screen.neokitsune.companion.armor_hidden");
    }

    private void updateGiveButton() {
        this.giveButton.active = !this.menu.getGiftItem().isEmpty();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        this.armorButton.setMessage(armorLabel());
        updateGiveButton();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        highlightActiveOrder(graphics);
        if (!this.showingMemories) {
            this.renderTooltip(graphics, mouseX, mouseY);
        }
        // Help for the empty gift slot (filled slots show the item's own tooltip)
        if (this.hoveredSlot instanceof CompanionMenu.GiftSlot && !this.hoveredSlot.hasItem()
                && this.menu.getCarried().isEmpty()) {
            graphics.renderComponentTooltip(this.font, List.of(
                    Component.translatable("screen.neokitsune.companion.gift_slot"),
                    Component.translatable("screen.neokitsune.companion.gift_slot.hint")
                            .withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        }
        int hx = this.leftPos + this.heartX;
        int hy = this.topPos + this.heartY;
        if (!this.showingMemories && mouseX >= hx && mouseX < hx + HEART_SIZE
                && mouseY >= hy && mouseY < hy + HEART_SIZE) {
            MoodBand band = this.menu.getMoodBand();
            graphics.renderComponentTooltip(this.font, List.of(
                    Component.translatable("screen.neokitsune.companion.mood",
                            Component.translatable("mood.neokitsune." + band.key)),
                    Component.translatable("mood.neokitsune." + band.key + ".hint")
                            .withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        }
        // Render last so the memory browser fully covers slots, labels, buttons, and tooltips.
        if (this.showingMemories) {
            // Inventory slots and buttons use their own depth values; move the opaque modal
            // above the entire container UI rather than relying on draw order alone.
            graphics.pose().pushPose();
            graphics.pose().translate(0.0D, 0.0D, 1000.0D);
            renderMemoryOverlay(graphics);
            graphics.pose().popPose();
        }
    }

    /** Gold frame around the order she is following now. Stop is an action, not a state, so it never lights up. */
    private void highlightActiveOrder(GuiGraphics graphics) {
        Button active = switch (this.menu.getCommand()) {
            case FOLLOW -> this.followButton;
            case STAY -> this.stayButton;
            default -> null;
        };
        if (active != null) {
            graphics.renderOutline(active.getX() - 1, active.getY() - 1,
                    active.getWidth() + 2, active.getHeight() + 2, GOLD);
        }
    }

    /** Overlay drawn on top of the empty heart for each band; null = just the empty heart. */
    @Nullable
    private static ResourceLocation heartFor(MoodBand band) {
        return switch (band) {
            case DEVOTED -> HEART_FULL;
            case WARM -> HEART_HALF;
            case NEUTRAL -> null;
            case COLD -> HEART_WITHERED_HALF;
            case HOSTILE -> HEART_WITHERED_FULL;
        };
    }

    private static final int MEMORY_PANEL_WIDTH = 250;
    private static final int MEMORY_PANEL_HEIGHT = 174;
    private static final int MEMORY_PAGE_SIZE = 4;

    private List<MemoryEntry> filteredMemories() {
        List<MemoryEntry> result = new java.util.ArrayList<>();
        List<MemoryEntry> all = this.menu.getMemories();
        for (int i = all.size() - 1; i >= 0; i--) {
            MemoryEntry entry = all.get(i);
            if (this.selectedMemoryType == null || entry.type() == this.selectedMemoryType) {
                result.add(entry);
            }
        }
        return result;
    }

    private int memoryPageCount() {
        return Math.max(1, (filteredMemories().size() + MEMORY_PAGE_SIZE - 1) / MEMORY_PAGE_SIZE);
    }

    private void renderMemoryOverlay(GuiGraphics graphics) {
        int x = (this.width - MEMORY_PANEL_WIDTH) / 2;
        int y = (this.height - MEMORY_PANEL_HEIGHT) / 2;
        graphics.fill(0, 0, this.width, this.height, 0xFF202020);
        graphics.fill(x, y, x + MEMORY_PANEL_WIDTH, y + MEMORY_PANEL_HEIGHT, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + MEMORY_PANEL_WIDTH - 1, y + MEMORY_PANEL_HEIGHT - 1, PANEL_FILL);
        graphics.fill(x + 2, y + 2, x + MEMORY_PANEL_WIDTH - 2, y + 4, PANEL_LIGHT);
        graphics.drawCenteredString(this.font,
                Component.translatable("screen.neokitsune.memories.title"),
                this.width / 2, y + 8, LABEL_COLOR);

        // Allocate extra width to "Experiences" so its label stays inside the button.
        drawMemoryFilter(graphics, x + 7, y + 25, 30, "All", null);
        drawMemoryFilter(graphics, x + 40, y + 25, 78, "Experiences", MemoryType.EPISODIC);
        drawMemoryFilter(graphics, x + 121, y + 25, 40, "Facts", MemoryType.SEMANTIC);
        drawMemoryFilter(graphics, x + 164, y + 25, 76, "Relationship", MemoryType.RELATIONSHIP);

        List<MemoryEntry> entries = filteredMemories();
        if (entries.isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.neokitsune.memories.empty"),
                    this.width / 2, y + 83, 0x555555);
        } else {
            int start = this.memoryPage * MEMORY_PAGE_SIZE;
            int end = Math.min(entries.size(), start + MEMORY_PAGE_SIZE);
            for (int i = start; i < end; i++) {
                MemoryEntry memory = entries.get(i);
                int rowY = y + 47 + (i - start) * 27;
                Component text = Component.literal("[" + memory.type().name().toLowerCase(java.util.Locale.ROOT) + "] ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(memory.content()).withStyle(ChatFormatting.BLACK));
                List<FormattedCharSequence> lines = this.font.split(text, MEMORY_PANEL_WIDTH - 18);
                for (int line = 0; line < Math.min(2, lines.size()); line++) {
                    graphics.drawString(this.font, lines.get(line), x + 9, rowY + line * 9, 0x202020, false);
                }
                String details = "Importance " + memory.importance() + "  |  " + memory.source()
                        + "  |  x" + memory.reinforcementCount();
                graphics.drawString(this.font, details, x + 9, rowY + 18, 0x555555, false);
            }
        }
        drawMemoryButton(graphics, x + 7, y + MEMORY_PANEL_HEIGHT - 22, 22, "<");
        graphics.drawString(this.font, Component.translatable("screen.neokitsune.memories.page",
                this.memoryPage + 1, memoryPageCount()), x + 36, y + MEMORY_PANEL_HEIGHT - 18, LABEL_COLOR, false);
        drawMemoryButton(graphics, x + MEMORY_PANEL_WIDTH - 72, y + MEMORY_PANEL_HEIGHT - 22, 22, ">");
        drawMemoryButton(graphics, x + MEMORY_PANEL_WIDTH - 45, y + MEMORY_PANEL_HEIGHT - 22, 38,
                Component.translatable("screen.neokitsune.memories.back").getString());
    }

    private void drawMemoryFilter(GuiGraphics graphics, int x, int y, int width, String label,
                                  @Nullable MemoryType type) {
        int color = this.selectedMemoryType == type ? 0xFF777777 : 0xFF999999;
        graphics.fill(x, y, x + width, y + 16, 0xFF444444);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 15, color);
        // Keep longer translated labels inside the filter instead of letting text spill
        // over the neighboring button when the UI scale or language changes.
        int textWidth = this.font.width(label);
        float scale = Math.min(1.0F, (width - 6.0F) / Math.max(1, textWidth));
        graphics.pose().pushPose();
        graphics.pose().translate(x + width / 2.0F, y + 4.0F, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawCenteredString(this.font, label, 0, 0, 0xFFFFFFFF);
        graphics.pose().popPose();
    }

    private void drawMemoryButton(GuiGraphics graphics, int x, int y, int width, String label) {
        graphics.fill(x, y, x + width, y + 16, 0xFF444444);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 15, 0xFF999999);
        graphics.drawCenteredString(this.font, label, x + width / 2, y + 4, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.showingMemories) {
            int x = (this.width - MEMORY_PANEL_WIDTH) / 2;
            int y = (this.height - MEMORY_PANEL_HEIGHT) / 2;
            int localX = (int) mouseX - x;
            int localY = (int) mouseY - y;
            if (localY >= 25 && localY < 41) {
                if (localX >= 7 && localX < 37) this.selectedMemoryType = null;
                else if (localX >= 40 && localX < 118) this.selectedMemoryType = MemoryType.EPISODIC;
                else if (localX >= 121 && localX < 161) this.selectedMemoryType = MemoryType.SEMANTIC;
                else if (localX >= 164 && localX < 240) this.selectedMemoryType = MemoryType.RELATIONSHIP;
                this.memoryPage = 0;
                return true;
            }
            if (localY >= MEMORY_PANEL_HEIGHT - 22 && localY < MEMORY_PANEL_HEIGHT - 6) {
                if (localX >= 7 && localX < 29) this.memoryPage = Math.max(0, this.memoryPage - 1);
                else if (localX >= MEMORY_PANEL_WIDTH - 72 && localX < MEMORY_PANEL_WIDTH - 50) {
                    this.memoryPage = Math.min(memoryPageCount() - 1, this.memoryPage + 1);
                } else if (localX >= MEMORY_PANEL_WIDTH - 45 && localX < MEMORY_PANEL_WIDTH - 7) {
                    this.showingMemories = false;
                }
                return true;
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return this.showingMemories || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return this.showingMemories || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return this.showingMemories || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (this.showingMemories) {
            if (keyCode == 256) {
                this.showingMemories = false;
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        int rows = CompanionMenu.ROWS;
        graphics.blit(CHEST_TEXTURE, x, y, 0, 0, CompanionMenu.CHEST_WIDTH, rows * 18 + 17);
        graphics.blit(CHEST_TEXTURE, x, y + rows * 18 + 17, 0, 126, CompanionMenu.CHEST_WIDTH, 96);
        renderGiftPanel(graphics, x + CompanionMenu.GIFT_PANEL_X, y);
        renderPanelFrame(graphics, x + CompanionMenu.ORDER_PANEL_X, y + CompanionMenu.ORDER_PANEL_Y,
                CompanionMenu.PANEL_WIDTH, CompanionMenu.ORDER_PANEL_HEIGHT);
        renderPanelFrame(graphics, x + CompanionMenu.TASK_PANEL_X, y + CompanionMenu.TASK_PANEL_Y,
                CompanionMenu.PANEL_WIDTH, CompanionMenu.TASK_PANEL_HEIGHT);
    }

    /** A small vanilla-style panel with one slot, drawn with fills so no texture is needed. */
    private void renderGiftPanel(GuiGraphics graphics, int px, int py) {
        renderPanelFrame(graphics, px, py, CompanionMenu.PANEL_WIDTH, CompanionMenu.PANEL_HEIGHT);
        renderGiftSlot(graphics);
    }

    /** The vanilla-style bevelled frame shared by the side panels. */
    private void renderPanelFrame(GuiGraphics graphics, int px, int py, int w, int h) {
        graphics.fill(px, py, px + w, py + h, PANEL_BORDER);
        graphics.fill(px + 1, py + 1, px + w - 1, py + h - 1, PANEL_FILL);
        graphics.fill(px + 1, py + 1, px + w - 2, py + 3, PANEL_LIGHT);
        graphics.fill(px + 1, py + 1, px + 3, py + h - 2, PANEL_LIGHT);
        graphics.fill(px + 2, py + h - 3, px + w - 1, py + h - 1, PANEL_SHADOW);
        graphics.fill(px + w - 3, py + 2, px + w - 1, py + h - 1, PANEL_SHADOW);
    }

    private void renderGiftSlot(GuiGraphics graphics) {
        int sx = this.leftPos + CompanionMenu.GIFT_SLOT_X;
        int sy = this.topPos + CompanionMenu.GIFT_SLOT_Y;
        // Slot well: dark top-left, white bottom-right, grey inside
        graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, PANEL_LIGHT);
        graphics.fill(sx - 1, sy - 1, sx + 16, sy + 16, SLOT_DARK);
        graphics.fill(sx, sy, sx + 16, sy + 16, SLOT_FILL);

        if (this.menu.getGiftItem().isEmpty()) {
            // Faded flower: "gifts go here"
            graphics.renderFakeItem(HINT_ITEM, sx, sy);
            graphics.fill(sx, sy, sx + 16, sy + 16, 250, 0xB08B8B8B);
        } else {
            // Pulsing gold frame while something is offered
            float pulse = 0.5F + 0.5F * Mth.sin((Util.getMillis() % 1600L) / 1600.0F * Mth.TWO_PI);
            int alpha = 0x60 + (int) (pulse * 0x9F);
            int color = (alpha << 24) | (GOLD & 0xFFFFFF);
            graphics.renderOutline(sx - 2, sy - 2, 20, 20, color);
            graphics.renderOutline(sx - 3, sy - 3, 22, 22, (alpha / 3 << 24) | (GOLD & 0xFFFFFF));
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (this.showingMemories) {
            return;
        }
        super.renderLabels(graphics, mouseX, mouseY);

        Component health = Component.translatable("screen.neokitsune.companion.health",
                format(this.menu.getHealth()), format(this.menu.getMaxHealth()));
        // Right-aligned on the title row: "HP 18/20"
        int healthX = CompanionMenu.CHEST_WIDTH - 8 - this.font.width(health);
        graphics.drawString(this.font, health, healthX, this.titleLabelY, HEALTH_COLOR, false);

        // Mood heart just left of the HP text
        this.heartX = healthX - HEART_SIZE - 2;
        this.heartY = this.titleLabelY - 1;
        graphics.blitSprite(HEART_CONTAINER, this.heartX, this.heartY, HEART_SIZE, HEART_SIZE);
        ResourceLocation overlay = heartFor(this.menu.getMoodBand());
        if (overlay != null) {
            graphics.blitSprite(overlay, this.heartX, this.heartY, HEART_SIZE, HEART_SIZE);
        }

        Component gift = Component.translatable("screen.neokitsune.companion.gift");
        int giftX = CompanionMenu.GIFT_PANEL_X + (CompanionMenu.PANEL_WIDTH - this.font.width(gift)) / 2;
        graphics.drawString(this.font, gift, giftX, 7, LABEL_COLOR, false);

        Component orders = Component.translatable("screen.neokitsune.companion.orders");
        int ordersX = CompanionMenu.ORDER_PANEL_X + (CompanionMenu.PANEL_WIDTH - this.font.width(orders)) / 2;
        graphics.drawString(this.font, orders, ordersX, CompanionMenu.ORDER_PANEL_Y + 7, LABEL_COLOR, false);

        Component tasks = Component.translatable("screen.neokitsune.companion.tasks");
        int tasksX = CompanionMenu.TASK_PANEL_X + (CompanionMenu.PANEL_WIDTH - this.font.width(tasks)) / 2;
        graphics.drawString(this.font, tasks, tasksX, CompanionMenu.TASK_PANEL_Y + 7, LABEL_COLOR, false);

        // Gold corner on equipment she was given (drawn over the items)
        for (int i = 0; i < CompanionMenu.SIZE; i++) {
            Slot slot = this.menu.slots.get(i);
            GiftMark mark = slot.getItem().get(ModDataComponents.GIFT);
            if (mark != null && !mark.revoked()) {
                int cx = slot.x + 16;
                int cy = slot.y;
                graphics.fill(cx - 4, cy, cx, cy + 1, 300, GOLD);
                graphics.fill(cx - 3, cy + 1, cx, cy + 2, 300, GOLD);
                graphics.fill(cx - 2, cy + 2, cx, cy + 3, 300, GOLD);
                graphics.fill(cx - 1, cy + 3, cx, cy + 4, 300, GOLD);
            }
        }
    }

    /** "18" for whole numbers, "17.5" otherwise. */
    private static String format(float value) {
        return value == Math.floor(value)
                ? String.valueOf((int) value)
                : String.format(Locale.ROOT, "%.1f", value);
    }
}
