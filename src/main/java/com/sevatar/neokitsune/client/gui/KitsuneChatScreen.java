package com.sevatar.neokitsune.client.gui;

import org.lwjgl.glfw.GLFW;

import com.sevatar.neokitsune.network.SendChatPayload;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Small text box: type, press Enter, it sends and closes. Esc closes without sending. */
public class KitsuneChatScreen extends Screen {

    private static final int PANEL_WIDTH = 240;
    private static final int PANEL_HEIGHT = 50;
    // Space kept free below the panel so the hotbar stays visible
    private static final int BOTTOM_MARGIN = 50;

    private EditBox input;

    public KitsuneChatScreen() {
        super(Component.translatable("screen.neokitsune.chat.title"));
    }

    @Override
    protected void init() {
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = panelTop();

        this.input = new EditBox(this.font, left + 8, top + 22, PANEL_WIDTH - 16, 20, this.title);
        this.input.setMaxLength(SendChatPayload.MAX_LENGTH);
        this.addRenderableWidget(this.input);
        this.setInitialFocus(this.input);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            String text = this.input.getValue().trim();
            if (!text.isEmpty()) {
                PacketDistributor.sendToServer(new SendChatPayload(text));
            }
            this.onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = panelTop();
        graphics.drawString(this.font, this.title, left + 8, top + 8, 0xFFFFFF, false);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = panelTop();
        // 1px light border around a dark panel
        graphics.fill(left - 1, top - 1, left + PANEL_WIDTH + 1, top + PANEL_HEIGHT + 1, 0xFFA0A0A0);
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xF0101010);
    }

    private int panelTop() {
        return Math.max(0, this.height - PANEL_HEIGHT - BOTTOM_MARGIN);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
