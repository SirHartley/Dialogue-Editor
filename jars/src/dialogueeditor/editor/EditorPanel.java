package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.campaign.rules.Option;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.ConversationHistory;
import dialogueeditor.tracking.DialogueTracker;
import org.apache.log4j.Logger;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// overlay on the dialog's visual panel; ctrl+e opens and closes it
public final class EditorPanel {

    private static final Logger log = Global.getLogger(EditorPanel.class);

    // illustrated entities' custom visual panels are 600 wide
    private static final float WIDTH = 600f;
    private static final float MARGIN = 10f;
    private static final float GAP = 6f;
    private static final float LINE_H = 20f;
    private static final float ROW_H = 20f;
    private static final float ROW_GAP = 2f;
    private static final float COLOUR_FIELD_H = 28f;
    private static final String[] PRESETS = {null, "highlight", "good", "bad", "gray", "story"};

    private static EditorPanel open;

    private final InteractionDialogAPI dialog;
    private final CustomPanelAPI root;
    private CustomPanelAPI body;
    private TooltipMakerAPI listElement;

    private List<Entry> entries = new ArrayList<>();
    private int selected = -1;
    private float listOffset;
    private List<MultilineTextField> focusGroup = new ArrayList<>();
    private MultilineTextField field;
    private MultilineTextField colourField;
    private String status = "";
    private Color statusColor = Misc.getGrayColor();
    private boolean stale;

    public static void toggle(InteractionDialogAPI dialog) {
        if (open != null && open.dialog == dialog) {
            open.close();
            return;
        }
        open = new EditorPanel(dialog);
    }

    // an option click ran its rules; the list follows on the next frame, outside the click
    public static void stepShown(InteractionDialogAPI dialog) {
        if (open != null && open.dialog == dialog) open.stale = true;
    }

    public static void dialogClosed(Object dialog) {
        if (open != null && open.dialog == dialog) open = null;
    }

    // the dialog impl is a UIPanelAPI and puts its visual panel right of the text panel, 10 px apart
    private EditorPanel(InteractionDialogAPI dialog) {
        this.dialog = dialog;
        UIComponentAPI textPanel = (UIComponentAPI) dialog.getTextPanel();
        PositionAPI host = ((UIComponentAPI) dialog).getPosition();
        PositionAPI text = textPanel.getPosition();
        float room = host.getX() + host.getWidth() - text.getX() - text.getWidth() - 20f;
        float w = Math.round(Math.max(360f, Math.min(WIDTH, room)));
        float h = Math.round(text.getHeight());
        root = Global.getSettings().createCustom(w, h, new Root());
        ((UIPanelAPI) dialog).addComponent(root).rightOfTop(textPanel, 10f);
        load();
        rebuild();
    }

    // the dialog adds fleet info and pictures as its own children, after the editor, and tells no one; the panels iterate a copy of their children
    private void keepOnTop() {
        UIPanelAPI host = (UIPanelAPI) dialog;
        List<UIComponentAPI> children = host.getChildrenCopy2();
        if (children.isEmpty() || children.get(children.size() - 1) == root) return;
        host.removeComponent(root);
        host.addComponent(root).rightOfTop((UIComponentAPI) dialog.getTextPanel(), 10f);
    }

    private void close() {
        ((UIPanelAPI) dialog).removeComponent(root);
        open = null;
    }

    private final class Root extends Ui.Canvas {

