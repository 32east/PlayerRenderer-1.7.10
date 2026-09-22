package com.playerrenderer.config.gui.widget;

import com.playerrenderer.config.gui.GuiDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiTextField;

import java.util.function.Consumer;

/**
 * A text field in the 1.21 version's style: grey frame (white when focused) over a half-transparent black fill.
 * The typing itself is vanilla's {@link GuiTextField}, with its own background switched off.
 */
public class ConfigTextField extends Widget {
    private final GuiTextField field;
    private Consumer<String> responder = s -> {
    };

    public ConfigTextField(int width, int height) {
        super(width, height);
        this.field = new GuiTextField(Minecraft.getMinecraft().fontRenderer, 0, 0, width - 8, 8);
        this.field.setEnableBackgroundDrawing(false);
        this.field.setMaxStringLength(64);
    }

    public void setResponder(Consumer<String> responder) {
        this.responder = responder;
    }

    public String getValue() {
        return field.getText();
    }

    /** Replaces the text without calling the responder. */
    public void setValue(String value) {
        if (!value.equals(field.getText())) {
            field.setText(value);
        }
    }

    public boolean isFocused() {
        return field.isFocused();
    }

    public void setFocused(boolean focused) {
        field.setFocused(focused);
    }

    private void syncPosition() {
        field.xPosition = x + 4;
        field.yPosition = y + (height - 8) / 2;
        field.width = width - 8;
    }

    @Override
    public void draw(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!visible) return;
        syncPosition();
        GuiDraw.box(x, y, width, height, field.isFocused() ? GuiDraw.WHITE : 0xFFA0A0A0, 0x82000000);
        field.drawTextBox();
    }

    @Override
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        if (!active) return false;
        syncPosition();
        boolean inside = isMouseOver(mouseX, mouseY);
        if (inside) {
            // The vanilla field only knows its text row; hand it a point on that row so it places the cursor
            // instead of treating a click on our frame as a click outside
            int clampedX = Math.max(field.xPosition, Math.min(mouseX, field.xPosition + field.width - 1));
            field.mouseClicked(clampedX, field.yPosition, button);
        }
        field.setFocused(inside);
        return inside;
    }

    @Override
    public boolean keyTyped(char typedChar, int keyCode) {
        if (!field.isFocused()) return false;
        String before = field.getText();
        boolean used = field.textboxKeyTyped(typedChar, keyCode);
        if (!before.equals(field.getText())) {
            responder.accept(field.getText());
        }
        return used;
    }

    @Override
    public void tick() {
        field.updateCursorCounter();
    }

    @Override
    public void unfocus() {
        field.setFocused(false);
    }
}
