package com.playerrenderer.config.gui;

import com.playerrenderer.ClientSetup;
import com.playerrenderer.ModInfo;
import com.playerrenderer.PlayerRenderer;
import com.playerrenderer.config.Configs;
import com.playerrenderer.config.gui.widget.ConfigButton;
import com.playerrenderer.config.gui.widget.ConfigList;
import com.playerrenderer.config.gui.widget.Label;
import com.playerrenderer.config.gui.widget.Widget;
import com.playerrenderer.config.model.ConfigOption;
import com.playerrenderer.hud.PaperDollRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.playerrenderer.PlayerRenderer.CONFIGS;

/**
 * The settings screen: a tab per category, a scrolling list of options in each, and the doll drawn behind it all
 * so every change shows as it is made.
 */
public class ConfigScreen extends GuiScreen {
    public static final int TAB_BUTTON_HEIGHT = 24;
    private static final int ENTRY_HEIGHT = 30;
    private static final int LIST_WIDTH_OFFSET = -50;
    private static final int TAB_STRIP_MAX_WIDTH = 400;

    private final GuiScreen lastScreen;
    private final PaperDollRenderer previewHud = PaperDollRenderer.getInstance();
    private final List<? extends ConfigOption<?>> options;
    private final List<Tab> tabs = new ArrayList<>();
    private int currentTab;

    /** The constructor Forge's mod list calls for the "Config" button. */
    public ConfigScreen(GuiScreen lastScreen) {
        this(lastScreen, CONFIGS.getOptions());
    }

    public ConfigScreen(GuiScreen lastScreen, List<? extends ConfigOption<?>> options) {
        // Never nest: closing always goes back to what was open before the first config screen
        while (lastScreen instanceof ConfigScreen) {
            lastScreen = ((ConfigScreen) lastScreen).lastScreen;
        }
        this.lastScreen = lastScreen;
        this.options = options;
    }

    public GuiScreen getLastScreen() {
        return lastScreen;
    }

    /** One tab: its title and the list it shows. */
    public static final class Tab {
        public final String category;
        public final String title;
        public final ConfigList list;
        public int x, width;

        Tab(String category, String title, ConfigList list) {
            this.category = category;
            this.title = title;
            this.list = list;
        }
    }

    public List<Tab> getTabs() {
        return tabs;
    }

    public int getCurrentTab() {
        return currentTab;
    }

    public void selectTab(int index) {
        if (index >= 0 && index < tabs.size()) {
            currentTab = index;
            // Kept up to date, not just on close: a window resize runs initGui again and reads it back
            CONFIGS.lastConfigTabIdx.setValue(index);
        }
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        tabs.clear();
        Map<String, Tab> byCategory = new LinkedHashMap<>();
        for (ConfigOption<?> option : options) {
            if (option.getCategory().equals(Configs.HIDDEN_CATEGORY)) continue;
            ConfigList.Entry entry = ConfigWidgetRegistry.getConfigEntry(option);
            if (entry == null) {
                ModInfo.LOGGER.error("Could not find widget for option {}", option.getId());
                continue;
            }
            Tab tab = byCategory.get(option.getCategory());
            if (tab == null) {
                String title = I18n.format("config." + ModInfo.namespaceOf(option.getCategory()) + ".category."
                        + ModInfo.pathOf(option.getCategory()));
                tab = new Tab(option.getCategory(), title, new ConfigList(width, height - TAB_BUTTON_HEIGHT, TAB_BUTTON_HEIGHT, ENTRY_HEIGHT));
                byCategory.put(option.getCategory(), tab);
                tabs.add(tab);
            }
            tab.list.addEntry(entry);

            if (option == CONFIGS.displayPaperDoll) {
                tab.list.addEntry(getPresetsConfigEntry());
                tab.list.addEntry(getVisualConfigEditorLabelEntry());
            }
        }
        if (tabs.isEmpty()) {
            tabs.add(new Tab("", "", new ConfigList(width, height - TAB_BUTTON_HEIGHT, TAB_BUTTON_HEIGHT, ENTRY_HEIGHT)));
        }

        int tabIdx = CONFIGS.lastConfigTabIdx.getValue();
        if (tabIdx < 0 || tabIdx >= tabs.size()) {
            CONFIGS.lastConfigTabIdx.setValue(tabIdx = 0); // will be saved when the screen closes
        }
        currentTab = tabIdx;
        repositionElements();
    }

