package com.playerrenderer.config.gui.widget;

import com.playerrenderer.config.gui.GuiDraw;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A scrolling list of rows, laid out like 1.21's {@code ContainerObjectSelectionList}: rows of a fixed height
 * centred in the list, a 6px scrollbar, the in-world list background and separators.
 *
 * <p>1.7.10's own {@code GuiSlot} paints dirt over the whole list, which would hide the doll the screen is
 * there to preview, so this one draws only a translucent tint.</p>
 */
public class ConfigList {
    public int left, top, width, height;
    private final int itemHeight;
    private int rowWidth;
    private final List<Entry> entries = new ArrayList<>();
    private double scrollAmount;
    private boolean draggingScrollbar;
    private int dragStartY;
    private double dragStartScroll;

    public ConfigList(int width, int height, int top, int itemHeight) {
        this.left = 0;
        this.top = top;
        this.width = width;
        this.height = height;
        this.itemHeight = itemHeight;
        this.rowWidth = 220;
    }

    public abstract static class Entry {
        /** Widgets that take input. */
        public abstract List<Widget> children();

        /** Widgets that only show a tooltip (labels); children are checked too. */
        public List<Widget> tooltipWidgets() {
            return Collections.emptyList();
        }

        /** Lays the row out at (x, y) and draws it. */
        public abstract void render(Minecraft mc, int index, int y, int x, int entryWidth, int entryHeight,
                                    int mouseX, int mouseY, boolean hovered, float partialTicks);
    }

    public void addEntry(Entry entry) {
        entries.add(entry);
    }

    public List<Entry> getEntries() {
        return entries;
    }

    public void setSize(int width, int height) {
        this.width = width;
        this.height = height;
        setScrollAmount(scrollAmount);
    }

    public int getRowWidth() {
        return rowWidth;
    }

    public void setRowWidth(int rowWidth) {
        this.rowWidth = rowWidth;
    }

    public int getRowLeft() {
        return left + width / 2 - rowWidth / 2 + 2;
    }

    public int getRowTop(int index) {
        return top + 4 - (int) scrollAmount + index * itemHeight;
    }

    public int getBottom() {
        return top + height;
    }

    private int getContentHeight() {
        return entries.size() * itemHeight;
    }

    public int getMaxScroll() {
        return Math.max(0, getContentHeight() - (height - 4));
    }

    public double getScrollAmount() {
        return scrollAmount;
    }

    public void setScrollAmount(double amount) {
        scrollAmount = Math.max(0, Math.min(amount, getMaxScroll()));
    }

    private int getScrollbarX() {
        return getRowLeft() + rowWidth + 6;
    }

    private boolean isMouseOverList(int mouseX, int mouseY) {
        return mouseY >= top && mouseY < getBottom() && mouseX >= left && mouseX < left + width;
    }

    public void render(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (mc.theWorld != null) {
            GuiDraw.fill(left, top, left + width, getBottom(), 0x70000000);
        }

        GuiDraw.scissor(left, top, left + width, getBottom());
        int rowLeft = getRowLeft();
        // Every row is laid out and drawn, even the ones scrolled away (the scissor hides them): a row that
        // skipped layout would keep its old position and catch clicks meant for the row now drawn there
        for (int i = 0; i < entries.size(); i++) {
            int rowTop = getRowTop(i);
            int rowBottom = rowTop + itemHeight - 4;
            boolean hovered = isMouseOverList(mouseX, mouseY) && mouseY >= rowTop && mouseY < rowBottom
                    && mouseX >= rowLeft && mouseX < rowLeft + rowWidth;
            entries.get(i).render(mc, i, rowTop, rowLeft, rowWidth, itemHeight - 4, mouseX, mouseY, hovered, partialTicks);
        }
        GuiDraw.endScissor();

        // Separators: the header one sits right on top of the list, the footer one right under it
        GuiDraw.fill(left, top - 2, left + width, top - 1, 0x33FFFFFF);
        GuiDraw.fill(left, top - 1, left + width, top, 0xBF000000);
        GuiDraw.fill(left, getBottom(), left + width, getBottom() + 1, 0xBF000000);
        GuiDraw.fill(left, getBottom() + 1, left + width, getBottom() + 2, 0x33FFFFFF);

        int maxScroll = getMaxScroll();
        if (maxScroll > 0) {
            int x = getScrollbarX();
            int thumbHeight = Math.max(32, Math.min(height - 8, height * height / Math.max(1, getContentHeight())));
            int thumbY = (int) scrollAmount * (height - thumbHeight) / maxScroll + top;
            if (thumbY < top) thumbY = top;
            GuiDraw.fill(x, top, x + 6, getBottom(), 0xC2000000);
            GuiDraw.fill(x, thumbY, x + 6, thumbY + thumbHeight, 0xC2FFFFFF);
        }
    }

    /** The widget under the mouse that has a tooltip, if any. */
    public Widget getTooltipWidget(int mouseX, int mouseY) {
        if (!isMouseOverList(mouseX, mouseY)) return null;
        for (Entry entry : entries) {
            for (Widget widget : entry.children()) {
                if (widget.tooltipKey != null && widget.isMouseOver(mouseX, mouseY)) return widget;
            }
            for (Widget widget : entry.tooltipWidgets()) {
                if (widget.tooltipKey != null && widget.isMouseOver(mouseX, mouseY)) return widget;
            }
        }
        return null;
    }

    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        int maxScroll = getMaxScroll();
        if (button == 0 && maxScroll > 0 && mouseX >= getScrollbarX() && mouseX < getScrollbarX() + 6
                && mouseY >= top && mouseY < getBottom()) {
            draggingScrollbar = true;
            dragStartY = mouseY;
            dragStartScroll = scrollAmount;
            return true;
        }
        boolean used = false;
        boolean inside = isMouseOverList(mouseX, mouseY);
        for (Entry entry : entries) {
            for (Widget widget : entry.children()) {
                if (inside && !used && widget.isMouseOver(mouseX, mouseY) && widget.mouseClicked(mouseX, mouseY, button)) {
                    used = true;
                } else {
                    widget.unfocus();
                }
            }
        }
        return used;
    }

    public void mouseReleased(int mouseX, int mouseY, int button) {
        draggingScrollbar = false;
        for (Entry entry : entries) {
            for (Widget widget : entry.children()) {
                widget.mouseReleased(mouseX, mouseY, button);
            }
        }
    }

    public void mouseDragged(int mouseX, int mouseY, int button) {
        if (draggingScrollbar) {
            int thumbHeight = Math.max(32, Math.min(height - 8, height * height / Math.max(1, getContentHeight())));
            double perPixel = getMaxScroll() / (double) Math.max(1, height - thumbHeight);
            setScrollAmount(dragStartScroll + (mouseY - dragStartY) * perPixel);
            return;
        }
        for (Entry entry : entries) {
            for (Widget widget : entry.children()) {
                widget.mouseDragged(mouseX, mouseY, button);
            }
        }
    }

    public boolean mouseScrolled(int mouseX, int mouseY, double scrollY) {
        if (!isMouseOverList(mouseX, mouseY)) return false;
        setScrollAmount(scrollAmount - scrollY * itemHeight / 2.0);
        return true;
    }

    public boolean keyTyped(char typedChar, int keyCode) {
        for (Entry entry : entries) {
            for (Widget widget : entry.children()) {
                if (widget.keyTyped(typedChar, keyCode)) return true;
            }
        }
        return false;
    }

    public void tick() {
        for (Entry entry : entries) {
            for (Widget widget : entry.children()) {
                widget.tick();
            }
        }
    }
}
