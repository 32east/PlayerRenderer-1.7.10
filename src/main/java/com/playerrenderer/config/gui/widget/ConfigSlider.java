package com.playerrenderer.config.gui.widget;

import com.playerrenderer.config.gui.GuiDraw;
import net.minecraft.client.Minecraft;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * A slider over [0, 1] in the 1.21 version's style; the handle is 8px wide and lightens under the mouse.
 */
public class ConfigSlider extends Widget {
    private static final int HANDLE_WIDTH = 8;

    private final DoubleConsumer changeListener;
    private final DoubleFunction<String> messageProvider;
    private double value;
    private String message = "";
    private boolean dragging;

    public ConfigSlider(int width, int height, double value, DoubleConsumer changeListener, DoubleFunction<String> messageProvider) {
        super(width, height);
        this.value = clamp01(value);
        this.changeListener = changeListener;
        this.messageProvider = messageProvider;
        updateMessage();
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    public double getValue() {
        return value;
    }

    public String getMessage() {
        return message;
    }

    /** Moves the handle without telling anyone, for when the option changed from elsewhere. */
    public void setValueNoEvent(double value) {
        this.value = clamp01(value);
        updateMessage();
    }

    public void updateMessage() {
        this.message = messageProvider.apply(this.value);
    }

    /** Sets the value as the user would, notifying the listener. */
    public void setValueFromUser(double newValue) {
        double old = this.value;
        this.value = clamp01(newValue);
        if (old != this.value) {
            changeListener.accept(this.value);
        }
        updateMessage();
    }

    private void setValueFromMouse(int mouseX) {
        setValueFromUser((mouseX - (x + 4)) / (double) (width - 8));
    }

    @Override
    public void draw(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!visible) return;
        boolean hovered = active && (dragging || isMouseOver(mouseX, mouseY));
        GuiDraw.box(x, y, width, height, GuiDraw.BLACK, 0x33FFFFFF);
        int handleX = x + (int) (value * (width - HANDLE_WIDTH));
        // The handle sprite leaves a 1px transparent margin all round
        GuiDraw.fill(handleX + 1, y + 1, handleX + HANDLE_WIDTH - 1, y + height - 1, hovered ? 0x82FFFFFF : 0xC2000000);
        GuiDraw.drawScrollingString(mc.fontRenderer, message, x + 2, y, x + width - 2, y + height,
                active ? GuiDraw.WHITE : GuiDraw.TEXT_INACTIVE);
    }

    @Override
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (button != 0 || !active || !isMouseOver(mouseX, mouseY)) return false;
        dragging = true;
        setValueFromMouse(mouseX);
        return true;
    }

    @Override
    public void mouseDragged(int mouseX, int mouseY, int button) {
        if (dragging) {
            setValueFromMouse(mouseX);
        }
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY, int button) {
        if (dragging) {
            dragging = false;
            GuiDraw.playPressSound();
        }
    }
}
