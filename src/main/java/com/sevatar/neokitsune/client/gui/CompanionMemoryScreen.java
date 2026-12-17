package com.sevatar.neokitsune.client.gui;

import java.util.ArrayList;
import java.util.List;

import com.sevatar.neokitsune.memory.MemoryEntry;
import com.sevatar.neokitsune.memory.MemoryType;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Read-only memory browser opened from the companion inventory. */
public class CompanionMemoryScreen extends Screen {
    private static final int PANEL_WIDTH = 310;
    private static final int PANEL_HEIGHT = 190;
    private static final int PAGE_SIZE = 5;

    private final Screen parent;
    private final List<MemoryEntry> memories;
    private MemoryType selectedType;
    private int page;

    public CompanionMemoryScreen(Screen parent, List<MemoryEntry> memories) {
        super(Component.translatable("screen.neokitsune.memories.title"));
        this.parent = parent;
        this.memories = List.copyOf(memories);
    }

    @Override
    protected void init() {
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        int x = left + 10;
        int y = top + 25;
        addFilter("all", null, x, y, 42);
        addFilter("episodic", MemoryType.EPISODIC, x + 44, y, 72);
        addFilter("semantic", MemoryType.SEMANTIC, x + 118, y, 48);
        addFilter("relationship", MemoryType.RELATIONSHIP, x + 168, y, 90);

        this.addRenderableWidget(Button.builder(Component.translatable("screen.neokitsune.memories.back"),
                button -> this.minecraft.setScreen(this.parent))
                .bounds(left + PANEL_WIDTH - 62, top + PANEL_HEIGHT - 23, 52, 16).build());
        this.addRenderableWidget(Button.builder(Component.literal("<"), button -> {
            this.page = Math.max(0, this.page - 1);
        }).bounds(left + 10, top + PANEL_HEIGHT - 23, 20, 16).build());
        this.addRenderableWidget(Button.builder(Component.literal(">"), button -> {
            this.page = Math.min(pageCount() - 1, this.page + 1);
        }).bounds(left + 34, top + PANEL_HEIGHT - 23, 20, 16).build());
    }

    private void addFilter(String key, MemoryType type, int x, int y, int width) {
        this.addRenderableWidget(Button.builder(Component.translatable("screen.neokitsune.memories." + key),
                button -> {
                    this.selectedType = type;
                    this.page = 0;
                }).bounds(x, y, width, 16).build());
    }

    private List<MemoryEntry> filtered() {
        List<MemoryEntry> result = new ArrayList<>();
        for (int i = this.memories.size() - 1; i >= 0; i--) {
            MemoryEntry entry = this.memories.get(i);
            if (this.selectedType == null || entry.type() == this.selectedType) {
                result.add(entry);
            }
        }
        return result;
    }

    private int pageCount() {
        return Math.max(1, (filtered().size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics, mouseX, mouseY, partialTick);
        int left = (this.width - PANEL_WIDTH) / 2;
        int top = (this.height - PANEL_HEIGHT) / 2;
        graphics.fill(left, top, left + PANEL_WIDTH, top + PANEL_HEIGHT, 0xFF101010);
        graphics.fill(left + 1, top + 1, left + PANEL_WIDTH - 1, top + PANEL_HEIGHT - 1, 0xFFC6C6C6);
        graphics.fill(left + 2, top + 2, left + PANEL_WIDTH - 2, top + 4, 0xFFFFFFFF);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, top + 8, 0x404040);

        List<MemoryEntry> entries = filtered();
        if (entries.isEmpty()) {
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.neokitsune.memories.empty"),
                    this.width / 2, top + 85, 0x555555);
        } else {
            int start = this.page * PAGE_SIZE;
            int end = Math.min(entries.size(), start + PAGE_SIZE);
            for (int i = start; i < end; i++) {
                MemoryEntry memory = entries.get(i);
                int rowY = top + 48 + (i - start) * 25;
                Component line = Component.literal("[" + memory.type().name().toLowerCase() + "] ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(Component.literal(memory.content()).withStyle(ChatFormatting.BLACK));
                List<Component> wrapped = this.font.split(line, PANEL_WIDTH - 22);
                int lineY = rowY;
                for (int j = 0; j < Math.min(2, wrapped.size()); j++) {
                    graphics.drawString(this.font, wrapped.get(j), left + 11, lineY, 0x202020, false);
                    lineY += 9;
                }
                Component details = Component.literal("Importance " + memory.importance()
                        + "  •  reinforced " + memory.reinforcementCount() + "x  •  " + memory.source())
                        .withStyle(ChatFormatting.DARK_GRAY);
                graphics.drawString(this.font, details, left + 11, rowY + 18, 0x555555, false);
            }
        }
        graphics.drawString(this.font, Component.translatable("screen.neokitsune.memories.page",
                this.page + 1, pageCount()), left + 64, top + PANEL_HEIGHT - 19, 0x404040, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(this.parent);
    }
}
