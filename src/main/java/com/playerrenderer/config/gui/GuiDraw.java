package com.playerrenderer.config.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Drawing helpers for the config screens. The widget look (1px frame, translucent fill) is the 1.21 version's
 * retextured sprites redrawn with plain rectangles, colour for colour.
 */
public final class GuiDraw {
    public static final int WHITE = 0xFFFFFFFF;
    public static final int BLACK = 0xFF000000;
    /** Text colour of an inactive button in 1.21. */
    public static final int TEXT_INACTIVE = 0xFFA0A0A0;
    /** Tooltips are wrapped at this width, as in 1.21. */
    public static final int TOOLTIP_WIDTH = 170;

    private GuiDraw() {
    }

    public static void fill(int x1, int y1, int x2, int y2, int color) {
        if (x2 <= x1 || y2 <= y1) return;
        Gui.drawRect(x1, y1, x2, y2, color);
    }

    /** A 1px frame around the rectangle, drawn inside it. */
    public static void frame(int x, int y, int width, int height, int color) {
        fill(x, y, x + width, y + 1, color);
        fill(x, y + height - 1, x + width, y + height, color);
        fill(x, y + 1, x + 1, y + height - 1, color);
        fill(x + width - 1, y + 1, x + width, y + height - 1, color);
    }

    /** The frame-and-fill sprite used by buttons, sliders and text fields. */
    public static void box(int x, int y, int width, int height, int frameColor, int fillColor) {
        frame(x, y, width, height, frameColor);
        fill(x + 1, y + 1, x + width - 1, y + height - 1, fillColor);
    }

    public static void playPressSound() {
        Minecraft.getMinecraft().getSoundHandler()
                .playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
    }

    /**
     * Text centred between {@code left} and {@code right}; text too wide for the space scrolls back and forth,
     * like 1.21's {@code renderScrollingString}, instead of being cut off.
     */
    public static void drawScrollingString(FontRenderer font, String text, int left, int top, int right, int bottom, int color) {
        int textWidth = font.getStringWidth(text);
        int y = (top + bottom - 9) / 2 + 1;
        int available = right - left;
        if (textWidth <= available) {
            font.drawStringWithShadow(text, (left + right - textWidth) / 2, y, color);
            return;
        }
        int overflow = textWidth - available;
        double seconds = System.currentTimeMillis() / 1000.0;
        double period = Math.max(overflow * 0.5, 3.0);
        double phase = Math.sin(Math.PI / 2 * Math.cos(2 * Math.PI * seconds / period)) / 2.0 + 0.5;
        int shift = (int) Math.round(phase * overflow);
        scissor(left, top, right, bottom);
        font.drawStringWithShadow(text, left - shift, y, color);
        endScissor();
    }

    /** Clips drawing to a rectangle in GUI coordinates. */
    public static void scissor(int left, int top, int right, int bottom) {
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution res = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight);
        int scale = res.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left * scale, mc.displayHeight - bottom * scale,
                Math.max(0, (right - left) * scale), Math.max(0, (bottom - top) * scale));
    }

    public static void endScissor() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    /**
     * Translates a key and splits it into tooltip lines: at the literal {@code \n} the lang files use (1.7.10 does
     * not unescape them), then wrapped to {@link #TOOLTIP_WIDTH}. Formatting codes carry over to wrapped lines.
     */
    @SuppressWarnings("unchecked")
    public static List<String> tooltipLines(FontRenderer font, String key) {
        String text = I18n.format(key);
        List<String> lines = new ArrayList<>();
        for (String paragraph : TextUtil.splitLiteralNewlines(text)) {
            if (paragraph.isEmpty()) {
                lines.add("");
            } else {
                lines.addAll(font.listFormattedStringToWidth(paragraph, TOOLTIP_WIDTH));
            }
        }
        return lines;
    }
}
