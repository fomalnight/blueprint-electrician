package com.eequickwire.client;

import com.eequickwire.QWComponents;
import com.eequickwire.WireCosts;
import com.eequickwire.net.WireColorPayload;
import com.george_vi.electroenergetics.simulation.WireType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Colour picker for the wire stringer, styled like the blueprint: dark panel, vanilla dye items in
 * slots. Only the insulated wire families support dyeing, so the palette is replaced by a hint
 * whenever the spool in hand cannot be dyed.
 */
public class WireDyeScreen extends Screen {

    private static final int CELL = 20;
    private static final int GAP = 4;
    private static final int COLUMNS = 6;
    private static final int CLEAR_INDEX = 16;
    private static final int CELLS = 17;

    private static final int GRID_W = COLUMNS * CELL + (COLUMNS - 1) * GAP;
    private static final int W = GRID_W + 24;
    private static final int H = 136;

    private static final int PANEL_FILL = 0xFF10161C;
    private static final int PANEL_EDGE = 0xFF42525E;
    private static final int SLOT = 0xFF1B242D;
    private static final int SLOT_HOVER = 0xFF2A3742;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int TEXT_DIM = 0xFF8A96A2;
    private static final int ACCENT = 0xFFFFD75E;

    private final ItemStack stack;

    public WireDyeScreen(ItemStack stack) {
        super(Component.translatable("quickwire.dye.title"));
        this.stack = stack;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private int cellX(int index) {
        return left() + 12 + (index % COLUMNS) * (CELL + GAP);
    }

    private int cellY(int index) {
        return top() + 40 + (index / COLUMNS) * (CELL + GAP);
    }

    private WireType currentWire() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? null : WireCosts.wireTypeFor(minecraft.player);
    }

    private boolean dyeable() {
        return WireCosts.isDyeable(currentWire());
    }

    private String selected() {
        return stack.getOrDefault(QWComponents.WIRE_COLOR.get(), "");
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        // No vanilla blur: it made the whole panel look out of focus.
        gui.fill(0, 0, width, height, 0x99000000);
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);

        int x = left();
        int y = top();
        gui.fill(x, y, x + W, y + H, PANEL_FILL);
        gui.fill(x, y, x + W, y + 1, PANEL_EDGE);
        gui.fill(x, y + H - 1, x + W, y + H, PANEL_EDGE);
        gui.fill(x, y, x + 1, y + H, PANEL_EDGE);
        gui.fill(x + W - 1, y, x + W, y + H, PANEL_EDGE);

        gui.drawString(font, Component.translatable("quickwire.dye.title"), x + 10, y + 8, TEXT, false);

        WireType wire = currentWire();
        Component wireName = Component.empty();
        if (wire != null) {
            try {
                wireName = wire.getSpooledItem().getDescription();
            } catch (Throwable ignored) {
                wireName = Component.empty();
            }
        }
        Component line = Component.translatable("quickwire.dye.wire", wireName);
        gui.drawString(font, Component.literal(font.plainSubstrByWidth(line.getString(), W - 20)),
                x + 10, y + 22, TEXT_DIM, false);

        if (!dyeable()) {
            Component warn = Component.translatable("quickwire.dye.unsupported");
            gui.drawString(font, Component.literal(font.plainSubstrByWidth(warn.getString(), W - 20)),
                    x + 10, y + 62, 0xFFFF9E5A, false);
            return;
        }

        String hoveredName = null;
        for (int i = 0; i < CELLS; i++) {
            int cx = cellX(i);
            int cy = cellY(i);
            boolean hovered = mouseX >= cx && mouseX < cx + CELL && mouseY >= cy && mouseY < cy + CELL;
            gui.fill(cx, cy, cx + CELL, cy + CELL, hovered ? SLOT_HOVER : SLOT);

            ItemStack icon;
            boolean chosen;
            String label;
            if (i == CLEAR_INDEX) {
                icon = new ItemStack(Items.BARRIER);
                chosen = selected().isEmpty();
                label = Component.translatable("quickwire.dye.clear").getString();
            } else {
                DyeColor color = DyeColor.values()[i];
                icon = new ItemStack(WireCosts.dyeItem(color));
                chosen = color.getSerializedName().equals(selected());
                label = WireCosts.colorLabel(color.getSerializedName()).getString();
            }
            gui.renderItem(icon, cx + 2, cy + 2);
            if (chosen) {
                gui.fill(cx - 1, cy - 1, cx + CELL + 1, cy + 1, ACCENT);
                gui.fill(cx - 1, cy + CELL - 1, cx + CELL + 1, cy + CELL + 1, ACCENT);
                gui.fill(cx - 1, cy - 1, cx + 1, cy + CELL + 1, ACCENT);
                gui.fill(cx + CELL - 1, cy - 1, cx + CELL + 1, cy + CELL + 1, ACCENT);
            }
            if (hovered) {
                hoveredName = label;
            }
        }

        Component hint = Component.translatable("quickwire.dye.hint");
        gui.drawString(font, Component.literal(font.plainSubstrByWidth(hint.getString(), W - 20)),
                x + 10, y + H - 15, TEXT_DIM, false);

        if (hoveredName != null) {
            gui.drawString(font, hoveredName, mouseX + 8, mouseY - 8, TEXT, true);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!dyeable()) {
            onClose();
            return true;
        }
        for (int i = 0; i < CELLS; i++) {
            int cx = cellX(i);
            int cy = cellY(i);
            if (mouseX < cx || mouseX >= cx + CELL || mouseY < cy || mouseY >= cy + CELL) {
                continue;
            }
            if (i == CLEAR_INDEX) {
                apply("");
                return true;
            }
            String id = DyeColor.values()[i].getSerializedName();
            apply(id.equals(selected()) ? "" : id);
            return true;
        }
        if (button == 1) {
            apply("");
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void apply(String colorId) {
        stack.set(QWComponents.WIRE_COLOR.get(), colorId);
        PacketDistributor.sendToServer(new WireColorPayload(colorId));
        onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
