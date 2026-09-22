package com.playerrenderer.config.gui.widget;

import net.minecraft.client.Minecraft;

/**
 * Minimal widget base for the config screens. 1.7.10's {@code GuiButton} draws vanilla textures and knows nothing
 * of tooltips or dragging, so the screens use these instead.
 */
public abstract class Widget {
    public int x, y, width, height;
    public boolean active = true;
    public boolean visible = true;
    /** Translation key of the tooltip, or null for none. */
    public String tooltipKey;

    protected Widget(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public void setPosition(int x, int y) {
        this.x = x;
        this.y = y;
    }

    public boolean isMouseOver(int mouseX, int mouseY) {
        return visible && mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
    }

    public abstract void draw(Minecraft mc, int mouseX, int mouseY, float partialTicks);

    /** @return whether the click was used */
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        return false;
    }

    public void mouseReleased(int mouseX, int mouseY, int button) {
    }

    public void mouseDragged(int mouseX, int mouseY, int button) {
    }

    /** @return whether the key was used */
    public boolean keyTyped(char typedChar, int keyCode) {
        return false;
    }

    public void tick() {
    }

    /** Called when a click lands somewhere else; widgets that hold focus drop it. */
    public void unfocus() {
    }
}
