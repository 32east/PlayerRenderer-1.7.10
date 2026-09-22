package com.playerrenderer.config.gui.widget;

import com.playerrenderer.config.gui.GuiDraw;
import net.minecraft.client.Minecraft;

import java.util.function.Consumer;

/** A button in the 1.21 version's style: 1px frame, white when hovered, over a 20% white fill. */
public class ConfigButton extends Widget {
    public String message;
    private final Consumer<ConfigButton> onPress;

    public ConfigButton(int width, int height, String message, Consumer<ConfigButton> onPress) {
        super(width, height);
        this.message = message;
        this.onPress = onPress;
    }

    @Override
    public void draw(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!visible) return;
        boolean hovered = active && isMouseOver(mouseX, mouseY);
        int frame = hovered ? GuiDraw.WHITE : GuiDraw.BLACK;
        int fill = active ? 0x33FFFFFF : 0x33000000;
        GuiDraw.box(x, y, width, height, frame, fill);
        GuiDraw.drawScrollingString(mc.fontRenderer, message, x + 2, y, x + width - 2, y + height,
                active ? GuiDraw.WHITE : GuiDraw.TEXT_INACTIVE);
    }

    @Override
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (button != 0 || !active || !isMouseOver(mouseX, mouseY)) return false;
        GuiDraw.playPressSound();
        press();
        return true;
    }

    /** Runs the button's action as if it had been clicked. */
    public void press() {
        onPress.accept(this);
    }
}
