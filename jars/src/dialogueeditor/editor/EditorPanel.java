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
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowHighlights;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.TextChecks;
import dialogueeditor.tracking.ConversationHistory;
import dialogueeditor.tracking.DialogueTracker;
import dialogueeditor.tracking.RulesReloadPatch;
import org.apache.log4j.Logger;

import java.awt.Color;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

// overlay on the dialog's visual panel; ctrl+e opens and closes it
public final class EditorPanel {

    private static final Logger log = Global.getLogger(EditorPanel.class);

    // illustrated entities' custom visual panels are 600 wide
    private static final float WIDTH = 600f;
    private static final float MARGIN = 10f;
    static final float GAP = 8f;
    private static final float SECTION = 16f;
    static final float LINE_H = 20f;
    private static final float ROW_H = 22f;
    static final float ROW_GAP = 4f;
    static final float STEP_H = 32f;
    static final float ENTRY_H = 54f;
    static final float PAD = 8f;
    private static final float BUTTON_GAP = 6f;
    static final float SMALL_W = 68f;
    private static final float SAVE_W = 96f;
    private static final float SOURCE_W = 110f;
    private static final float FOLD_W = 20f;
    private static final float INDENT = 14f;
    private static final float MIN_FIELD_H = 40f;
    private static final float GROW = 70f;
    static final float SET_W = 56f;
    private static final float MIN_COLOUR_W = 90f;
    private static final float TOGGLE_W = 80f;
    private static final String NOT_LOADED = "Not loaded: ";
    private static final String LOAD_LEFT = " The game holds part of it until a later load or a restart.";
    private static final float TAB_W = 112f;
    static final float TABLE_ROW_H = 20f;
    private static final float COLOUR_FIELD_H = 28f;
    private static final String[] PRESETS = {null, "highlight", "good", "bad", "gray", "story"};
    private static final String[] MARK_PRESETS = {null, "good", "bad", "gray", "story"};

    private static EditorPanel open;

    private final InteractionDialogAPI dialog;
    private final CustomPanelAPI root;
    private CustomPanelAPI body;
    private TooltipMakerAPI listElement;

    private List<Entry> entries = new ArrayList<>();
    private final Set<TextEntry> unfolded = new HashSet<>();
    private int selected = -1;
    private float listOffset;
    private List<MultilineTextField> focusGroup = new ArrayList<>();
    private MultilineTextField field;
    private MultilineTextField colourField;
    private String status = "";
    private Color statusColor = Misc.getGrayColor();
    private boolean stale;
    private boolean dirty;
    private boolean applyAsked;
    private Tokens tokens;
    private String fieldWarning;
    private RowHighlights.Highlights highlighting;
    private int markRow = -2;
    private boolean tools;
    private boolean advanced;
    // the Advanced view covers the dialog's text, so the editor is closed to read it and comes back as it was
    private static boolean reopenAdvanced;
    private final float leanW;
    private final float grow;
    private final AdvancedView advancedView = new AdvancedView(this);
    private String targetId;
    private TooltipMakerAPI modsElement;
    private float modsOffset;
    private static final String[] TABS = {"Trace", "Memory", "Find", "Trigger", "Mods"};
    private final ToolTab[] toolTabs = {null, new MemoryTab(this), new FindTab(this), new TriggerTab(this), null};
    private int tab;
    private boolean memoryChanged;
    private List<Trace.Fired> fired = new ArrayList<>();
    private final Map<Integer, Trace.Rivals> rivals = new HashMap<>();
    private int firedSelected = -1;
    private TooltipMakerAPI traceElement;
    private float traceOffset;

    public static void toggle(InteractionDialogAPI dialog) {
        if (open != null && open.dialog == dialog) {
            open.close();
            return;
        }
        RuleFiles.forgetNames();
        open = new EditorPanel(dialog);
    }

    // an option click ran its rules; the list follows on the next frame, outside the click
    public static void stepShown(InteractionDialogAPI dialog) {
        if (open != null && open.dialog == dialog) open.stale = true;
    }

    // code added or cleared paragraphs of the open dialog; the list follows on the next frame
    public static void textChanged(Object panel) {
        if (open != null && open.dialog.getTextPanel() == panel) open.stale = true;
    }

    public static void dialogClosed(Object dialog) {
        if (open == null || open.dialog != dialog) return;
        Ui.dropTooltips();
        open = null;
    }

    // the dialog impl is a UIPanelAPI and puts its visual panel right of the text panel, 10 px apart
    private EditorPanel(InteractionDialogAPI dialog) {
        this.dialog = dialog;
        UIComponentAPI textPanel = (UIComponentAPI) dialog.getTextPanel();
        PositionAPI host = ((UIComponentAPI) dialog).getPosition();
        PositionAPI text = textPanel.getPosition();
        float room = host.getX() + host.getWidth() - text.getX() - text.getWidth() - 20f;
        leanW = Math.round(Math.max(360f, Math.min(WIDTH, room)));
        // the options run under the text panel up to 800 px wide, so the editor grows up past its top, as far as the screen allows
        float above = host.getY() + host.getHeight() - text.getY() - text.getHeight();
        grow = Math.max(0f, Math.min(GROW, Math.round(above - MARGIN)));
        float h = Math.round(text.getHeight()) + grow;
        root = Global.getSettings().createCustom(leanW, h, new Root());
        ((UIPanelAPI) dialog).addComponent(root);
        advanced = reopenAdvanced;
        place();
        EditJournal.offer(dialog, this::restored);
        load(true);
        if (advanced && status.isEmpty()) advancedView.status();
        rebuild();
    }

    // right of the dialog's text panel, 10 px apart, bottoms aligned; the Advanced view starts at the text panel's left edge and covers it
    private void place() {
        UIComponentAPI textPanel = (UIComponentAPI) dialog.getTextPanel();
        float textW = Math.round(textPanel.getPosition().getWidth());
        root.getPosition().setSize(advanced ? textW + 10f + leanW : leanW, root.getPosition().getHeight());
        root.getPosition().rightOfTop(textPanel, advanced ? -textW : 10f).setYAlignOffset(grow);
    }

    // the dialog adds fleet info and pictures as its own children, after the editor, and tells no one; the panels iterate a copy of their children
    private void keepOnTop() {
        UIPanelAPI host = (UIPanelAPI) dialog;
        List<UIComponentAPI> children = host.getChildrenCopy2();
        if (Popup.showing() || children.isEmpty() || children.get(children.size() - 1) == root) return;
        host.removeComponent(root);
        host.addComponent(root);
        place();
    }