    private void repositionElements() {
        for (Tab tab : tabs) {
            tab.list.setSize(width, height - TAB_BUTTON_HEIGHT);
            tab.list.setRowWidth(width + LIST_WIDTH_OFFSET);
        }
        // 1.21's TabNavigationBar: the strip is at most 400 wide less a 14px margin each side, tabs share it evenly
        int stripWidth = Math.min(TAB_STRIP_MAX_WIDTH, width) - 28;
        int tabWidth = (stripWidth / tabs.size()) & ~1;
        int stripLeft = (width - tabWidth * tabs.size()) / 2;
        for (int i = 0; i < tabs.size(); i++) {
            tabs.get(i).x = stripLeft + i * tabWidth;
            tabs.get(i).width = tabWidth;
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    /** Closes the screen, keeping the settings. Same as pressing Escape. */
    public void close() {
        // -1 would become 0 after validation
        CONFIGS.lastConfigTabIdx.setValue(currentTab);
        mc.displayGuiScreen(lastScreen);
        PlayerRenderer.saveConfig();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return CONFIGS.pauseGameOnConfigScreen.getValue();
    }

    private ConfigList currentList() {
        return tabs.get(currentTab).list;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (mc.theWorld != null) {
            // Only in game: the doll behind the settings, dimmed along with the world
            previewHud.render(partialTicks);
            GuiDraw.fill(0, 0, width, height, 0x40000000);
        } else {
            drawBackground(0);
        }

        // Same order as 1.21: the tab bar first, then the list, whose header separator runs over the tabs' feet
        drawTabs(mouseX, mouseY);
        currentList().render(mc, mouseX, mouseY, partialTicks);

        Widget tooltip = currentList().getTooltipWidget(mouseX, mouseY);
        if (tooltip != null) {
            drawHoveringText(GuiDraw.tooltipLines(fontRendererObj, tooltip.tooltipKey), mouseX, mouseY, fontRendererObj);
        }
    }

    /** Tabs drawn from 1.21's tab sprites, pixel for pixel: the selected tab is open at the bottom. */
    private void drawTabs(int mouseX, int mouseY) {
        Tab first = tabs.get(0);
        Tab last = tabs.get(tabs.size() - 1);
        int separatorY = TAB_BUTTON_HEIGHT - 2;
        GuiDraw.fill(0, separatorY, first.x, separatorY + 1, 0x33FFFFFF);
        GuiDraw.fill(0, separatorY + 1, first.x, separatorY + 2, 0xBF000000);
        GuiDraw.fill(last.x + last.width, separatorY, width, separatorY + 1, 0x33FFFFFF);
        GuiDraw.fill(last.x + last.width, separatorY + 1, width, separatorY + 2, 0xBF000000);

        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            boolean selected = i == currentTab;
            boolean hovered = mouseX >= tab.x && mouseX < tab.x + tab.width && mouseY >= 0 && mouseY < TAB_BUTTON_HEIGHT;
            int x = tab.x, w = tab.width, h = TAB_BUTTON_HEIGHT;
            int inner = hovered ? 0xFFFFFFFF : 0x33FFFFFF;
            if (selected) {
                GuiDraw.frame(x, 0, w, h - 2, 0xBF000000);
                GuiDraw.frame(x + 1, 1, w - 2, h - 3, inner);
                // The open bottom: only the corner columns continue into the separator rows
                GuiDraw.fill(x, h - 2, x + 2, h - 1, 0x33FFFFFF);
                GuiDraw.fill(x + w - 2, h - 2, x + w, h - 1, 0x33FFFFFF);
                GuiDraw.fill(x, h - 1, x + 2, h, 0xBF000000);
                GuiDraw.fill(x + w - 2, h - 1, x + w, h, 0xBF000000);
                GuiDraw.fill(x + 2, 2, x + w - 2, h, 0x40000000);
            } else {
                GuiDraw.frame(x, 4, w, h - 6, 0xBF000000);
                GuiDraw.frame(x + 1, 5, w - 2, h - 8, inner);
                GuiDraw.fill(x + 2, 6, x + w - 2, h - 3, 0xDB000000);
                GuiDraw.fill(x, h - 2, x + w, h - 1, 0x33FFFFFF);
                GuiDraw.fill(x, h - 1, x + w, h, 0xBF000000);
            }
            int textTop = selected ? 0 : 3;
            GuiDraw.drawScrollingString(fontRendererObj, tab.title, x + 1, textTop, x + w - 1, h, GuiDraw.WHITE);
            if (selected) {
                int underline = Math.min(fontRendererObj.getStringWidth(tab.title), w - 4);
                int ux = x + (w - underline) / 2;
                GuiDraw.fill(ux, h - 2, ux + underline, h - 1, GuiDraw.WHITE);
            }
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (mouseY < TAB_BUTTON_HEIGHT) {
            for (int i = 0; i < tabs.size(); i++) {
                Tab tab = tabs.get(i);
                if (button == 0 && mouseX >= tab.x && mouseX < tab.x + tab.width) {
                    if (i != currentTab) {
                        GuiDraw.playPressSound();
                        selectTab(i);
                    }
                    return;
                }
            }
        }
        currentList().mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void mouseMovedOrUp(int mouseX, int mouseY, int button) {
        if (button >= 0) {
            currentList().mouseReleased(mouseX, mouseY, button);
        }
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long timeSinceLastClick) {
        currentList().mouseDragged(mouseX, mouseY, button);
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int mouseX = Mouse.getEventX() * width / mc.displayWidth;
            int mouseY = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            currentList().mouseScrolled(mouseX, mouseY, Math.signum(wheel));
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (currentList().keyTyped(typedChar, keyCode)) {
            return;
        }
        int openKey = ClientSetup.OPEN_CONFIG_GUI.getKeyCode();
        if (keyCode == Keyboard.KEY_ESCAPE || (openKey != Keyboard.KEY_NONE && keyCode == openKey)) {
            close();
        }
    }

    @Override
    public void updateScreen() {
        currentList().tick();
    }

    private ConfigList.Entry getPresetsConfigEntry() {
        final int buttonWidth = 70, gap = 10, buttonHeight = 20, labelYOffset = 7;
        final Label presetLabel = new Label(I18n.format("config." + ModInfo.MOD_ID + ".option.presets"), fontRendererObj);
        presetLabel.tooltipKey = "config." + ModInfo.MOD_ID + ".option.presets.desc";
        final ConfigButton topLeft = new ConfigButton(buttonWidth, buttonHeight, getPresetText("top_left"), getPresetPressAction(CONFIGS.topLeft));
        final ConfigButton topRight = new ConfigButton(buttonWidth, buttonHeight, getPresetText("top_right"), getPresetPressAction(CONFIGS.topRight));
        final ConfigButton bottomLeft = new ConfigButton(buttonWidth, buttonHeight, getPresetText("bottom_left"), getPresetPressAction(CONFIGS.bottomLeft));
        final ConfigButton bottomRight = new ConfigButton(buttonWidth, buttonHeight, getPresetText("bottom_right"), getPresetPressAction(CONFIGS.bottomRight));
        final List<Widget> children = Arrays.<Widget>asList(topLeft, topRight, bottomLeft, bottomRight);
        return new ConfigList.Entry() {
            @Override
            public List<Widget> children() {
                return children;
            }

            @Override
            public List<Widget> tooltipWidgets() {
                return Arrays.<Widget>asList(presetLabel);
            }

            @Override
            public void render(net.minecraft.client.Minecraft mc, int index, int y, int x, int entryWidth, int entryHeight,
                               int mouseX, int mouseY, boolean hovered, float partialTicks) {
                presetLabel.setPosition(x, y + labelYOffset);
                topLeft.setPosition(x + entryWidth - buttonWidth * 4 - gap * 3, y);
                topRight.setPosition(x + entryWidth - buttonWidth * 3 - gap * 2, y);
                bottomLeft.setPosition(x + entryWidth - buttonWidth * 2 - gap, y);
                bottomRight.setPosition(x + entryWidth - buttonWidth, y);
                presetLabel.draw(mc, mouseX, mouseY, partialTicks);
                for (Widget child : children) child.draw(mc, mouseX, mouseY, partialTicks);
            }
        };
    }

    private ConfigList.Entry getVisualConfigEditorLabelEntry() {
        final int buttonWidth = 140, buttonHeight = 20;
        final ConfigButton visualConfigEditorButton = new ConfigButton(buttonWidth, buttonHeight,
                I18n.format("config." + ModInfo.MOD_ID + ".button.visual_config_editor"),
                button -> mc.displayGuiScreen(new VisualConfigEditorScreen(this)));
        if (mc.theWorld == null) {
            visualConfigEditorButton.active = false;
            visualConfigEditorButton.tooltipKey = "config." + ModInfo.MOD_ID + ".option.visual_config_editor_not_available.desc";
        } else {
            visualConfigEditorButton.tooltipKey = "config." + ModInfo.MOD_ID + ".option.visual_config_editor.desc";
        }
        final List<Widget> children = Arrays.<Widget>asList(visualConfigEditorButton);
        return new ConfigList.Entry() {
            @Override
            public List<Widget> children() {
                return children;
            }

            @Override
            public void render(net.minecraft.client.Minecraft mc, int index, int y, int x, int entryWidth, int entryHeight,
                               int mouseX, int mouseY, boolean hovered, float partialTicks) {
                visualConfigEditorButton.setPosition((x + entryWidth - buttonWidth) / 2, y);
                visualConfigEditorButton.draw(mc, mouseX, mouseY, partialTicks);
            }
        };
    }

    private static String getPresetText(String text) {
        return I18n.format("config." + ModInfo.MOD_ID + ".presets." + text);
    }

    private java.util.function.Consumer<ConfigButton> getPresetPressAction(Configs.Presets presets) {
        return ignored -> {
            presets.load();
            // Rebuild every widget, so they all show the values the preset just set
            int tabIdx = currentTab;
            initGui();
            selectTab(tabIdx);
        };
    }
}
