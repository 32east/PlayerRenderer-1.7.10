package com.playerrenderer.config.gui;

import com.playerrenderer.PlayerRenderer;
import com.playerrenderer.config.model.RangedConfigOption;
import com.playerrenderer.hud.PaperDollRenderer;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

import static com.playerrenderer.PlayerRenderer.CONFIGS;

/**
 * Moves the doll with the mouse: left drag moves it, right drag turns it, the wheel resizes it. Guide lines mark
 * the screen centre and a 10px margin.
 */
public class VisualConfigEditorScreen extends GuiScreen {
    private static final int LINE_COLOR = 0xA6FFFFFF;
    private static final int BORDER_MARGIN = 10;
    /** Size change per wheel notch, as in the 1.21 version. */
    public static final double SIZE_PER_NOTCH = 1.0 / 80.0;

    private final GuiScreen lastScreen;
    private final PaperDollRenderer paperDollRenderer = PaperDollRenderer.getInstance();
    private int lastMouseX, lastMouseY;

    public VisualConfigEditorScreen(GuiScreen lastScreen) {
        this.lastScreen = lastScreen;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        // Horizontal line of the cross; the -1 centres it, more or less
        GuiDraw.fill(0, height / 2 - 1, width, height / 2, LINE_COLOR);
        // Vertical line of the cross
        GuiDraw.fill(width / 2, 0, width / 2 + 1, height, LINE_COLOR);
        // The margin frame
        GuiDraw.fill(0, height - BORDER_MARGIN, width, height - BORDER_MARGIN + 1, LINE_COLOR);
        GuiDraw.fill(0, BORDER_MARGIN, width, BORDER_MARGIN + 1, LINE_COLOR);
        GuiDraw.fill(width - BORDER_MARGIN, 0, width - BORDER_MARGIN + 1, height, LINE_COLOR);
        GuiDraw.fill(BORDER_MARGIN, 0, BORDER_MARGIN + 1, height, LINE_COLOR);
        paperDollRenderer.render(partialTicks);
    }

    /** Leaves the editor. Back in the config screen, the widgets are rebuilt to show the new values. */
    public void close() {
        PlayerRenderer.saveConfig();
        if (lastScreen instanceof ConfigScreen) {
            mc.displayGuiScreen(new ConfigScreen(((ConfigScreen) lastScreen).getLastScreen(), CONFIGS.getOptions()));
        } else {
            mc.displayGuiScreen(lastScreen);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == org.lwjgl.input.Keyboard.KEY_ESCAPE) {
            close();
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long timeSinceLastClick) {
        drag(button, mouseX - lastMouseX, mouseY - lastMouseY);
        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    /**
     * Applies a drag of (dx, dy) GUI pixels. The left button moves the doll so it follows the cursor exactly (the
     * 1.21 version used a fixed 0.0015 per pixel, which lags on tall screens); the right button turns it a degree
     * per pixel.
     */
    public void drag(int button, int dx, int dy) {
        if (button == 0) {
            nudge(CONFIGS.offsetX, dx / (double) width);
            nudge(CONFIGS.offsetY, dy / (double) height);
        } else if (button == 1) {
            nudge(CONFIGS.rotationY, dx);
        }
    }

    /** Applies wheel notches: positive grows the doll. */
    public void scroll(double notches) {
        nudge(CONFIGS.size, notches * SIZE_PER_NOTCH);
    }

    private static void nudge(RangedConfigOption<Double> option, double delta) {
        if (delta == 0) return;
        option.setValue(Math.max(option.getMin(), Math.min(option.getMax(), option.getValue() + delta)));
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            // Windows reports 120 per notch; some systems report less, which still counts as one
            scroll(Math.abs(wheel) < 120 ? Math.signum(wheel) : wheel / 120.0);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return CONFIGS.pauseGameOnConfigScreen.getValue();
    }
}
