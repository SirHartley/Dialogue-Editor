package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.BaseTooltipCreator;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class Ui {

    static final float INSET = 5f;
    static final float HEADING_H = 18f;
    static final float BUTTON_H = 24f;
    static final float HELP = 20f;
    static final String INS15 = Fonts.DEFAULT_SMALL;
    static final String ORB12 = Fonts.ORBITRON_12;
    static final Color GREEN = new Color(50, 130, 0);
    static final Color RED = new Color(160, 30, 20);

    private static final List<UIComponentAPI> TOOLTIPS = new ArrayList<>();

    private Ui() {
    }

    static Color base() {
        return Global.getSector().getPlayerFaction().getBaseUIColor();
    }

    static Color dark() {
        return Global.getSector().getPlayerFaction().getDarkUIColor();
    }

    static Color bright() {
        return Global.getSector().getPlayerFaction().getBrightUIColor();
    }

    static Color text() {
        return Misc.getTextColor();
    }

    static Color gray() {
        return Misc.getGrayColor();
    }

    static Color neg() {
        return Misc.getNegativeHighlightColor();
    }

    static Color fill(Color state) {
        return Misc.setAlpha(Misc.scaleColorOnly(state, 0.6f), 255);
    }

    static class Canvas extends BaseCustomUIPanelPlugin {

        interface Painter {
            void paint(PositionAPI pos, float alpha);
        }

        private final Painter below;
        protected PositionAPI pos;

        Canvas(Painter below) {
            this.below = below;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            pos = position;
        }

        @Override
        public void renderBelow(float alphaMult) {
            if (pos != null && below != null) below.paint(pos, alphaMult);
        }

        // buttons carry their action as the button id
        @Override
        public void buttonPressed(Object buttonId) {
            if (buttonId instanceof Runnable action) action.run();
        }

        // clicks and wheel turns that no child took stay in the panel and do not reach the dialog below
        protected void keepMouse(List<InputEventAPI> events) {
            if (pos == null) return;
            for (InputEventAPI event : events) {
                if (event.isConsumed() || !event.isMouseEvent() || event.isMouseMoveEvent()) continue;
                float x = event.getX(), y = event.getY();
                if (x >= pos.getX() && x <= pos.getX() + pos.getWidth() && y >= pos.getY() && y <= pos.getY() + pos.getHeight()) event.consume();
            }
        }
    }

    static CustomPanelAPI painted(CustomPanelAPI parent, float x, float y, float w, float h, Canvas.Painter below) {
        CustomPanelAPI panel = parent.createCustomPanel(w, h, new Canvas(below));
        parent.addComponent(panel).inTL(x, y);
        return panel;
    }

    // fold arrow of a list row: points right while shut, down while open; takes the click before what lies under it
    static void fold(CustomPanelAPI parent, float x, float y, float w, float h, boolean open, Runnable action) {
        CustomPanelAPI panel = parent.createCustomPanel(w, h, new Canvas((pos, alpha) -> {
            float left = Math.round(pos.getX() + 8f), top = Math.round(pos.getY() + pos.getHeight() / 2f) + 4f;
            begin(base(), alpha);
            GL11.glBegin(GL11.GL_TRIANGLES);
            if (open) {
                GL11.glVertex2f(left, top - 1f);
                GL11.glVertex2f(left + 8f, top - 1f);
                GL11.glVertex2f(left + 4f, top - 8f);
            } else {
                GL11.glVertex2f(left + 1f, top);
                GL11.glVertex2f(left + 8f, top - 4f);
                GL11.glVertex2f(left + 1f, top - 8f);
            }
            GL11.glEnd();
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }) {
            @Override
            public void processInput(List<InputEventAPI> events) {
                if (pos == null) return;
                for (InputEventAPI event : events) {
                    if (event.isConsumed() || !event.isLMBDownEvent() && !event.isLMBUpEvent() || !pos.containsEvent(event)) continue;
                    event.consume();
                    if (event.isLMBDownEvent()) action.run();
                }
            }
        });
        parent.addComponent(panel).inTL(x, y);
    }

    static void quad(float x, float y, float w, float h, Color c, float alpha) {
        if (w <= 0f || h <= 0f) return;
        begin(c, alpha);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(Math.round(x), Math.round(y));
        GL11.glVertex2f(Math.round(x), Math.round(y + h));
        GL11.glVertex2f(Math.round(x + w), Math.round(y + h));
        GL11.glVertex2f(Math.round(x + w), Math.round(y));
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    // a 1 px line loop sits on pixel centres, so it is drawn half a pixel in
    static void outline(float x, float y, float w, float h, Color c, float alpha) {
        if (w <= 1f || h <= 1f) return;
        begin(c, alpha);
        float left = Math.round(x) + 0.5f, bottom = Math.round(y) + 0.5f;
        float right = Math.round(x + w) - 0.5f, top = Math.round(y + h) - 0.5f;
        GL11.glBegin(GL11.GL_LINE_LOOP);
        GL11.glVertex2f(left, bottom);
        GL11.glVertex2f(left, top);
        GL11.glVertex2f(right, top);
        GL11.glVertex2f(right, bottom);
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void begin(Color c, float alpha) {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4ub((byte) c.getRed(), (byte) c.getGreen(), (byte) c.getBlue(), (byte) Math.round(c.getAlpha() * alpha));
    }

    static float width(String s, String font) {
        return Global.getSettings().computeStringWidth(s, font);
    }

    // longest prefix that fits w with "..." appended; 2 px slack because the engine clips at the exact width
    static String fit(String s, String font, float w) {
        String line = s.replace('\n', ' ');
        float max = w - 2f;
        if (line.isEmpty() || width(line, font) <= max) return line;
        int lo = 0;
        int hi = line.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (width(line.substring(0, mid).stripTrailing() + "...", font) <= max) lo = mid;
            else hi = mid - 1;
        }
        return lo == 0 ? "..." : line.substring(0, lo).stripTrailing() + "...";
    }

    // one line, fitted, centred vertically in a box of height h; the engine puts the odd pixel below, so floor
    static LabelAPI text(CustomPanelAPI p, float x, float y, float w, float h, String s, String font, Color c, Alignment align) {
        LabelAPI label = Global.getSettings().createLabel(fit(s, font, w), font);
        label.setColor(c);
        label.setAlignment(align);
        float textH = label.computeTextHeight("Ag");
        p.addComponent((UIComponentAPI) label).setSize(w, textH).inTL(x, y + (float) Math.floor((h - textH) / 2f));
        return label;
    }

    // width a button needs to show its label whole
    static float buttonWidth(String label) {
        return (float) Math.ceil(width(label, ORB12) + BUTTON_H / 2f + 4f);
    }

    // the 1 x 1 element only makes the tooltip and is never added
    static void tooltip(CustomPanelAPI p, UIComponentAPI target, float w, TooltipMakerAPI.TooltipLocation location, String... paragraphs) {
        tooltip(p, target, w, location, null, paragraphs);
    }

    // content is built each time the tooltip opens
    static void tooltip(CustomPanelAPI p, UIComponentAPI target, float w, TooltipMakerAPI.TooltipLocation location, Consumer<TooltipMakerAPI> content) {
        p.createUIElement(1f, 1f, false).addTooltipTo(new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object tooltipParam) {
                return w;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object tooltipParam) {
                opened(tooltip);
                content.accept(tooltip);
            }
        }, target, location);
    }

    // a tab of a tab bar; the selected one is lit
    static ButtonAPI tab(CustomPanelAPI p, float x, float y, float w, String label, boolean selected, Runnable action) {
        return button(p, x, y, w, label, selected ? bright() : base(), selected ? Misc.setAlpha(dark(), 255) : Misc.scaleAlpha(dark(), 0.6f), CutStyle.TOP, action);
    }

    static void tooltip(CustomPanelAPI p, UIComponentAPI target, float w, TooltipMakerAPI.TooltipLocation location, String title, String[] paragraphs) {
        p.createUIElement(1f, 1f, false).addTooltipTo(new BaseTooltipCreator() {
            @Override
            public float getTooltipWidth(Object tooltipParam) {
                return w;
            }

            @Override
            public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, Object tooltipParam) {
                opened(tooltip);
                if (title != null) tooltip.addPara(title, Misc.getHighlightColor(), 0f);
                for (int i = 0; i < paragraphs.length; i++) tooltip.addPara(paragraphs[i], i == 0 && title == null ? 0f : 10f);
            }
        }, target, location);
    }

    private static void opened(UIComponentAPI tooltip) {
        if (!TOOLTIPS.contains(tooltip)) TOOLTIPS.add(tooltip);
    }

    // a shown tooltip is a child of the screen's top panel and only its owner's advance takes it off, so it stays when the owner is removed first
    static void dropTooltips() {
        for (UIComponentAPI tooltip : TOOLTIPS) {
            UIPanelAPI parent = tooltip.getParent();
            if (parent != null) parent.removeComponent(tooltip);
        }
        TOOLTIPS.clear();
    }

    // one fitted line; the full text is the tooltip when it was cut
    static LabelAPI line(CustomPanelAPI p, float x, float y, float w, float h, String s, Color c) {
        LabelAPI label = text(p, x, y, w, h, s, INS15, c, Alignment.LMID);
        if (!label.getText().equals(s.replace('\n', ' '))) tooltip(p, (UIComponentAPI) label, Math.min(500f, w), TooltipMakerAPI.TooltipLocation.ABOVE, s);
        return label;
    }

    // black box with a 1 px border; children are placed from its outer edge
    static CustomPanelAPI strip(CustomPanelAPI parent, float x, float y, float w, float h) {
        return painted(parent, x, y, w, h, (pos, alpha) -> outline(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), dark(), alpha));
    }

    // area toggle: black with a border, filled while on
    static ButtonAPI toggle(CustomPanelAPI p, float x, float y, float w, float h, String label, boolean on, Runnable action) {
        TooltipMakerAPI element = p.createUIElement(w + INSET, h, false);
        ButtonAPI button = element.addAreaCheckbox(fit(label, ORB12, w - 8f), action, base(), dark(), bright(), w, h, 0f);
        p.addUIElement(element).inTL(x - INSET, y);
        button.setChecked(on);
        return button;
    }

    static ButtonAPI checkbox(CustomPanelAPI p, float x, float y, float w, float h, String label, boolean on, Runnable action) {
        TooltipMakerAPI element = p.createUIElement(w + INSET, h, false);
        ButtonAPI button = element.addCheckbox(w, h, fit(label, INS15, w - 30f), action, ButtonAPI.UICheckboxSize.SMALL, 0f);
        p.addUIElement(element).inTL(x - INSET, y);
        button.setChecked(on);
        return button;
    }

    // table head: dark bar, labels as {text, x, width, alignment}
    static void head(CustomPanelAPI parent, float x, float y, float w, Object[]... columns) {
        CustomPanelAPI bar = painted(parent, x, y, w, HEADING_H, (pos, alpha) -> quad(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), dark(), alpha));
        for (Object[] column : columns) {
            text(bar, (Float) column[1], 0f, (Float) column[2], HEADING_H, (String) column[0], ORB12, base(), (Alignment) column[3]);
        }
    }

    static void rule(CustomPanelAPI parent, float x, float y, float w) {
        painted(parent, x, y, w, 1f, (pos, alpha) -> quad(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), dark(), alpha));
    }

    // the game's ? icon; the size is read before any setSize
    static CustomPanelAPI helpIcon(CustomPanelAPI parent, float x, float y) {
        SpriteAPI sprite = Global.getSettings().getSprite("fleetScreen", "icon_more_info");
        float sw = sprite.getWidth();
        float sh = sprite.getHeight();
        return painted(parent, x, y, HELP, HELP, (pos, alpha) -> {
            if (sw <= 0f || sh <= 0f) return;
            float scale = Math.min(HELP / sw, HELP / sh);
            float dw = Math.round(sw * scale);
            float dh = Math.round(sh * scale);
            sprite.setSize(dw, dh);
            sprite.setColor(base());
            sprite.setAlphaMult(alpha);
            sprite.setNormalBlend();
            sprite.render(Math.round(pos.getX() + (HELP - dw) / 2f), Math.round(pos.getY() + (HELP - dh) / 2f));
        });
    }

    // centred vanilla heading; it draws 10 px wider than the width passed
    static LabelAPI heading(CustomPanelAPI p, float x, float y, float w, String title) {
        TooltipMakerAPI element = p.createUIElement(w, HEADING_H, false);
        LabelAPI label = element.addSectionHeading(fit(title, ORB12, w - 16f), base(), dark(), Alignment.MID, w - 10f, 0f);
        p.addUIElement(element).inTL(x, y);
        return label;
    }

    // tooltip elements place their first item 5 px in, so the element is 5 px wider and 5 px further left
    static ButtonAPI button(CustomPanelAPI p, float x, float y, float w, String label, Color fg, Color bg, Runnable action) {
        return button(p, x, y, w, label, fg, bg, CutStyle.ALL, action);
    }

    static ButtonAPI button(CustomPanelAPI p, float x, float y, float w, String label, Color fg, Color bg, CutStyle cut, Runnable action) {
        TooltipMakerAPI element = p.createUIElement(w + INSET, BUTTON_H, false);
        ButtonAPI button = element.addButton(fit(label, ORB12, w - BUTTON_H / 2f), action, fg, bg, Alignment.MID, cut, w, BUTTON_H, 0f);
        p.addUIElement(element).inTL(x - INSET, y);
        if (action == null) button.setEnabled(false);
        return button;
    }
}
