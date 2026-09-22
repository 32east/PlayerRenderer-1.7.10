package com.playerrenderer.config.gui.widget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

/** A line of white text; its tooltip shows while the mouse is over it. */
public class Label extends Widget {
    public String text;

    public Label(String text, FontRenderer font) {
        super(font.getStringWidth(text), 9);
        this.text = text;
    }

    @Override
    public void draw(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        if (!visible) return;
        width = mc.fontRenderer.getStringWidth(text);
        mc.fontRenderer.drawStringWithShadow(text, x, y, 0xFFFFFF);
    }
}
