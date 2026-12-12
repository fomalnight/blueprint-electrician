package com.eequickwire.client;

import com.eequickwire.CatenarySettings;
import com.eequickwire.QWComponents;
import com.eequickwire.net.CatenarySettingsPayload;
import com.eequickwire.server.CatenaryLiner;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Settings of the catenary layer. Same visual language as the wire colour picker and the blueprint:
 * dark panel, one line of context, rows that react to hover and scroll, item icons in slots.
 */
public class CatenaryGunScreen extends Screen {

    private static final int W = 250;
    private static final int ROW_H = 18;
    private static final int ROW_GAP = 2;
    private static final int ROWS_TOP = 44;
    private static final int H = ROWS_TOP + 7 * (ROW_H + ROW_GAP) + 34;

    private static final int PANEL_FILL = 0xFF10161C;
    private static final int PANEL_EDGE = 0xFF42525E;
    private static final int SLOT = 0xFF1B242D;
    private static final int ROW_HOVER = 0xFF1E2A34;
    private static final int TEXT = 0xFFF2F4F8;
    private static final int TEXT_DIM = 0xFF8A96A2;
    private static final int ACCENT = 0xFFFFD75E;
    private static final int ON = 0xFF6FCF7A;
    private static final int OFF = 0xFF5C6874;

    private static final String[] ROW_KEYS = {
            "quickwire.gun.spacing",
            "quickwire.gun.count",
            "quickwire.gun.height",
            "quickwire.gun.offset",
            "quickwire.gun.pole_offset",
            "quickwire.gun.pole",
            "quickwire.gun.remove_mode"
    };
    private static final int ROWS = ROW_KEYS.length;

    private final ItemStack stack;
    private CatenarySettings settings;
    private int left;
    private int top;
    private int hovered = -1;

    public CatenaryGunScreen(ItemStack stack) {
        super(stack.getHoverName());
        this.stack = stack;
        this.settings = stack.getOrDefault(QWComponents.CATENARY_SETTINGS.get(), CatenarySettings.DEFAULT);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        gui.fill(0, 0, width, height, 0x99000000);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    private int rowY(int index) {
        return top + ROWS_TOP + index * (ROW_H + ROW_GAP);
    }

    private boolean inRow(int index, double mouseX, double mouseY) {
        return mouseX >= left + 8 && mouseX < left + W - 8
                && mouseY >= rowY(index) && mouseY < rowY(index) + ROW_H;
    }

    private int confirmX() {
        return left + W - 66;
    }

    private int confirmY() {
        return top + H - 26;
    }

    private boolean inConfirm(double mouseX, double mouseY) {
        return mouseX >= confirmX() && mouseX < confirmX() + 56
                && mouseY >= confirmY() && mouseY < confirmY() + 18;
    }

    @Override
    public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick) {
        super.render(gui, mouseX, mouseY, partialTick);

        int x = left;
        int y = top;
        gui.fill(x, y, x + W, y + H, PANEL_FILL);
        gui.fill(x, y, x + W, y + 1, PANEL_EDGE);
        gui.fill(x, y + H - 1, x + W, y + H, PANEL_EDGE);
        gui.fill(x, y, x + 1, y + H, PANEL_EDGE);
        gui.fill(x + W - 1, y, x + W, y + H, PANEL_EDGE);

        Component title = stack.getHoverName();
        gui.drawString(font, title, x + 10, y + 8, TEXT, false);

        hovered = rowAt(mouseX, mouseY);
        Component hint = hovered >= 0
                ? Component.translatable(ROW_KEYS[hovered] + ".desc")
                : Component.translatable("quickwire.gun.hint_rows");
        gui.drawString(font, Component.literal(font.plainSubstrByWidth(hint.getString(), W - 20)),
                x + 10, y + 24, TEXT_DIM, false);

        for (int i = 0; i < ROWS; i++) {
            int rowTop = rowY(i);
            boolean hot = i == hovered;
            if (hot) {
                gui.fill(x + 6, rowTop, x + W - 6, rowTop + ROW_H, ROW_HOVER);
            }
            gui.drawString(font, Component.translatable(ROW_KEYS[i]), x + 12, rowTop + 5,
                    hot ? ACCENT : TEXT, false);
            drawValue(gui, i, x + W - 14, rowTop + 5, hot);
        }

        drawPoleRow(gui, y + H - 30);
        drawConfirm(gui, mouseX, mouseY);
    }