        Root() {
            super((pos, alpha) -> {
                Ui.quad(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), Color.BLACK, alpha);
                Ui.outline(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), Ui.dark(), alpha);
            });
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            keepMouse(events);
        }

        // runs after the children advanced, so the body can be swapped here
        @Override
        public void advance(float amount) {
            keepOnTop();
            if (stale) reload();
        }
    }

    private void load() {
        List<DialogueTracker.Shown> shown = DialogueTracker.shown(dialog.getTextPanel());
        List<RuleAPI> rules = DialogueTracker.rules();
        Set<String> ids = new LinkedHashSet<>();
        Map<String, List<String>> loaded = new HashMap<>();
        for (RuleAPI rule : rules) {
            ids.add(rule.getId());
            loaded.put(rule.getId(), rule.getText());
        }
        for (DialogueTracker.Shown paragraph : shown) {
            ids.add(paragraph.ruleId());
            if (paragraph.rule() != null) loaded.put(paragraph.ruleId(), paragraph.rule().getText());
        }
        RuleFiles.Lookup lookup = RuleFiles.find(ids, loaded);
        List<String> errors = new ArrayList<>(lookup.errors());
        for (RuleFiles.Source source : lookup.sources().values()) {
            try {
                PendingEdits.replay(source);
            } catch (RowEdits.EditException ex) {
                errors.add(source.file().label() + ", row " + source.rowId() + ": " + ex.getMessage());
            }
        }

        entries = new ArrayList<>(options(rules, lookup.sources()));
        for (DialogueTracker.Shown paragraph : shown) {
            RuleFiles.Source source = lookup.sources().get(paragraph.ruleId());
            entries.add(paragraph.command() == null ? new TextEntry(paragraph, source) : new CommandTextEntry(paragraph, source));
        }
        for (String error : errors) log.warn(error);
        if (!errors.isEmpty()) setStatus(errors.get(0), Ui.neg());
        select(entries.isEmpty() ? -1 : 0);
    }

    private void reload() {
        stale = false;
        load();
        listElement = null;
        listOffset = 0f;
        rebuild();
    }

    // rules run oldest first: a rule adds its options, then its script may relabel or colour them
    private List<OptionEntry> options(List<RuleAPI> rules, Map<String, RuleFiles.Source> sources) {
        OptionPanelAPI panel = dialog.getOptionPanel();
        Map<String, OptionEntry> byId = new LinkedHashMap<>();
        Map<String, Object[]> colours = new HashMap<>();
        for (RuleAPI rule : rules) {
            RuleFiles.Source source = sources.get(rule.getId());
            for (Option option : rule.getOptions()) {
                if (panel.hasOption(option.id)) byId.put(option.id, new OptionEntry(option.id, rule, option, option.text, source));
            }
            if (source == null) continue;
            for (RowEdits.ScriptLine line : RowEdits.script(source.cell("script"))) {
                String id = line.arg(0);
                if (id == null || line.arg(1) == null || !panel.hasOption(id)) continue;
                if (line.command().equals("SetOptionText")) byId.put(id, new OptionEntry(id, rule, null, line.arg(1), source));
                else if (line.command().equals("SetOptionColor")) colours.put(id, new Object[]{rule, source, line.arg(1)});
            }
        }
        for (OptionEntry entry : byId.values()) {
            Object[] colour = colours.get(entry.id());
            if (colour != null) entry.colourLine((RuleAPI) colour[0], (RuleFiles.Source) colour[1], (String) colour[2]);
        }
        return new ArrayList<>(byId.values());
    }

    private void select(int index) {
        selected = index;
        focusGroup = new ArrayList<>();
        Entry entry = selectedEntry();
        field = entry == null ? null : new MultilineTextField(entry.text(), focusGroup);
        colourField = entry instanceof OptionEntry option ? new MultilineTextField(option.colour() == null ? "" : option.colour(), focusGroup) : null;
    }

    private Entry selectedEntry() {
        return selected >= 0 && selected < entries.size() ? entries.get(selected) : null;
    }

    private void setStatus(String text, Color color) {
        status = text;
        statusColor = color;
    }

    private void rebuild() {
        if (listElement != null && listElement.getExternalScroller() != null) listOffset = listElement.getExternalScroller().getYOffset();
        if (body != null) root.removeComponent(body);
        float w = root.getPosition().getWidth();
        float h = root.getPosition().getHeight();
        body = root.createCustomPanel(w, h, new Ui.Canvas(null));
        build(body, w, h);
        root.addComponent(body).inTL(0f, 0f);

        ScrollPanelAPI scroller = listElement.getExternalScroller();
        if (scroller != null) {
            float max = Math.max(0f, listElement.getHeightSoFar() - listElement.getPosition().getHeight());
            scroller.setYOffset(Math.max(0f, Math.min(max, listOffset)));
        }
    }

    private void build(CustomPanelAPI p, float w, float h) {
        float x = MARGIN;
        float iw = w - 2f * MARGIN;
        float y = MARGIN;
        Ui.heading(p, x, y, iw, "Dialogue editor");
        y += Ui.HEADING_H + GAP;

        int rows = Math.max(3, (int) Math.floor((h * 0.36f + ROW_GAP) / (ROW_H + ROW_GAP)));
        float listH = rows * (ROW_H + ROW_GAP) - ROW_GAP;
        buildList(p, x, y, iw, listH);
        y += listH + GAP + 4f;

        float buttonsY = h - MARGIN - Ui.BUTTON_H;
        float statusY = buttonsY - GAP - LINE_H;
        LabelAPI statusLabel = Ui.text(p, x, statusY, iw, LINE_H, status, Ui.INS15, statusColor, Alignment.LMID);
        if (!statusLabel.getText().equals(status.replace('\n', ' '))) Ui.tooltip(p, (UIComponentAPI) statusLabel, Math.min(500f, iw), status);
        buildButtons(p, x, buttonsY, iw);

        Entry entry = selectedEntry();
        if (entry == null) return;
        String readOnly = entry.readOnly();
        Ui.text(p, x, y, iw, LINE_H, readOnly != null ? readOnly : entry.where(), Ui.INS15, readOnly != null ? Ui.neg() : Ui.gray(), Alignment.LMID);
        y += LINE_H + 4f;

        float colourH = entry instanceof OptionEntry ? GAP + LINE_H + 4f + presetRows(iw) * (Ui.BUTTON_H + 4f) + COLOUR_FIELD_H : 0f;
        float fieldH = Math.max(40f, statusY - GAP - y - colourH);
        CustomPanelAPI box = p.createCustomPanel(iw, fieldH, field);
        p.addComponent(box).inTL(x, y);
        y += fieldH;

        if (entry instanceof OptionEntry option) buildColour(p, option, x, y + GAP, iw);
    }

    private void buildList(CustomPanelAPI p, float x, float y, float w, float h) {
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        listElement = holder.createUIElement(w + Ui.INSET, h, true);
        float rowW = w - 10f;
        if (entries.isEmpty()) {
            CustomPanelAPI row = holder.createCustomPanel(rowW, ROW_H, new Ui.Canvas(null));
            Ui.text(row, 8f, 0f, rowW - 16f, ROW_H, "Nothing shown from rules yet", Ui.INS15, Ui.gray(), Alignment.LMID);
            listElement.addCustom(row, 0f);
        }
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            int index = i;
            CustomPanelAPI row = holder.createCustomPanel(rowW, ROW_H, new Ui.Canvas(null));
            TooltipMakerAPI area = row.createUIElement(rowW + Ui.INSET, ROW_H, false);
            ButtonAPI button = area.addAreaCheckbox("", (Runnable) () -> {
                select(index);
                rebuild();
            }, Ui.base(), Ui.dark(), Ui.bright(), rowW, ROW_H, 0f);
            row.addUIElement(area).inTL(-Ui.INSET, 0f);
            button.setChecked(i == selected);
            Color color = entry.readOnly() != null ? Ui.gray() : Ui.text();
            Ui.text(row, 8f, 0f, 80f, ROW_H, entry.kind(), Ui.INS15, Ui.gray(), Alignment.LMID);
            Ui.text(row, 92f, 0f, rowW - 100f, ROW_H, entry.preview(), Ui.INS15, color, Alignment.LMID);
            listElement.addCustom(row, i == 0 ? 0f : ROW_GAP);
        }
        holder.addUIElement(listElement).inTL(-Ui.INSET, 0f);
    }

    private void buildColour(CustomPanelAPI p, OptionEntry option, float x, float y, float w) {
        String where = option.colourWhere();
        String current = "Colour: " + (option.colour() == null ? "default" : option.colour());
        Ui.text(p, x, y, w, LINE_H, where == null ? current + ", read only" : current + "  (" + where + ")", Ui.INS15,
                where == null ? Ui.neg() : Ui.gray(), Alignment.LMID);
        y += LINE_H + 4f;

        int rows = presetRows(w);
        int perRow = (PRESETS.length + rows - 1) / rows;
        float bw = (float) Math.floor((w - 4f * (perRow - 1)) / perRow);
        for (int i = 0; i < PRESETS.length; i++) {
            String preset = PRESETS[i];
            Runnable action = where == null ? null : () -> colour(option, preset);
            Ui.button(p, x + (i % perRow) * (bw + 4f), y + (i / perRow) * (Ui.BUTTON_H + 4f), bw, presetName(preset),
                    presetColor(preset), Ui.dark(), action);
        }
        y += rows * (Ui.BUTTON_H + 4f);

        float setW = 96f;
        CustomPanelAPI box = p.createCustomPanel(w - setW - 4f, COLOUR_FIELD_H, colourField);
        p.addComponent(box).inTL(x, y);
        Runnable set = where == null ? null : () -> {
            String token = colourField.getText().trim();
            colour(option, token.isEmpty() ? null : token);
        };
        Ui.button(p, x + w - setW, y + (float) Math.floor((COLOUR_FIELD_H - Ui.BUTTON_H) / 2f), setW, "Set colour", Ui.base(), Ui.dark(), set);
    }

    // one row when every name fits, else two
    private static int presetRows(float w) {
        float bw = (float) Math.floor((w - 4f * (PRESETS.length - 1)) / PRESETS.length);
        for (String preset : PRESETS) {
            if (Ui.buttonWidth(presetName(preset)) > bw) return 2;
        }
        return 1;
    }

    private static String presetName(String preset) {
        return preset == null ? "Default" : Character.toUpperCase(preset.charAt(0)) + preset.substring(1);
    }

    private static Color presetColor(String preset) {
        if (preset == null) return Misc.getButtonTextColor();
        return new Misc.Token(preset, Misc.TokenType.LITERAL).getColor(null);
    }

    // apply and save left, back refresh close right; equal widths unless a label needs more
    private void buildButtons(CustomPanelAPI p, float x, float y, float w) {
        int pending = PendingEdits.size();
        String[] labels = {"Apply", pending == 0 ? "Save" : "Save (" + pending + ")", "Back", "Refresh", "Close"};
        float[] widths = new float[labels.length];
        float uniform = (float) Math.min(110f, Math.floor((w - 16f) / 5f));
        float needed = 0f;
        boolean fits = true;
        for (int i = 0; i < labels.length; i++) {
            widths[i] = Ui.buttonWidth(labels[i]);
            needed += widths[i];
            fits &= widths[i] <= uniform;
        }
        float spare = w - 16f - needed;
        for (int i = 0; i < labels.length; i++) {
            widths[i] = fits || spare < 0f ? uniform : widths[i] + (float) Math.floor(spare / labels.length);
        }
        Entry entry = selectedEntry();
        Runnable apply = entry == null || entry.readOnly() != null ? null : this::apply;
        Ui.button(p, x, y, widths[0], labels[0], Ui.text(), Ui.fill(Ui.GREEN), apply);
        Ui.button(p, x + widths[0] + 4f, y, widths[1], labels[1], Ui.text(), Ui.fill(Ui.GREEN), pending == 0 ? null : this::save);
        float right = x + w;
        Ui.button(p, right - widths[4], y, widths[4], labels[4], Ui.base(), Ui.dark(), this::close);
        right -= widths[4] + 4f;
        Ui.button(p, right - widths[3], y, widths[3], labels[3], Ui.base(), Ui.dark(), () -> {
            load();
            rebuild();
        });
        right -= widths[3] + 4f;
        Ui.button(p, right - widths[2], y, widths[2], labels[2], Ui.base(), Ui.dark(), ConversationHistory.previous(dialog) == null ? null : this::back);
    }

    private void apply() {
        Entry entry = selectedEntry();
        try {
            String warning = entry.apply(field.getText(), dialog);
            setStatus(warning != null ? warning : "Applied, " + PendingEdits.size() + " unsaved", warning != null ? Misc.getHighlightColor() : Misc.getPositiveHighlightColor());
        } catch (RowEdits.EditException ex) {
            setStatus(ex.getMessage(), Ui.neg());
        } catch (RuntimeException ex) {
            failed(ex);
        }
        rebuild();
    }

    // a staged edit stays staged, only the running game missed it
    private void failed(RuntimeException ex) {
        log.error("Dialogue editor failed to apply an edit", ex);
        setStatus("Error, see starsector.log: " + ex, Ui.neg());
    }

    private void colour(OptionEntry option, String token) {
        try {
            String warning = option.applyColour(token, dialog);
            colourField = new MultilineTextField(token == null ? "" : token, focusGroup);
            setStatus(warning != null ? warning : "Colour applied, " + PendingEdits.size() + " unsaved", warning != null ? Misc.getHighlightColor() : Misc.getPositiveHighlightColor());
        } catch (RowEdits.EditException ex) {
            setStatus(ex.getMessage(), Ui.neg());
        } catch (RuntimeException ex) {
            failed(ex);
        }
        rebuild();
    }

    private void back() {
        String previous = ConversationHistory.previous(dialog);
        try {
            ConversationHistory.back(dialog);
            setStatus("Back to " + previous, Misc.getPositiveHighlightColor());
        } catch (IllegalStateException ex) {
            setStatus(ex.getMessage(), Ui.neg());
        } catch (RuntimeException ex) {
            log.error("Dialogue editor failed to go back", ex);
            setStatus("Error, see starsector.log: " + ex, Ui.neg());
        }
        reload();
    }

    private void save() {
        List<String> report = PendingEdits.save();
        for (String line : report) log.info(line);
        boolean failed = PendingEdits.size() > 0;
        setStatus(String.join(" | ", report), failed ? Ui.neg() : Misc.getPositiveHighlightColor());
        rebuild();
    }
}
