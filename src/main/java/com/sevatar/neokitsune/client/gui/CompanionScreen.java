package com.sevatar.neokitsune.client.gui;

import java.util.Locale;

import com.sevatar.neokitsune.menu.CompanionMenu;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

/**
 * Chest-style screen for the companion: its grid, health numbers and an armor
 * visibility toggle (a small button above the top-right corner).
 */
public class CompanionScreen extends AbstractContainerScreen<CompanionMenu> {

    private static final ResourceLocation CHEST_TEXTURE =
            ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int HEALTH_COLOR = 0xB02020;
    private static final int BUTTON_HEIGHT = 14;

    private Button armorButton;

    public CompanionScreen(CompanionMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageHeight = 114 + CompanionMenu.ROWS * 18;
        this.inventoryLabelY = this.imageHeight - 94;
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
                .bounds(this.leftPos + this.imageWidth - width, this.topPos - BUTTON_HEIGHT - 2, width, BUTTON_HEIGHT)
                .build();
        this.addRenderableWidget(this.armorButton);
    }

    private Component armorLabel() {
        return Component.translatable(this.menu.isArmorVisible()
                ? "screen.neokitsune.companion.armor_shown"
                : "screen.neokitsune.companion.armor_hidden");
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        this.armorButton.setMessage(armorLabel());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        int rows = CompanionMenu.ROWS;
        graphics.blit(CHEST_TEXTURE, x, y, 0, 0, this.imageWidth, rows * 18 + 17);
        graphics.blit(CHEST_TEXTURE, x, y + rows * 18 + 17, 0, 126, this.imageWidth, 96);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        super.renderLabels(graphics, mouseX, mouseY);

        Component health = Component.translatable("screen.neokitsune.companion.health",
                format(this.menu.getHealth()), format(this.menu.getMaxHealth()));
        // Right-aligned on the title row: "HP 18/20"
        int healthX = this.imageWidth - 8 - this.font.width(health);
        graphics.drawString(this.font, health, healthX, this.titleLabelY, HEALTH_COLOR, false);
    }

    /** "18" for whole numbers, "17.5" otherwise. */
    private static String format(float value) {
        return value == Math.floor(value)
                ? String.valueOf((int) value)
                : String.format(Locale.ROOT, "%.1f", value);
    }
}