    private void drawValue(GuiGraphics gui, int row, int right, int y, boolean hot) {
        if (row == 5 || row == 6) {
            boolean on = row == 5 ? settings.poleOn() : settings.removeMode();
            Component label = Component.translatable(on ? "quickwire.gun.on" : "quickwire.gun.off");
            int labelX = right - font.width(label);
            gui.drawString(font, label, labelX, y, on ? ON : OFF, false);
            gui.fill(labelX - 10, y + 1, labelX - 4, y + 7, on ? ON : OFF);
            return;
        }
        Component value = Component.literal(String.valueOf(number(row)));
        int valueX = right - font.width(value);
        gui.drawString(font, value, valueX, y, hot ? ACCENT : TEXT, false);
        if (hot) {
            gui.drawString(font, "<", valueX - 11, y, ACCENT, false);
            gui.drawString(font, ">", right + 3, y, ACCENT, false);
        }
    }

    /** The block chosen as the support pole, shown as an item icon like the dye palette cells. */
    private void drawPoleRow(GuiGraphics gui, int rowTop) {
        int slotX = left + 10;
        gui.fill(slotX, rowTop, slotX + 20, rowTop + 20, SLOT);
        Item pole = CatenaryLiner.poleItem(settings);
        if (pole != null) {
            gui.renderItem(new ItemStack(pole), slotX + 2, rowTop + 2);
        }
        Component name = pole == null
                ? Component.translatable("quickwire.gun.pole_none") : pole.getDescription();
        Component line = Component.translatable("quickwire.gun.pole_line", name);
        gui.drawString(font, Component.literal(font.plainSubstrByWidth(line.getString(), W - 110)),
                slotX + 26, rowTop + 7, TEXT_DIM, false);
    }

    private void drawConfirm(GuiGraphics gui, int mouseX, int mouseY) {
        boolean hot = inConfirm(mouseX, mouseY);
        gui.fill(confirmX(), confirmY(), confirmX() + 56, confirmY() + 18,
                hot ? ROW_HOVER : SLOT);
        gui.fill(confirmX(), confirmY(), confirmX() + 56, confirmY() + 1, PANEL_EDGE);
        gui.fill(confirmX(), confirmY() + 17, confirmX() + 56, confirmY() + 18, PANEL_EDGE);
        Component label = Component.translatable("quickwire.gun.done");
        gui.drawString(font, label, confirmX() + (56 - font.width(label)) / 2, confirmY() + 5,
                hot ? ACCENT : TEXT, false);
    }

    private int rowAt(double mouseX, double mouseY) {
        for (int i = 0; i < ROWS; i++) {
            if (inRow(i, mouseX, mouseY)) {
                return i;
            }
        }
        return -1;
    }

    private int number(int row) {
        return switch (row) {
            case 0 -> settings.spacing();
            case 1 -> settings.count();
            case 2 -> settings.height();
            case 3 -> settings.offset();
            default -> settings.poleOffset();
        };
    }

    private void adjust(int row, int delta) {
        if (row < 0) {
            return;
        }
        settings = switch (row) {
            case 0 -> settings.withSpacing(settings.spacing() + delta);
            case 1 -> settings.withCount(settings.count() + delta);
            case 2 -> settings.withHeight(settings.height() + delta);
            case 3 -> settings.withOffset(settings.offset() + delta);
            case 4 -> settings.withPoleOffset(settings.poleOffset() + delta);
            case 5 -> settings.withPoleOn(!settings.poleOn());
            default -> settings.withRemoveMode(!settings.removeMode());
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (inConfirm(mouseX, mouseY)) {
            onClose();
            return true;
        }
        int row = rowAt(mouseX, mouseY);
        if (row >= 0) {
            if (row >= 5) {
                adjust(row, 1);
            } else {
                adjust(row, button == 1 ? -1 : 1);
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int row = rowAt(mouseX, mouseY);
        if (row >= 0 && scrollY != 0.0) {
            adjust(row, scrollY > 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        stack.set(QWComponents.CATENARY_SETTINGS.get(), settings);
        PacketDistributor.sendToServer(new CatenarySettingsPayload(settings));
        super.onClose();
    }
}