    private void close() {
        Ui.dropTooltips();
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
            if (applyAsked) {
                applyAsked = false;
                Entry entry = selectedEntry();
                if (advanced) {
                    advancedView.apply();
                    dirty = true;
                } else if (entry != null && !tools && entry.readOnly() == null) apply();
            }
            if (tools && toolTabs[tab] != null) toolTabs[tab].advance(amount);
            if (dirty) rebuild();
        }
    }

    private void load(boolean stepChanged) {
        List<DialogueTracker.Shown> shown = DialogueTracker.shown(dialog.getTextPanel());
        List<RuleAPI> rules = DialogueTracker.rules();
        List<RuleFiles.Wanted> wanted = new ArrayList<>();
        for (RuleAPI rule : rules) wanted.add(new RuleFiles.Wanted(rule.getId(), rule.getTrigger(), rule.getText()));
        for (DialogueTracker.Shown paragraph : shown) {
            RuleAPI rule = paragraph.rule();
            if (paragraph.callers() != null) continue;
            if (rule == null) wanted.add(new RuleFiles.Wanted(paragraph.ruleId(), null, null));
            else wanted.add(new RuleFiles.Wanted(rule.getId(), rule.getTrigger(), rule.getText()));
        }
        RuleFiles.Lookup lookup = RuleFiles.find(wanted);
        List<String> errors = pending(lookup);

        targetId = ModLocks.target();
        fired = Trace.fired(lookup);
        rivals.clear();
        firedSelected = fired.isEmpty() ? -1 : Math.max(0, Math.min(firedSelected, fired.size() - 1));

        unfolded.clear();
        entries = new ArrayList<>(options(rules, lookup));
        for (DialogueTracker.Shown paragraph : shown) {
            if (paragraph.callers() != null) {
                entries.add(new CodeEntry(paragraph));
                continue;
            }
            RuleAPI rule = paragraph.rule();
            RuleFiles.Source source = lookup.source(paragraph.ruleId(), rule == null ? null : rule.getTrigger());
            entries.add(paragraph.command() == null ? new TextEntry(paragraph, source) : new CommandTextEntry(paragraph, source));
        }
        for (String error : errors) log.warn(error);
        if (!errors.isEmpty()) setStatus(errors.get(0), Ui.neg());
        select(entries.isEmpty() ? -1 : 0);
        advancedView.read(fired, stepChanged, advanced);
        warnVanilla();
    }

    // staged copies and edits go over what the files hold; returns what could not be read or replayed
    static List<String> pending(RuleFiles.Lookup lookup) {
        lookup.replace(PendingEdits::copyOf);
        List<String> errors = new ArrayList<>(lookup.errors());
        for (RuleFiles.Source source : lookup.sources()) {
            try {
                PendingEdits.replay(source);
            } catch (RowEdits.EditException ex) {
                errors.add(source.file().label() + ", row " + source.rowId() + ": " + ex.getMessage());
            }
        }
        return errors;
    }

    // once per install, the first time an open editor lists a vanilla row that can be edited
    private void warnVanilla() {
        if (Popup.showing() || ModLocks.warned() || ModLocks.locked(null)) return;
        boolean vanilla = false;
        for (Entry entry : entries) vanilla |= entry.source != null && entry.source.file().vanilla();
        // the Advanced view also lists the step's rows that show no text
        for (Trace.Fired entry : advanced ? fired : List.<Trace.Fired>of()) vanilla |= entry.source() != null && entry.source().file().vanilla();
        if (!vanilla) return;
        ModLocks.setWarned();
        try {
            Popup.warnVanilla(dialog);
        } catch (RuntimeException ex) {
            log.warn("Dialogue editor could not show the vanilla warning", ex);
        }
    }

    private void reload() {
        stale = false;
        load(true);
        for (ToolTab toolTab : toolTabs) {
            if (toolTab != null) toolTab.stepChanged();
        }
        listElement = null;
        listOffset = 0f;
        rebuild();
    }

    // reads the files again and keeps the selected entry
    // the last session's unsaved edits are staged again; the list shows them on the files' text
    private void restored(String message) {
        if (open != this) return;
        refresh();
        status(message, message.contains("not restored") ? Misc.getHighlightColor() : Misc.getPositiveHighlightColor());
        rebuild();
    }

    private void refresh() {
        int keep = selected;
        load(false);
        select(Math.min(keep, entries.size() - 1));
    }

    // rules run oldest first: a rule adds its options, then its script may relabel or colour them
    private List<OptionEntry> options(List<RuleAPI> rules, RuleFiles.Lookup lookup) {
        OptionPanelAPI panel = dialog.getOptionPanel();
        Map<String, OptionEntry> byId = new LinkedHashMap<>();
        Map<String, Object[]> colours = new HashMap<>();
        for (RuleAPI rule : rules) {
            RuleFiles.Source source = lookup.source(rule.getId(), rule.getTrigger());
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
        tokens = entry == null ? null : Tokens.of(entry.ruleId, dialog);
        if (field != null) {
            field.tokens(tokens, root.getPosition());
            field.onEdit(this::warnField);
            field.onApply(() -> applyAsked = true);
            field.marking(token -> LiveRules.colour(token, dialog), this::mark);
        }
        highlighting = field == null ? null : entry.highlights();
        if (highlighting != null && highlighting.locked() == null) {
            List<MultilineTextField.Mark> marks = marksOf(field.getText(), highlighting);
            if (marks == null) highlighting = new RowHighlights.Highlights(highlighting.words(), highlighting.colours(), "A highlight word is not in this text, use the Advanced view");
            else field.marks(marks);
        }
        markRow = highlighting == null ? -2 : markRow();
        warnField();
        colourField = entry instanceof OptionEntry option ? new MultilineTextField(option.colour() == null ? "" : option.colour(), focusGroup) : null;
    }

    private void fold(TextEntry entry) {
        boolean open = !unfolded.remove(entry);
        if (open) unfolded.add(entry);
        variants(selectedEntry());
        if (open) {
            // the text's row goes to the top so its variants show under it; a list that is not built yet takes this offset
            listOffset = entries.indexOf(entry) * (ROW_H + ROW_GAP);
            listElement = null;
        }
        rebuild();
    }

    // the variant rows of the unfolded texts, made again after every apply because each holds its place in the cell; keeps the selection where it was
    private void variants(Entry keep) {
        entries.removeIf(entry -> entry instanceof VariantEntry);
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i) instanceof TextEntry text && unfolded.contains(text)) entries.addAll(i + 1, VariantEntry.of(text));
        }
        int at = entries.indexOf(keep);
        if (at >= 0) {
            selected = at;
            return;
        }
        if (keep instanceof VariantEntry variant) {
            at = entries.indexOf(variant.shown());
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i) instanceof VariantEntry other && other.shown() == variant.shown() && other.index() == variant.index()) at = i;
            }
        }
        select(Math.max(at, entries.isEmpty() ? -1 : 0));
    }

    private Entry selectedEntry() {
        return selected >= 0 && selected < entries.size() ? entries.get(selected) : null;
    }

    private void setStatus(String text, Color color) {
        status = text;
        statusColor = color;
    }

    InteractionDialogAPI dialog() {
        return dialog;
    }

    // the token list of a field stays inside the editor
    PositionAPI bounds() {
        return root.getPosition();
    }

    List<Trace.Fired> fired() {
        return fired;
    }

    // ctrl+enter in a field; applied after this frame's input
    void askApply() {
        applyAsked = true;
    }

    // the panel is built again after this frame's input
    void redraw() {
        dirty = true;
    }

    void status(String text, Color color) {
        setStatus(text, color);
        dirty = true;
    }

    // the token list shows memory values, so it is read again when the Edit view comes back
    void memoryChanged() {
        memoryChanged = true;
        for (ToolTab toolTab : toolTabs) {
            if (toolTab != null) toolTab.memoryChanged();
        }
    }

    // a trigger fired by hand added text or options: the step is read again on the next frame
    void stepFired() {
        stale = true;
    }

    List<String> optionIds() {
        List<String> ids = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry instanceof OptionEntry option) ids.add(option.id());
        }
        return ids;
    }

    void failed(String what, RuntimeException ex) {
        log.error("Dialogue editor: " + what + " failed", ex);
        status("Error, see starsector.log: " + ex, Ui.neg());
    }

    // a name nothing knows or odd text is named in the status line and blocks nothing; runs per edit and when the caret leaves a name, so the panel is only built again when the line changes
    private void warnField() {
        if (field != null && highlighting != null && markRow() != markRow) dirty = true;
        String warning = field == null || selectedEntry() instanceof CodeEntry ? null : checkField(field.typing(), field.caret());
        if (Objects.equals(warning, fieldWarning)) return;
        if (warning != null && (status.isEmpty() || status.equals(fieldWarning))) setStatus(warning, Misc.getHighlightColor());
        else if (warning == null && status.equals(fieldWarning)) setStatus("", Ui.gray());
        fieldWarning = warning;
        dirty = true;
    }

    private String checkField(int typing, int caret) {
        String text = field.getText();
        String warning = tokens.unknown(text, typing);
        if (warning == null) warning = TextChecks.text(text, caret);
        return warning != null ? warning : markWarning(text);
    }

    // the game takes the first whole word match after the highlight before, which need not be the marked one
    private String markWarning(String text) {
        if (highlighting == null || highlighting.locked() != null) return null;
        List<MultilineTextField.Mark> marks = field.marks();
        List<String> words = new ArrayList<>();
        for (MultilineTextField.Mark mark : marks) words.add(text.substring(mark.start(), mark.end()));
        int[] at = RowHighlights.place(text, words);
        for (int i = 0; i < at.length; i++) {
            if (at[i] < 0) return "Highlight \"" + words.get(i) + "\" is not a whole word";
            if (at[i] != marks.get(i).start()) return "An earlier \"" + words.get(i) + "\" gets the highlight";
        }
        return null;
    }

    private void rebuild() {
        if (listElement != null && listElement.getExternalScroller() != null) listOffset = listElement.getExternalScroller().getYOffset();
        if (modsElement != null && modsElement.getExternalScroller() != null) modsOffset = modsElement.getExternalScroller().getYOffset();
        if (traceElement != null && traceElement.getExternalScroller() != null) traceOffset = traceElement.getExternalScroller().getYOffset();
        for (ToolTab toolTab : toolTabs) {
            if (toolTab != null) toolTab.keepScroll();
        }
        advancedView.keepScroll();
        listElement = null;
        modsElement = null;
        traceElement = null;
        dirty = false;
        Ui.dropTooltips();
        if (body != null) root.removeComponent(body);
        float w = root.getPosition().getWidth();
        float h = root.getPosition().getHeight();
        body = root.createCustomPanel(w, h, new Ui.Canvas(null));
        build(body, w, h);
        root.addComponent(body).inTL(0f, 0f);

        restoreScroll(listElement, listOffset);
        restoreScroll(modsElement, modsOffset);
        restoreScroll(traceElement, traceOffset);
        for (ToolTab toolTab : toolTabs) {
            if (toolTab != null) toolTab.restoreScroll();
        }
        advancedView.restoreScroll();
    }

    // once added, the element is as high as its content; the window's height is the scroller's
    static void restoreScroll(TooltipMakerAPI element, float offset) {
        ScrollPanelAPI scroller = element == null ? null : element.getExternalScroller();
        if (scroller == null) return;
        float max = Math.max(0f, element.getPosition().getHeight() - scroller.getPosition().getHeight());
        scroller.setYOffset(Math.max(0f, Math.min(max, offset)));
    }

    // title, step strip, list, field, entry strip, status line, bottom row; the field takes what is left
    private void build(CustomPanelAPI p, float w, float h) {
        float x = MARGIN;
        float iw = w - 2f * MARGIN;
        float bottom = h - MARGIN;
        LabelAPI title = Ui.heading(p, x, MARGIN, iw - Ui.HELP - 6f, advanced ? "Dialogue editor  Advanced" : "Dialogue editor");
        if (advanced) {
            title.setHighlightColor(Ui.gray());
            title.setHighlight("Advanced");
        }
        Ui.tooltip(p, Ui.helpIcon(p, x + iw - Ui.HELP, MARGIN - 1f), 360f, TooltipMakerAPI.TooltipLocation.BELOW, "Dialogue editor", advanced ? new String[]{
                "The rows this step fired, each as a form. Apply checks the row and keeps the change for Save.",
                "Save writes the rules files and the game reads them again. The game's own rules.csv takes about 2 seconds.",
                "New row and Duplicate add a row after the selected one. Remove drops a row that is not saved yet.",
                "Ctrl+Enter applies. Tab goes to the next field. Ctrl+Space opens the token list."} : new String[]{
                "Apply shows an edit in the running game. Save writes all applied edits into their rules files.",
                "Lock a mod or vanilla against edits in the Mods tab under Tools.",
                "Ctrl+H highlights the word at the caret or the selection, again takes it off. Apply keeps highlights with the text.",
                "Ctrl+E closes the editor. Ctrl+Enter applies. Ctrl+Space opens the token list."});
        float y = MARGIN + Ui.HEADING_H + GAP;
        if (!advanced) buildStep(p, x, y, iw);

        float buttonsY = bottom - Ui.BUTTON_H;
        float ruleY = buttonsY - 12f;
        float statusY = ruleY - 6f - LINE_H;
        float entryY = statusY - 6f - ENTRY_H;
        Ui.line(p, x, statusY, iw, LINE_H, status, statusColor);
        Ui.rule(p, x, ruleY, iw);
        buildButtons(p, x, buttonsY, iw);
        if (advanced) {
            advancedView.build(p, x, y, iw, statusY - 6f);
            return;
        }
        y += STEP_H + ROW_GAP;
        if (tools) {
            buildTools(p, x, y + GAP - ROW_GAP, iw, statusY - 6f);
            return;
        }

        // the list keeps its height whatever is selected, so it leaves room for an option's colour rows
        Entry entry = selectedEntry();
        float colourH = colourRows(iw, PRESETS) * (COLOUR_FIELD_H + 4f) - 4f;
        float pitch = ROW_H + ROW_GAP;
        float room = entryY - GAP - y - SECTION - Math.max(MIN_FIELD_H, COLOUR_FIELD_H + GAP + colourH);
        // the list sizes from the text panel's height, what the editor grew goes to the field
        int rows = (int) Math.floor(Math.min((h - grow) * 0.27f + ROW_GAP, room + ROW_GAP - 2f) / pitch);
        // a narrow panel with an option's three colour rows gives up half the space under the list for a second row
        float under = rows < 2 && room + SECTION - GAP + ROW_GAP - 2f >= 2f * pitch ? GAP : SECTION;
        if (under < SECTION) rows = 2;
        // the scroll element puts its first row 1 px down, so 2 px more keep the last row's border inside
        float listH = Math.max(1, rows) * pitch - ROW_GAP + 2f;
        buildList(p, x, y, iw, listH);
        y += listH + under;
        if (entry == null) return;

        boolean marked = marked();
        float markH = colourRows(iw, MARK_PRESETS) * (COLOUR_FIELD_H + 4f) - 4f;
        float fieldBottom = entryY - GAP - (entry instanceof OptionEntry ? colourH + GAP : marked ? markH + GAP : 0f);
        float fieldH = Math.max(COLOUR_FIELD_H, fieldBottom - y);
        if (entry instanceof OptionEntry option) buildColour(p, x, y + fieldH + GAP, iw, PRESETS, Misc.getButtonTextColor(), option.colourWhere() != null, token -> colour(option, token));
        if (marked) buildMarks(p, x, y + fieldH + GAP, iw);
        if (highlighting != null) markRow = markRow();
        buildEntry(p, entry, x, entryY, iw);
        // added last: its token list draws over the strips below and takes their clicks
        CustomPanelAPI box = p.createCustomPanel(iw, fieldH, field);
        p.addComponent(box).inTL(x, y);
    }

    void buildStep(CustomPanelAPI p, float x, float y, float w) {
        CustomPanelAPI strip = Ui.strip(p, x, y, w, STEP_H);
        int count = ConversationHistory.count(dialog);
        String option = ConversationHistory.stepOption(dialog);
        float textW = w - 3f * PAD - SMALL_W;
        float textY = (float) Math.floor((STEP_H - LINE_H) / 2f);
        if (count == 0) {
            Ui.line(strip, PAD, textY, textW, LINE_H, "No rules step yet", Ui.gray());
        } else {
            String step = "Step " + count;
            LabelAPI label = Ui.line(strip, PAD, textY, textW, LINE_H, option == null ? step + ", the opening" : step + " after \"" + option + "\"", Ui.text());
            if (option != null && label.getText().length() > step.length() + 6) {
                label.setHighlightColor(Ui.gray());
                label.setHighlight(step.length() + 1, step.length() + 6);
            }
        }
        Ui.button(strip, w - PAD - SMALL_W, (float) Math.floor((STEP_H - Ui.BUTTON_H) / 2f), SMALL_W, "Back", Ui.base(), Ui.dark(),
                ConversationHistory.previous(dialog) == null ? null : this::back);
    }

    // the row id beside its button, over where the row sits; a reason in red replaces the second line when the entry can't be edited or copied
    private void buildEntry(CustomPanelAPI p, Entry entry, float x, float y, float w) {
        CustomPanelAPI strip = Ui.strip(p, x, y, w, ENTRY_H);
        boolean copyable = entry.copyable();
        float buttonW = copyable ? Ui.buttonWidth("Copy to my mod") : reloadable(entry) ? Math.max(SMALL_W, Ui.buttonWidth("Reload file")) : SMALL_W;
        float buttonX = w - PAD - buttonW;
        float buttonY = 4f;
        float textW = w - 3f * PAD - buttonW;
        RuleFiles.RuleFile target = copyable ? copyTarget(entry.source) : null;
        String reason = target == null ? null : RuleFiles.copyBlock(entry.source.file(), target);
        boolean code = entry instanceof CodeEntry;
        // a code entry's callers tooltip holds the whole id, so a cut id gets no second tooltip
        LabelAPI id = code ? Ui.text(strip, PAD, 6f, textW, LINE_H, entry.ruleId, Ui.INS15, Ui.text(), Alignment.LMID) : Ui.line(strip, PAD, 6f, textW, LINE_H, entry.ruleId, Ui.text());
        Ui.line(strip, PAD, 30f, w - 2f * PAD, LINE_H, reason != null ? reason : entry.state(), reason != null || entry.blocked() && !code ? Ui.neg() : Ui.gray());
        if (code) Ui.tooltip(strip, (UIComponentAPI) id, 360f, TooltipMakerAPI.TooltipLocation.ABOVE, "Added by", ((CodeEntry) entry).callers().toArray(new String[0]));
        if (!copyable && reloadable(entry)) {
            RuleFiles.RuleFile file = entry.source.file();
            ButtonAPI reload = Ui.button(strip, buttonX, buttonY, buttonW, "Reload file", Ui.base(), Ui.dark(), () -> reloadFile(file));
            Ui.tooltip(strip, reload, 360f, TooltipMakerAPI.TooltipLocation.ABOVE, "Reload file", new String[]{"Reads " + file.label()
                    + " again. Staged changes that no longer match it are dropped, the rest stay for Save. The game then loads " + file.relative() + " again."});
            return;
        }
        if (!copyable) {
            Ui.button(strip, buttonX, buttonY, buttonW, "Apply", Ui.base(), Ui.dark(), entry.readOnly() != null ? null : this::apply);
            return;
        }
        ButtonAPI copy = Ui.button(strip, buttonX, buttonY, buttonW, "Copy to my mod", Ui.base(), Ui.dark(), reason != null ? null : () -> copy(entry.source, target));
        if (target != null && reason == null) {
            Ui.tooltip(strip, copy, 360f, TooltipMakerAPI.TooltipLocation.ABOVE, "Copy to my mod", new String[]{"Copies the whole row into "
                    + target.modName() + ", " + target.shortName() + ". Save writes it, then the game loads the copy instead of this row."});
        }
    }

    // the file changed outside the editor, or holds a staged change that no longer applies
    private static boolean reloadable(Entry entry) {
        return entry.source != null && entry.readOnly() == null && (entry.changedOnDisk() || PendingEdits.stuck(entry.source.file()));
    }

    // drops what no longer applies to the file and has the game load its path, unless a row would stop the loader
    private void reloadFile(RuleFiles.RuleFile file) {
        RuleFiles.forget(file);
        List<String> dropped;
        String problem;
        try {
            dropped = PendingEdits.reload(file);
            problem = PendingEdits.loadProblem(file);
        } catch (IOException | RuntimeException ex) {
            log.error("Dialogue editor: reading " + file.label() + " again failed", ex);
            setStatus("Reading " + file.label() + " failed: " + ex.getMessage(), Ui.neg());
            rebuild();
            return;
        }
        boolean bad = problem != null;
        String message;
        if (bad) {
            // the strip of the file's entry holds Reload file, so the status leaves out the file
            message = NOT_LOADED + problem + " Fix the row and reload, the game keeps the rules it has.";
        } else {
            try {
                RulesReloadPatch.reload(file.relative(), dialog, LiveRules.memory(dialog));
                PendingEdits.loaded(file.relative());
                RuleFiles.loaded(file.relative());
                message = "Loaded " + file.shortName() + " again.";
            } catch (RuntimeException ex) {
                log.error("Dialogue editor: loading " + file.relative() + " again failed", ex);
                bad = true;
                message = "Loading " + file.relative() + " failed: " + loadReason(ex.getMessage()) + LOAD_LEFT;
            }
            DialogueTracker.reloaded();
        }
        if (!dropped.isEmpty()) message = bad ? "Dropped " + String.join(", ", dropped) + ". " + message : message + " Dropped " + String.join(", ", dropped) + ".";
        refresh();
        setStatus(message, bad ? Ui.neg() : dropped.isEmpty() ? Misc.getPositiveHighlightColor() : Misc.getHighlightColor());
        rebuild();
    }

    // tab bar over a rule, then the tab's table; on a narrow panel the tabs share the room by label width
    private void buildTools(CustomPanelAPI p, float x, float y, float w, float bottom) {
        float room = w - 4f * (TABS.length - 1);
        float even = Math.min(TAB_W, (float) Math.floor(room / TABS.length));
        float labels = 0f;
        boolean tight = false;
        for (String name : TABS) {
            labels += (float) Math.ceil(Ui.width(name, Ui.ORB12));
            tight |= Ui.buttonWidth(name) > even;
        }
        float pad = (float) Math.floor((room - labels) / TABS.length);
        float tabX = x;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            float tabW = tight ? (float) Math.ceil(Ui.width(TABS[i], Ui.ORB12)) + pad : even;
            Ui.tab(p, tabX, y, tabW, TABS[i], i == tab, () -> {
                tab = index;
                rebuild();
            });
            tabX += tabW + 4f;
        }
        y += Ui.BUTTON_H;
        Ui.rule(p, x, y, w);
        y += 9f;
        if (toolTabs[tab] != null) toolTabs[tab].build(p, x, y, w, bottom);
        else if (tab == 0) buildTrace(p, x, y, w, bottom);
        else buildMods(p, x, y, w, bottom);
    }

    // every rule the step fired, in order; hovering a row lists the rows on its trigger that did not fire, the strip opens the selected row in the Edit view
    private void buildTrace(CustomPanelAPI p, float x, float y, float w, float bottom) {
        float rowW = w - 10f;
        float scoreW = 44f;
        float scoreX = rowW - PAD - scoreW;
        float sourceW = rowW >= 440f ? SOURCE_W : 0f;
        float sourceX = scoreX - (sourceW > 0f ? PAD + sourceW : 0f);
        float nameX = 34f;
        // half each, the trigger takes more on a narrow panel so the longest one reads whole
        float names = sourceX - PAD - nameX - PAD;
        float widest = 0f;
        for (Trace.Fired entry : fired) widest = Math.max(widest, Ui.width(entry.rule().getTrigger(), Ui.INS15) + 4f);
        float triggerW = (float) Math.floor(Math.max(names / 2f, Math.min(widest, names * 0.62f)));
        float ruleX = nameX + triggerW + PAD;
        float ruleW = sourceX - PAD - ruleX;
        List<Object[]> columns = new ArrayList<>(List.of(new Object[]{"#", PAD, 20f, Alignment.LMID}, new Object[]{"Trigger", nameX, triggerW, Alignment.LMID},
                new Object[]{"Rule", ruleX, ruleW, Alignment.LMID}, new Object[]{"Score", scoreX, scoreW, Alignment.RMID}));
        if (sourceW > 0f) columns.add(new Object[]{"Source", sourceX, sourceW, Alignment.LMID});
        Ui.head(p, x, y, rowW, columns.toArray(new Object[0][]));
        y += Ui.HEADING_H + ROW_GAP;

        Trace.Fired picked = firedSelected >= 0 && firedSelected < fired.size() ? fired.get(firedSelected) : null;
        float pitch = TABLE_ROW_H + ROW_GAP;
        float room = bottom - y - (picked == null ? 0f : ENTRY_H + GAP);
        float h = Math.max(1, (int) Math.floor((room + ROW_GAP - 2f) / pitch)) * pitch - ROW_GAP + 2f;
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        traceElement = holder.createUIElement(w + Ui.INSET, h, true);
        if (fired.isEmpty()) {
            CustomPanelAPI row = holder.createCustomPanel(rowW, TABLE_ROW_H, new Ui.Canvas(null));
            Ui.text(row, PAD, 0f, rowW - 2f * PAD, TABLE_ROW_H, "No rule fired in this step", Ui.INS15, Ui.gray(), Alignment.LMID);
            traceElement.addCustom(row, 0f);
        }
        for (int i = 0; i < fired.size(); i++) {
            Trace.Fired entry = fired.get(i);
            int index = i;
            CustomPanelAPI row = holder.createCustomPanel(rowW, TABLE_ROW_H, new Ui.Canvas(null));
            TooltipMakerAPI area = row.createUIElement(rowW + Ui.INSET, TABLE_ROW_H, false);
            ButtonAPI button = area.addAreaCheckbox("", (Runnable) () -> {
                firedSelected = index;
                rebuild();
            }, Ui.base(), Ui.dark(), Ui.bright(), rowW, TABLE_ROW_H, 0f);
            row.addUIElement(area).inTL(-Ui.INSET, 0f);
            button.setChecked(i == firedSelected);
            Ui.tooltip(row, button, 390f, TooltipMakerAPI.TooltipLocation.BELOW, tooltip -> rivals(tooltip, index, 380f));
            Ui.text(row, PAD, 0f, 20f, TABLE_ROW_H, String.valueOf(i + 1), Ui.INS15, Ui.gray(), Alignment.LMID);
            Ui.text(row, nameX, 0f, triggerW, TABLE_ROW_H, entry.rule().getTrigger(), Ui.INS15, Ui.text(), Alignment.LMID);
            Ui.text(row, ruleX, 0f, ruleW, TABLE_ROW_H, entry.rule().getId(), Ui.INS15, Ui.text(), Alignment.LMID);
            if (sourceW > 0f) {
                Ui.text(row, sourceX, 0f, sourceW, TABLE_ROW_H, entry.source() == null ? "" : entry.source().file().modName(), Ui.INS15, Ui.gray(), Alignment.LMID);
            }
            Ui.text(row, scoreX, 0f, scoreW, TABLE_ROW_H, entry.score(), Ui.INS15, Misc.getHighlightColor(), Alignment.RMID);
            traceElement.addCustom(row, i == 0 ? 0f : ROW_GAP);
        }
        holder.addUIElement(traceElement).inTL(-Ui.INSET, 0f);
        if (picked == null) return;

        CustomPanelAPI strip = Ui.strip(p, x, bottom - ENTRY_H, w, ENTRY_H);
        Ui.line(strip, PAD, 6f, w - 3f * PAD - SMALL_W, LINE_H, picked.rule().getId(), Ui.text());
        Ui.line(strip, PAD, 30f, w - 2f * PAD, LINE_H, picked.source() == null ? "Not found in a rules file of the game or an enabled mod" : Entry.where(picked.source()),
                picked.source() == null ? Ui.neg() : Ui.gray());
        Ui.button(strip, w - PAD - SMALL_W, 4f, SMALL_W, "Open", Ui.base(), Ui.dark(), picked.source() == null ? null : () -> open(picked));
    }

    // read when the popup opens: the rows are looked up in the rules files and checked against the memory as it is now
    private void rivals(TooltipMakerAPI tooltip, int index, float w) {
        Trace.Fired entry = fired.get(index);
        Trace.Rivals lost = rivals.computeIfAbsent(index, key -> Trace.rivals(entry, fired, dialog));
        tooltip.addPara(entry.rule().getId(), Misc.getHighlightColor(), 0f);
        LabelAPI head = tooltip.addPara(lost.head(), 10f);
        if (!lost.score().isEmpty() && lost.head().contains(" with score " + lost.score())) {
            head.setHighlightColor(Misc.getHighlightColor());
            head.highlightLast(lost.score());
        }
        float idW = (float) Math.floor((w - 10f) * 0.42f);
        for (int i = 0; i < lost.rows().size(); i++) {
            Trace.Lost row = lost.rows().get(i);
            CustomPanelAPI line = Global.getSettings().createCustom(w - 10f, 18f, new Ui.Canvas(null));
            Ui.text(line, 0f, 0f, idW, 18f, row.id(), Ui.INS15, Ui.text(), Alignment.LMID);
            Ui.text(line, idW + 6f, 0f, w - 10f - idW - 6f, 18f, row.reason(), Ui.INS15, row.failed() ? Ui.neg() : Ui.gray(), Alignment.LMID);
            tooltip.addCustom(line, i == 0 ? 6f : 0f);
        }
        if (lost.foot() != null) tooltip.addPara(lost.foot(), Ui.gray(), 6f);
    }

    private void open(Trace.Fired row) {
        open(row.rule(), row.source());
    }

    // the row's own entry when the step shows one, else its text variants join the list until the list is read again; rule is null for a row no rule in memory came from
    void open(RuleAPI rule, RuleFiles.Source found) {
        String id = found.rowId();
        // one source per row, or two entries would stage edits against different copies of its cells
        RuleFiles.Source source = found;
        for (Entry entry : entries) {
            if (entry.source != null && entry.ruleId.equals(id) && entry.source.file().equals(found.file())) source = entry.source;
        }
        int at = -1;
        for (int i = 0; i < entries.size() && at < 0; i++) {
            if (entries.get(i).ruleId.equals(id) && !(entries.get(i) instanceof OptionEntry)) at = i;
        }
        if (at < 0) {
            List<Entry> added = RuleTextEntry.of(rule, source);
            if (!added.isEmpty()) at = entries.size();
            entries.addAll(added);
        }
        for (int i = 0; i < entries.size() && at < 0; i++) {
            if (entries.get(i).ruleId.equals(id)) at = i;
        }
        if (at < 0) {
            setStatus(id + " has no text and no option on screen.", Misc.getHighlightColor());
            rebuild();
            return;
        }
        tools = false;
        select(at);
        listOffset = at * (ROW_H + ROW_GAP);
        rebuild();
    }

    // table of the enabled mods with rules files in load order and the game; the tick allows edits, Go here marks the copy target
    private void buildMods(CustomPanelAPI p, float x, float y, float w, float bottom) {
        float rowW = w - 10f;
        float toggleX = rowW - PAD - TOGGLE_W;
        float filesW = rowW >= 480f ? 170f : 0f;
        float filesX = toggleX - PAD - filesW;
        float nameX = 34f;
        float nameW = (filesW > 0f ? filesX : toggleX) - PAD - nameX;
        Ui.head(p, x, y, rowW, new Object[]{"#", PAD, 20f, Alignment.LMID}, new Object[]{"Edits allowed", nameX, nameW, Alignment.LMID},
                new Object[]{filesW > 0f ? "Rules files" : "", filesX, filesW, Alignment.LMID}, new Object[]{"Copies", toggleX, TOGGLE_W, Alignment.RMID});
        y += Ui.HEADING_H + ROW_GAP;

        float h = bottom - y;
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        modsElement = holder.createUIElement(w + Ui.INSET, h, true);
        RuleFiles.ModList mods = RuleFiles.mods();
        for (int i = 0; i < mods.withRules().size(); i++) {
            RuleFiles.ModFiles mod = mods.withRules().get(i);
            boolean working = !ModLocks.locked(mod.id());
            CustomPanelAPI row = holder.createCustomPanel(rowW, TABLE_ROW_H,
                    new Ui.Canvas((pos, alpha) -> Ui.outline(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), Ui.dark(), alpha)));
            Ui.text(row, PAD, 0f, 20f, TABLE_ROW_H, String.valueOf(i + 1), Ui.INS15, Ui.gray(), Alignment.LMID);
            Ui.checkbox(row, nameX, 0f, nameW, TABLE_ROW_H, mod.name(), working, () -> {
                ModLocks.toggle(mod.id());
                marked(mod.name() + (ModLocks.locked(mod.id()) ? " is locked. Its rows can be copied to another mod." : " can be edited."));
            });
            if (filesW > 0f) Ui.text(row, filesX, 0f, filesW, TABLE_ROW_H, String.join(", ", mod.files()), Ui.INS15, Ui.gray(), Alignment.LMID);
            if (working && mod.id() != null) {
                Ui.toggle(row, toggleX, 0f, TOGGLE_W, TABLE_ROW_H, "Go here", mod.id().equals(targetId), () -> {
                    ModLocks.target(mod.id());
                    marked("Copies go to " + mod.name() + ".");
                });
            }
            modsElement.addCustom(row, i == 0 ? 0f : ROW_GAP);
        }
        int without = mods.without();
        String foot = mods.withRules().isEmpty() ? "No enabled mod has a rules file"
                : without == 0 ? "" : without == 1 ? "1 more enabled mod has no rules file" : without + " more enabled mods have no rules files";
        if (!foot.isEmpty()) {
            CustomPanelAPI row = holder.createCustomPanel(rowW, LINE_H + ROW_GAP, new Ui.Canvas(null));
            Ui.text(row, PAD, ROW_GAP, rowW - 2f * PAD, LINE_H, foot, Ui.INS15, Ui.gray(), Alignment.LMID);
            modsElement.addCustom(row, 0f);
        }
        holder.addUIElement(modsElement).inTL(-Ui.INSET, 0f);
    }

    private void marked(String message) {
        refresh();
        setStatus(message, Misc.getPositiveHighlightColor());
        rebuild();
    }

    // the row's file in the mod marked Go here, null when no mod is marked
    RuleFiles.RuleFile copyTarget(RuleFiles.Source source) {
        return targetId == null ? null : RuleFiles.fileOf(targetId, source.file().relative());
    }

    // opens the Mods tab, where the mod for copies and new rows is marked
    void askTarget() {
        tab = TABS.length - 1;
        view(true, false);
        status("Mark the mod copies go to first: Go here.", Misc.getHighlightColor());
    }

    void copy(RuleFiles.Source origin, RuleFiles.RuleFile target) {
        if (target == null) {
            askTarget();
            return;
        }
        Map<String, String> cells = origin.cells();
        if (origin.header().contains("notes")) {
            String note = "override of " + origin.file().modName() + " row, copied " + Global.getSettings().getGameVersion();
            cells.put("notes", cells.getOrDefault("notes", "").trim().isEmpty() ? note : cells.get("notes").replaceAll("\\s+$", "") + "\n" + note);
        }
        PendingEdits.add(new PendingEdits.Copy(origin, target, cells));
        refresh();
        setStatus("Copied " + origin.rowId() + " to " + target.modName() + ". Save writes it.", Misc.getPositiveHighlightColor());
        rebuild();
    }

    private void buildList(CustomPanelAPI p, float x, float y, float w, float h) {
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        listElement = holder.createUIElement(w + Ui.INSET, h, true);
        float rowW = w - 10f;
        float previewX = 96f;
        boolean folds = false;
        for (Entry entry : entries) folds |= entry instanceof TextEntry && entry.source != null;
        float kindX = folds ? FOLD_W + 2f : PAD;
        float sourceW = rowW >= 440f ? SOURCE_W : 0f;
        float previewW = rowW - previewX - PAD - (sourceW > 0f ? sourceW + PAD : 0f);
        if (entries.isEmpty()) {
            CustomPanelAPI row = holder.createCustomPanel(rowW, ROW_H, new Ui.Canvas(null));
            Ui.text(row, PAD, 0f, rowW - 2f * PAD, ROW_H, "Nothing shown from rules yet", Ui.INS15, Ui.gray(), Alignment.LMID);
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
            if (entry instanceof VariantEntry variant) {
                // the number sits where a kind would, one step in; a variant row shows no source, its text entry does
                float inX = kindX + INDENT;
                Color color = variant.adds() || entry.readOnly() != null ? Ui.gray() : Ui.text();
                Ui.text(row, inX, 0f, previewX - kindX - 4f, ROW_H, entry.kind(), Ui.INS15, Ui.gray(), Alignment.LMID);
                float textX = variant.adds() ? inX : previewX + INDENT;
                Ui.text(row, textX, 0f, rowW - textX - PAD, ROW_H, entry.preview(), Ui.INS15, color, Alignment.LMID);
            } else {
                Color color = entry.readOnly() != null ? Ui.gray() : Ui.text();
                Ui.text(row, kindX, 0f, previewX - kindX - 4f, ROW_H, entry.kind(), Ui.INS15, Ui.gray(), Alignment.LMID);
                Ui.text(row, previewX, 0f, previewW, ROW_H, entry.preview(), Ui.INS15, color, Alignment.LMID);
                if (sourceW > 0f) Ui.text(row, rowW - PAD - sourceW, 0f, sourceW, ROW_H, entry.source(), Ui.INS15, Ui.gray(), Alignment.RMID);
                // added after the row's own button, so it takes the click first
                if (entry instanceof TextEntry text && entry.source != null) Ui.fold(row, 0f, 0f, FOLD_W, ROW_H, unfolded.contains(text), () -> fold(text));
            }
            listElement.addCustom(row, i == 0 ? 0f : ROW_GAP);
        }
        holder.addUIElement(listElement).inTL(-Ui.INSET, 0f);
    }

    // presets, colour field and Set in one row when they fit; else the field and Set get their own row, and narrow panels split the presets
    private void buildColour(CustomPanelAPI p, float x, float y, float w, String[] presets, Color plain, boolean editable, Consumer<String> pick) {
        int rows = colourRows(w, presets);
        float rowH = COLOUR_FIELD_H + 4f;
        float buttonY = (float) Math.floor((COLOUR_FIELD_H - Ui.BUTTON_H) / 2f);
        int perRow = rows == 3 ? (presets.length + 1) / 2 : presets.length;
        float equal = (float) Math.floor((w - 4f * (perRow - 1)) / perRow);
        float px = x;
        for (int i = 0; i < presets.length; i++) {
            String preset = presets[i];
            if (rows == 3 && i == perRow) px = x;
            float bw = rows == 3 ? equal : Ui.buttonWidth(presetName(preset));
            Ui.button(p, px, y + (rows == 3 ? i / perRow : 0) * rowH + buttonY, bw, presetName(preset), preset == null ? plain : presetColor(preset), Ui.dark(),
                    editable ? () -> pick.accept(preset) : null);
            px += bw + 4f;
        }
        float fieldX = rows == 1 ? px + 4f : x;
        float fieldY = y + (rows - 1) * rowH;
        float fieldW = x + w - fieldX - 4f - SET_W;
        CustomPanelAPI box = p.createCustomPanel(fieldW, COLOUR_FIELD_H, colourField);
        p.addComponent(box).inTL(fieldX, fieldY);
        Ui.button(p, x + w - SET_W, fieldY + buttonY, SET_W, "Set", Ui.base(), Ui.dark(), editable ? () -> {
            String token = colourField.getText().trim();
            pick.accept(token.isEmpty() ? null : token);
        } : null);
    }

    private static int colourRows(float w, String[] names) {
        float presets = -4f;
        for (String preset : names) presets += Ui.buttonWidth(presetName(preset)) + 4f;
        if (presets + 8f + MIN_COLOUR_W + 4f + SET_W <= w) return 1;
        return presets <= w ? 2 : 3;
    }

    private static String presetName(String preset) {
        return preset == null ? "Default" : Character.toUpperCase(preset.charAt(0)) + preset.substring(1);
    }

    private static Color presetColor(String preset) {
        return new Misc.Token(preset, Misc.TokenType.LITERAL).getColor(null);
    }

    // the colour row of the highlights: for the one at the caret, or for all when the caret stands in none
    private void buildMarks(CustomPanelAPI p, float x, float y, float w) {
        int row = markRow();
        if (colourField == null || row != markRow) {
            if (colourField != null) focusGroup.remove(colourField);
            colourField = new MultilineTextField(markColour(), focusGroup);
        }
        buildColour(p, x, y, w, MARK_PRESETS, Misc.getHighlightColor(), true, this::colourMarks);
    }

    private boolean marked() {
        return field != null && highlighting != null && highlighting.locked() == null && !field.marks().isEmpty();
    }

    // which colour the row shows: -2 no marks, -1 all marks, else the mark at the caret
    private int markRow() {
        return field.marks().isEmpty() ? -2 : field.markAt();
    }

    private String markColour() {
        List<MultilineTextField.Mark> marks = field.marks();
        int at = field.markAt();
        String colour = marks.get(Math.max(0, at)).colour();
        for (MultilineTextField.Mark mark : marks) {
            if (at < 0 && !Objects.equals(mark.colour(), colour)) return "";
        }
        return colour == null ? "" : colour;
    }

    // ctrl+h in the field
    private void mark() {
        Entry entry = selectedEntry();
        String blocked = entry == null ? null : entry.readOnly();
        if (blocked == null && highlighting == null) blocked = "Highlights are set on the shown text and AddText lines";
        if (blocked == null) blocked = highlighting.locked();
        if (blocked != null) {
            status(blocked, Ui.neg());
            return;
        }
        field.toggleMark();
    }

    private void colourMarks(String token) {
        int count = field.colourMarks(token);
        if (colourField != null) focusGroup.remove(colourField);
        colourField = new MultilineTextField(token == null ? "" : token, focusGroup);
        setStatus((count == 1 ? "Colour set" : "Colour set for all " + count + " highlights") + ", Apply keeps it", Ui.gray());
        rebuild();
    }

    // null when a word is not where the game finds it in this text
    private static List<MultilineTextField.Mark> marksOf(String text, RowHighlights.Highlights highlights) {
        List<String> words = highlights.words();
        int[] at = RowHighlights.place(text, words);
        List<MultilineTextField.Mark> marks = new ArrayList<>();
        for (int i = 0; i < at.length; i++) {
            if (words.get(i).isEmpty()) continue;
            if (at[i] < 0) return null;
            marks.add(new MultilineTextField.Mark(at[i], at[i] + words.get(i).length(), i < highlights.colours().size() ? highlights.colours().get(i) : null));
        }
        return marks;
    }

    private record Highlight(List<String> words, List<String> colours) {

    }

    // the marks as highlight lines, null when the row says the same already; no colour and h are the same colour
    private Highlight highlightChange(String text) {
        if (highlighting == null || highlighting.locked() != null || text.isBlank()) return null;
        List<String> words = new ArrayList<>();
        List<String> colours = new ArrayList<>();
        List<String> now = new ArrayList<>();
        for (MultilineTextField.Mark mark : field.marks()) {
            words.add(text.substring(mark.start(), mark.end()));
            colours.add(mark.colour());
            now.add(Objects.requireNonNullElse(mark.colour(), RowHighlights.DEFAULT));
        }
        List<String> before = new ArrayList<>();
        for (int i = 0; i < highlighting.words().size(); i++) {
            before.add(i < highlighting.colours().size() ? highlighting.colours().get(i) : RowHighlights.DEFAULT);
        }
        return words.equals(highlighting.words()) && now.equals(before) ? null : new Highlight(words, colours);
    }

    private void buildButtons(CustomPanelAPI p, float x, float y, float w) {
        int pending = PendingEdits.size();
        float right = x + w;
        String save = pending == 0 ? "Save" : "Save (" + pending + ")";
        String[] names = {"Edit", "Tools", "Advanced"};
        boolean[] on = {!tools && !advanced, tools, advanced};
        // three toggles of 80 px do not fit a 360 px panel beside Close and Save: there Close and Save shrink to their labels,
        // and each toggle takes its label's width and a share of what is left. the engine cuts a toggle's label with less than 18 px around it
        boolean tight = names.length * TOGGLE_W > w - SAVE_W - BUTTON_GAP - SMALL_W - GAP - 5f * (names.length - 1);
        float saveW = tight ? Math.max(Ui.buttonWidth("Save (99)"), Ui.buttonWidth(save)) : SAVE_W;
        float closeW = tight ? Ui.buttonWidth("Close") : SMALL_W;
        float between = tight ? 3f : 5f;
        ButtonAPI saveButton = Ui.button(p, right - saveW, y, saveW, save, Ui.text(), Ui.fill(Ui.GREEN), CutStyle.TL_BR, pending == 0 ? null : this::save);
        if (pending > 0) Ui.tooltip(p, saveButton, 360f, TooltipMakerAPI.TooltipLocation.ABOVE, "Save writes", PendingEdits.summary().toArray(new String[0]));
        Ui.button(p, right - saveW - BUTTON_GAP - closeW, y, closeW, "Close", Ui.base(), Ui.dark(), CutStyle.TL_BR, this::close);
        float room = w - saveW - BUTTON_GAP - closeW - GAP - between * (names.length - 1);
        float labels = 0f;
        for (String name : names) labels += (float) Math.ceil(Ui.width(name, Ui.ORB12));
        float pad = (float) Math.floor((room - labels) / names.length);
        float toggleX = x;
        for (int i = 0; i < names.length; i++) {
            int index = i;
            float toggleW = tight ? (float) Math.ceil(Ui.width(names[i], Ui.ORB12)) + pad : TOGGLE_W;
            Ui.toggle(p, toggleX, y + 1f, toggleW, Ui.BUTTON_H - 2f, names[i], on[i], () -> view(index == 1, index == 2));
            toggleX += toggleW + between;
        }
    }

    private void view(boolean toolsView, boolean advancedView) {
        tools = toolsView;
        if (advanced != advancedView) {
            advanced = advancedView;
            reopenAdvanced = advanced;
            place();
            if (advanced) this.advancedView.shown();
            if (advanced) this.advancedView.status();
            else setStatus("", Ui.gray());
            if (advanced) warnVanilla();
        }
        Entry entry = selectedEntry();
        if (!tools && !advanced && memoryChanged && field != null && entry != null) {
            tokens = Tokens.of(entry.ruleId, dialog);
            field.tokens(tokens, root.getPosition());
            warnField();
        }
        if (!tools && !advanced) memoryChanged = false;
        rebuild();
    }

    private void apply() {
        Entry entry = selectedEntry();
        if (entry == null || field == null) return;
        if (entry.readOnly() != null) {
            setStatus(entry.readOnly(), Ui.neg());
            rebuild();
            return;
        }
        try {
            String text = field.getText();
            Highlight change = highlightChange(text);
            boolean same = text.replaceAll("\\s+$", "").equals(entry.text());
            String warning = same && change != null ? null : entry.apply(text, dialog);
            if (change != null) {
                entry.highlight(change.words(), change.colours(), dialog);
                highlighting = entry.highlights();
            }
            if (!unfolded.isEmpty()) variants(entry);
            String applied = "Applied, " + PendingEdits.size() + " unsaved";
            String check = checkField(-1, -1);
            if (warning == null && check != null) warning = applied + ". " + check;
            setStatus(warning != null ? warning : applied, warning != null ? Misc.getHighlightColor() : Misc.getPositiveHighlightColor());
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
        if (option.readOnly() != null) {
            setStatus(option.readOnly(), Ui.neg());
            rebuild();
            return;
        }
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
        advancedView.saving();
        List<String> report = PendingEdits.save();
        for (String line : report) log.info(line);
        boolean failed = PendingEdits.size() > 0;
        List<String> loaded = loadWritten();
        for (String line : loaded) log.info(line);
        report.addAll(loaded);
        boolean bad = failed;
        for (String line : loaded) bad |= !line.startsWith("Loaded");
        // the status line is one line: what went wrong stands first, the rest is in its tooltip
        List<String> lines = new ArrayList<>();
        for (String line : report) {
            if (line.startsWith(NOT_LOADED) || !line.startsWith("Saved ") && !line.startsWith("Loaded ")) lines.add(line);
        }
        for (String line : report) {
            if (!lines.contains(line)) lines.add(line);
        }
        String message = String.join(Entry.SEP, lines);
        if (!bad && !loaded.isEmpty()) {
            int rows = 0;
            for (String line : report) {
                if (line.startsWith("Saved ")) rows += Integer.parseInt(line.split(" ")[1]);
            }
            message = "Saved " + rows + (rows == 1 ? " row and loaded it" : " rows and loaded them") + ". Back runs the step again with " + (rows == 1 ? "it." : "them.");
        }
        if (!loaded.isEmpty()) refresh();
        setStatus(message, bad ? Ui.neg() : Misc.getPositiveHighlightColor());
        rebuild();
    }

    // the game reads each rules path again whose saved rows it does not run yet; a path with a row its loader would stop on is left as the game has it
    private List<String> loadWritten() {
        Map<String, String> paths = new LinkedHashMap<>();
        for (PendingEdits.Written file : PendingEdits.written()) {
            String problem = file.problem() == null ? null : file.file().shortName() + ", " + file.problem();
            paths.merge(file.file().relative(), problem == null ? "" : problem, (old, next) -> old.isEmpty() ? next : old);
        }
        List<String> report = new ArrayList<>();
        for (var path : paths.entrySet()) {
            if (!path.getValue().isEmpty()) {
                report.add(NOT_LOADED + path.getValue() + " Fix the row and save again, the game keeps the rules it has.");
                continue;
            }
            try {
                RulesReloadPatch.reload(path.getKey(), dialog, LiveRules.memory(dialog));
                DialogueTracker.reloaded();
                PendingEdits.loaded(path.getKey());
                RuleFiles.loaded(path.getKey());
                report.add("Loaded " + path.getKey());
            } catch (RuntimeException ex) {
                log.error("Dialogue editor: loading " + path.getKey() + " again failed", ex);
                DialogueTracker.reloaded();
                report.add("Loading " + path.getKey() + " failed: " + loadReason(ex.getMessage()) + LOAD_LEFT);
            }
        }
        return report;
    }

    // the loader names the path the status names already and lists every enabled mod's full path; the log keeps it whole
    private static String loadReason(String message) {
        if (message == null) return "";
        String reason = message.replaceFirst("^Error loading \\[[^\\]]*\\] resource, ", "")
                .replaceAll("not found in \\[[^\\]]*\\]", "not found in the game or an enabled mod").replaceAll("\\[[^\\]]{60,}\\]", "[...]");
        return reason.endsWith(".") ? reason : reason + ".";
    }
}
