package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RowChecks;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowWords;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.TextChecks;
import dialogueeditor.tracking.DialogueTracker;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;

// the Advanced view: the rows of the step left, the selected row as a form right. the editor builds its panel again on every change, so the fields are kept here and added again
final class AdvancedView {

    private static final String[] COLUMNS = {"id", "trigger", "conditions", "script", "text", "options"};
    private static final List<String> DEFAULT_HEADER = List.of("id", "trigger", "conditions", "script", "text", "options", "notes");
    private static final String DEFAULT_PATH = "data/campaign/rules.csv";
    private static final float LABEL_W = 84f;
    private static final float ROW_H = 22f;
    private static final float FIELD_H = 24f;
    private static final float OPTION_H = 22f;
    private static final float OPTION_GAP = 4f;
    private static final int OPTIONS_SHOWN = 3;
    private static final float ORDER_W = 34f;
    private static final float ADD_W = 76f;
    private static final float MARK = 16f;
    private static final float BAR_W = 4f;
    private static final float TRIGGER_X = 54f;

    // a row of the list: one the step fired, one saved from here in this step, or one that waits for Save
    private static final class Row {

        final RuleAPI rule;
        final RuleFiles.Source source;
        final PendingEdits.Added added;

        Row(RuleAPI rule, RuleFiles.Source source, PendingEdits.Added added) {
            this.rule = rule;
            this.source = source;
            this.added = added;
        }

        String cell(String column) {
            if (added != null) return added.cell(column);
            if (source != null) return source.cell(column);
            return column.equals("id") ? rule.getId() : column.equals("trigger") ? rule.getTrigger() : "";
        }

        RuleFiles.RuleFile file() {
            return added != null ? added.file() : source == null ? null : source.file();
        }

        boolean locked() {
            RuleFiles.RuleFile file = file();
            return file == null || ModLocks.locked(file.modId());
        }

        // the id the game knows the row by, for its tokens
        String ruleId() {
            return rule != null ? rule.getId() : source != null ? source.rowId() : added.cell("id");
        }

        String key() {
            if (added != null) return "new\n" + System.identityHashCode(added);
            return source == null ? "rule\n" + rule.getId() : source.file().path() + "\n" + source.rowId();
        }
    }

    // a # line of the options cell and the option line it stands behind, null for the top of the cell
    private record Kept(RowEdits.OptionRow line, OptionFields behind) {

    }

    // fresh: the line was added in the form and never had an id
    private record OptionFields(MultilineTextField order, MultilineTextField id, MultilineTextField label, boolean fresh) {

    }

    private final EditorPanel editor;
    private List<Row> rows = new ArrayList<>();
    private final List<RuleFiles.Wanted> kept = new ArrayList<>();
    private Row picked;
    private TooltipMakerAPI list;
    private float offset;
    private boolean reveal;
    private List<Trace.Fired> fired = List.of();
    private boolean unread;

    private List<MultilineTextField> focusGroup = new ArrayList<>();
    private final Map<String, MultilineTextField> fields = new LinkedHashMap<>();
    private final Map<String, String> shown = new HashMap<>();
    private final List<OptionFields> options = new ArrayList<>();
    private final List<Kept> skipped = new ArrayList<>();
    private String optionsShown = "";
    private int optionTop;
    private Set<String> unanswered = new HashSet<>();
    private String problem;
    private String warning;
    private boolean changed;
    private String checkedId;
    private String checkedIdProblem;

    AdvancedView(EditorPanel editor) {
        this.editor = editor;
    }

    // the step was read again. the lean views only note it: the read looks rows up in the files and scans them for the options rows answer
    void read(List<Trace.Fired> fired, boolean stepChanged, boolean visible) {
        if (stepChanged) kept.clear();
        this.fired = fired;
        unread = !visible;
        if (visible) read();
    }

    // the view is shown after a lean one
    void shown() {
        if (unread) read();
    }

    // the rows of the step in firing order, each once, then the rows saved from here, new rows behind the row they go after
    private void read() {
        unread = false;
        String keep = picked == null ? null : picked.key();
        String keepId = picked == null ? null : picked.cell("id").trim();
        List<Row> read = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Trace.Fired entry : fired) {
            // a rule from before the game read its rules again that no file has any more was renamed here; its new row is one of the kept ones
            if (entry.source() == null && DialogueTracker.stale(entry.rule())) continue;
            if (seen.add(entry.rule().getId() + "\n" + entry.rule().getTrigger())) read.add(new Row(entry.rule(), entry.source(), null));
        }
        if (!kept.isEmpty()) {
            RuleFiles.Lookup lookup = RuleFiles.find(kept);
            EditorPanel.pending(lookup);
            for (RuleFiles.Wanted wanted : kept) {
                RuleFiles.Source source = lookup.source(wanted.id(), wanted.trigger());
                if (source != null && seen.add(wanted.id() + "\n" + wanted.trigger())) read.add(new Row(null, source, null));
            }
        }
        for (PendingEdits.Added added : PendingEdits.added()) {
            int at = read.size();
            for (int i = 0; i < read.size(); i++) {
                Row row = read.get(i);
                boolean file = row.file() != null && row.file().path().equals(added.file().path());
                if (file && row.source != null && row.source.rowId().equals(added.behind())) at = i + 1;
                else if (file && row.added != null && Objects.equals(row.added.behind(), added.behind())) at = i + 1;
            }
            read.add(at, new Row(null, null, added));
        }
        rows = read;
        // a copy or a save moves the selected row to another file or gives it its saved id
        Row next = rows.isEmpty() ? null : rows.get(0);
        for (Row row : rows) {
            if (keepId != null && !keepId.isEmpty() && row.cell("id").trim().equals(keepId)) next = row;
        }
        for (Row row : rows) {
            if (row.key().equals(keep)) next = row;
        }
        select(next);
    }

    // rows that Save gives another id, and new rows, are not rows the step fired; they stay listed until the next step
    void saving() {
        if (unread) read();
        for (Row row : rows) {
            String id = row.cell("id").trim();
            boolean renamed = row.source != null && !id.equals(row.source.rowId());
            if (!id.isEmpty() && (row.added != null || renamed)) kept.add(new RuleFiles.Wanted(id, row.cell("trigger").trim(), null));
        }
    }

    private void select(Row row) {
        picked = row;
        reveal = true;
        focusGroup = new ArrayList<>();
        fields.clear();
        shown.clear();
        options.clear();
        skipped.clear();
        optionTop = 0;
        problem = null;
        changed = false;
        checkedId = null;
        unanswered = new HashSet<>();
        if (row == null) return;
        Tokens tokens = Tokens.of(row.ruleId(), editor.dialog());
        RuleWords words = new RuleWords(() -> RowEdits.optionRows(optionsCell()));
        for (String column : COLUMNS) {
            if (column.equals("options")) continue;
            MultilineTextField field = new MultilineTextField(row.cell(column), focusGroup);
            if (column.equals("id") || column.equals("trigger")) {
                field.oneLine(null);
                field.compact();
                field.hint(column.equals("id") ? "row id" : "trigger");
            } else {
                field.tokens(tokens, editor.bounds());
            }
            if (column.equals("trigger")) field.words(words.in(RowWords.Cell.TRIGGER), editor.bounds());
            if (column.equals("conditions")) field.words(words.in(RowWords.Cell.CONDITIONS), editor.bounds());
            if (column.equals("script")) field.words(words.in(RowWords.Cell.SCRIPT), editor.bounds());
            wire(field);
            fields.put(column, field);
            shown.put(column, field.getText());
        }
        OptionFields before = null;
        for (RowEdits.OptionRow option : RowEdits.optionRows(row.cell("options"))) {
            if (option.raw() != null) skipped.add(new Kept(option, before));
            else options.add(before = option(option, false));
        }
        if (!row.locked()) options.add(option(new RowEdits.OptionRow("", "", "", null), true));
        optionsShown = optionsCell();
        answered();
        check();
    }

    private OptionFields option(RowEdits.OptionRow row, boolean fresh) {
        MultilineTextField order = new MultilineTextField(row.order(), focusGroup);
        MultilineTextField id = new MultilineTextField(row.id(), focusGroup);
        MultilineTextField label = new MultilineTextField(row.text(), focusGroup);
        id.hint("option id");
        label.hint("Label");
        for (MultilineTextField field : List.of(order, id, label)) {
            field.oneLine(null);
            field.compact();
            wire(field);
        }
        return new OptionFields(order, id, label, fresh);
    }

    private void wire(MultilineTextField field) {
        if (picked.locked()) field.lock();
        field.onEdit(this::edited);
        field.onApply(editor::askApply);
        field.onFocus(() -> focused(field));
        field.tabStop();
    }

    // the field with the focus is added last so its token list draws over the others; an option line out of sight is scrolled to
    private void focused(MultilineTextField field) {
        for (int i = 0; i < options.size(); i++) {
            OptionFields line = options.get(i);
            if (field == line.order() || field == line.id() || field == line.label()) optionTop = Math.max(i - OPTIONS_SHOWN + 1, Math.min(i, optionTop));
        }
        editor.redraw();
    }

    private void edited() {
        if (picked == null) return;
        if (!options.isEmpty() && !picked.locked()) {
            OptionFields last = options.get(options.size() - 1);
            if (!(last.order().getText() + last.id().getText() + last.label().getText()).isEmpty()) {
                options.add(option(new RowEdits.OptionRow("", "", "", null), true));
                editor.redraw();
            }
        }
        String before = problem;
        String warned = warning;
        boolean was = changed;
        check();
        if (Objects.equals(before, problem) && Objects.equals(warned, warning) && was == changed) return;
        if (problem != null) editor.status(problem, Ui.neg());
        else if (warning != null) editor.status(warning, Misc.getHighlightColor());
        else if (before != null || warned != null) editor.status("", Ui.gray());
        editor.redraw();
    }

    // what would stop the game loading the row, as a sentence for the status line; null lets Apply through
    private void check() {
        problem = null;
        warning = null;
        changed = false;
        if (picked == null || picked.locked()) return;
        for (String column : COLUMNS) changed |= changed(column);
        MultilineTextField text = fields.get("text");
        warning = TextChecks.text(value("text"), text == null ? -1 : text.caret());
        String id = value("id");
        if (id.isEmpty()) problem = "A row needs an id.";
        else if (id.startsWith("#")) problem = "An id that starts with # makes the row a comment.";
        else if (value("trigger").isEmpty()) problem = "A row needs a trigger.";
        if (problem == null) problem = RowChecks.row(value("conditions"), value("script"), "");
        if (problem == null) problem = optionProblem();
        if (problem == null) problem = LiveRules.unknownCommand("Conditions", value("conditions"));
        if (problem == null) problem = LiveRules.unknownCommand("Script", value("script"));
        if (problem == null) problem = idProblem(id);
    }

    private String optionProblem() {
        int number = 0;
        for (OptionFields line : options) {
            String order = line.order().getText().trim();
            String id = line.id().getText();
            if (dropped(line)) continue;
            number++;
            if (id.isEmpty()) return "Option " + number + ": needs an id.";
            if (id.contains(":")) return "Option " + number + ": an id can not hold a colon.";
            if (!order.isEmpty()) {
                try {
                    Float.parseFloat(order);
                } catch (NumberFormatException ex) {
                    return "Option " + number + ": the order is a number.";
                }
            }
        }
        return RowChecks.options(optionsCell());
    }

    // an emptied id takes the option out; a line added here only counts once something is typed in it
    private static boolean dropped(OptionFields line) {
        if (!line.id().getText().isEmpty()) return false;
        return !line.fresh() || (line.order().getText() + line.label().getText()).isEmpty();
    }

    // the same id twice in one file stops the game loading it; asked once per typed id, the file is read for it
    private String idProblem(String id) {
        if (picked.added == null && id.equals(picked.source.rowId())) return null;
        if (id.equals(checkedId)) return checkedIdProblem;
        RuleFiles.RuleFile file = picked.file();
        String found = null;
        int line = RuleFiles.line(file, id);
        if (line > 0) found = id + " is already in " + file.shortName() + ", line " + line + ".";
        for (PendingEdits.Added other : PendingEdits.added()) {
            if (other != picked.added && other.file().path().equals(file.path()) && other.cell("id").trim().equals(id)) found = id + " is already a new row for " + file.shortName() + ".";
        }
        checkedId = id;
        checkedIdProblem = found;
        return found;
    }

    private boolean changed(String column) {
        if (column.equals("options")) return !optionsCell().equals(optionsShown);
        return !fields.get(column).getText().equals(shown.get(column));
    }

    private String value(String column) {
        if (column.equals("options")) return optionsCell();
        String text = fields.get(column).getText();
        return column.equals("id") || column.equals("trigger") ? text.trim() : Entry.trimEnd(text);
    }

    private String optionsCell() {
        List<RowEdits.OptionRow> lines = new ArrayList<>();
        for (Kept kept : skipped) {
            if (kept.behind() == null) lines.add(kept.line());
        }
        for (OptionFields line : options) {
            if (!dropped(line)) lines.add(new RowEdits.OptionRow(line.order().getText().trim(), line.id().getText(), line.label().getText(), null));
            for (Kept kept : skipped) {
                if (kept.behind() == line) lines.add(kept.line());
            }
        }
        return RowEdits.optionsCell(lines);
    }

    // the options of the row as saved or applied that no row on the click trigger answers, new rows that wait for Save included
    private void answered() {
        Set<String> ids = new HashSet<>();
        for (RowEdits.OptionRow option : RowEdits.optionRows(picked.cell("options"))) {
            if (option.raw() == null && !option.id().trim().isEmpty()) ids.add(option.id().trim());
        }
        unanswered = new HashSet<>(ids);
        if (ids.isEmpty()) return;
        unanswered.removeAll(RuleFiles.answered(ids));
        for (PendingEdits.Added added : PendingEdits.added()) {
            if (!added.cell("trigger").trim().equals(RuleFiles.CLICK)) continue;
            Matcher option = RuleFiles.OPTION.matcher(added.cell("conditions"));
            while (option.find()) unanswered.remove(option.group(1));
        }
    }

    // ctrl+enter and the Apply button
    void apply() {
        if (picked == null || picked.locked()) return;
        check();
        if (problem != null) {
            editor.status(problem, Ui.neg());
            return;
        }
        if (!changed) return;
        try {
            for (String column : COLUMNS) {
                if (!changed(column)) continue;
                String value = value(column);
                if (picked.added != null) {
                    picked.added.cells().put(column, value);
                    continue;
                }
                String old = picked.source.cell(column);
                Entry.stage(picked.source, column, cell -> RowEdits.replaceCell(cell, old, value, column), column, column.equals("text"), false);
            }
            if (picked.added != null) PendingEdits.changed();
            for (var field : fields.entrySet()) shown.put(field.getKey(), field.getValue().getText());
            optionsShown = optionsCell();
            checkedId = null;
            answered();
            check();
            String odd = TextChecks.text(value("text"), -1);
            if (odd != null) editor.status("Applied, " + PendingEdits.size() + " unsaved. " + odd, Misc.getHighlightColor());
            else editor.status("Applied, " + PendingEdits.size() + " unsaved. Conditions, script and new rows load with Save.", Misc.getPositiveHighlightColor());
        } catch (RowEdits.EditException ex) {
            editor.status(ex.getMessage(), Ui.neg());
        }
    }

    private void newRow() {
        Row anchor = picked;
        add(new HashMap<>(), anchor == null ? "New row" : "New row after " + anchor.cell("id"));
    }

    private void duplicate() {
        Map<String, String> cells = new HashMap<>();
        for (String column : COLUMNS) cells.put(column, picked.cell(column));
        String id = freeId(picked.cell("id").trim());
        cells.put("id", id);
        add(cells, "Copy of " + picked.cell("id") + " as " + id);
    }

    private void answer(String option) {
        Map<String, String> cells = new HashMap<>();
        cells.put("id", freeId(option));
        cells.put("trigger", RuleFiles.CLICK);
        cells.put("conditions", "$option == " + option);
        add(cells, "New row for the option " + option + ", after " + picked.cell("id"));
    }

    // the name itself when no rules file and no new row has it, else the name with the first free number
    private static String freeId(String name) {
        for (int i = 1; i < 100; i++) {
            String id = i == 1 ? name : name + i;
            boolean taken = RuleFiles.taken(id);
            for (PendingEdits.Added added : PendingEdits.added()) taken |= added.cell("id").trim().equals(id);
            if (!taken) return id;
        }
        return name + System.currentTimeMillis();
    }

    // a new row goes behind the selected row, in its file; when that mod is locked or no row is selected, to the end of the file of the mod marked Go here
    private void add(Map<String, String> cells, String what) {
        RuleFiles.RuleFile home = picked == null ? null : picked.file();
        RuleFiles.RuleFile file = home;
        String behind = null;
        List<String> header = null;
        if (home != null && !ModLocks.locked(home.modId())) {
            behind = picked.added != null ? picked.added.behind() : picked.source.rowId();
            header = picked.added != null ? picked.added.header() : picked.source.header();
        } else {
            String target = ModLocks.target();
            file = target == null || ModLocks.locked(target) ? null : RuleFiles.fileOf(target, home == null ? DEFAULT_PATH : home.relative());
            if (file == null) {
                editor.askTarget();
                return;
            }
            header = RuleFiles.header(file);
            if (header == null) header = picked != null && picked.source != null ? picked.source.header() : DEFAULT_HEADER;
        }
        PendingEdits.Added row = new PendingEdits.Added(file, behind, new ArrayList<>(header), cells);
        PendingEdits.add(row);
        read(editor.fired(), false, true);
        for (Row listed : rows) {
            if (listed.added == row) select(listed);
        }
        offset = Math.max(0, rows.indexOf(picked) - 2) * (ROW_H + EditorPanel.ROW_GAP);
        list = null;
        editor.status(what + " in " + file.modName() + ", " + file.shortName() + ".", Ui.gray());
    }

    private void remove() {
        PendingEdits.remove(picked.added);
        picked = null;
        read(editor.fired(), false, true);
        editor.status("Removed the new row.", Ui.gray());
    }

    void keepScroll() {
        if (list != null && list.getExternalScroller() != null) offset = list.getExternalScroller().getYOffset();
        list = null;
    }

    // a newly selected row is scrolled into sight: a step change keeps the place of the list before, and a new row can land below the last one shown
    void restoreScroll() {
        ScrollPanelAPI scroller = list == null ? null : list.getExternalScroller();
        int at = rows.indexOf(picked);
        if (reveal && scroller != null && at >= 0) {
            float top = at * (ROW_H + EditorPanel.ROW_GAP);
            offset = Math.max(top + ROW_H + 2f - scroller.getPosition().getHeight(), Math.min(top, offset));
        }
        if (scroller != null) reveal = false;
        EditorPanel.restoreScroll(list, offset);
    }

    // left column: step strip, row list, row buttons; right: the form. from y down to bottom
    void build(CustomPanelAPI p, float x, float y, float w, float bottom) {
        boolean wide = w >= 1000f;
        float lw = wide ? 300f : 240f;
        float gap = wide ? 20f : 16f;
        editor.buildStep(p, x, y, lw);
        float ly = y + EditorPanel.STEP_H + 20f;
        Ui.head(p, x, ly, lw, new Object[]{"Rows of this step", EditorPanel.PAD, lw - 60f, Alignment.LMID},
                new Object[]{String.valueOf(rows.size()), lw - EditorPanel.PAD - 40f, 40f, Alignment.RMID});
        ly += Ui.HEADING_H + EditorPanel.ROW_GAP;
        float bankY = bottom - Ui.BUTTON_H;
        buildList(p, x, ly, lw, ToolTab.listHeight(bankY - EditorPanel.GAP - ly, ROW_H));
        buildBank(p, x, bankY, lw);
        if (picked != null) buildForm(p, x + lw + gap, y, w - lw - gap, bottom, wide);
    }

    private void buildList(CustomPanelAPI p, float x, float y, float w, float h) {
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        list = holder.createUIElement(w + Ui.INSET, h, true);
        float rowW = w - 10f;
        float sourceW = w >= 300f ? 110f : 96f;
        if (rows.isEmpty()) {
            CustomPanelAPI row = holder.createCustomPanel(rowW, ROW_H, new Ui.Canvas(null));
            Ui.text(row, EditorPanel.PAD, 0f, rowW - 2f * EditorPanel.PAD, ROW_H, "No rule fired in this step.", Ui.INS15, Ui.gray(), Alignment.LMID);
            list.addCustom(row, 0f);
        }
        for (int i = 0; i < rows.size(); i++) {
            Row entry = rows.get(i);
            CustomPanelAPI row = holder.createCustomPanel(rowW, ROW_H, new Ui.Canvas(null));
            TooltipMakerAPI area = row.createUIElement(rowW + Ui.INSET, ROW_H, false);
            ButtonAPI button = area.addAreaCheckbox("", (Runnable) () -> {
                select(entry);
                status();
                editor.redraw();
            }, Ui.base(), Ui.dark(), Ui.bright(), rowW, ROW_H, 0f);
            row.addUIElement(area).inTL(-Ui.INSET, 0f);
            button.setChecked(entry == picked);
            Ui.tooltip(row, button, 420f, TooltipMakerAPI.TooltipLocation.BELOW, where(entry));
            String id = entry.cell("id").trim();
            Ui.text(row, EditorPanel.PAD, 0f, rowW - sourceW - 3f * EditorPanel.PAD, ROW_H, id.isEmpty() ? "no id yet" : id, Ui.INS15,
                    id.isEmpty() || entry.file() == null ? Ui.gray() : Ui.text(), Alignment.LMID);
            String source = entry.added != null ? "new" : entry.file() == null ? "" : entry.file().modName();
            Ui.text(row, rowW - EditorPanel.PAD - sourceW, 0f, sourceW, ROW_H, source, Ui.INS15, entry.added != null ? Misc.getHighlightColor() : Ui.gray(), Alignment.RMID);
            list.addCustom(row, i == 0 ? 0f : EditorPanel.ROW_GAP);
        }
        holder.addUIElement(list).inTL(-Ui.INSET, 0f);
    }

    private static String where(Row row) {
        String trigger = row.cell("trigger").trim();
        String head = trigger.isEmpty() ? "" : trigger + Entry.SEP;
        if (row.added != null) return head + row.added.file().modName() + Entry.SEP + row.added.file().shortName() + Entry.SEP + "new row";
        return row.source == null ? head + "not found in a rules file" : head + Entry.where(row.source);
    }

    // the buttons take their label's width when the three do not fit the column
    private void buildBank(CustomPanelAPI p, float x, float y, float w) {
        boolean remove = picked != null && picked.added != null;
        boolean tight = 96f + 6f + 96f + (remove ? 6f + 80f : 0f) > w;
        float newW = tight ? Ui.buttonWidth("New row") : 96f;
        float copyW = tight ? Ui.buttonWidth("Duplicate") : 96f;
        Ui.button(p, x, y, newW, "New row", Ui.base(), Ui.dark(), this::newRow);
        Ui.button(p, x + newW + 6f, y, copyW, "Duplicate", Ui.base(), Ui.dark(), picked == null || picked.file() == null ? null : this::duplicate);
        if (remove) Ui.button(p, x + newW + copyW + 12f, y, tight ? Ui.buttonWidth("Remove") : 80f, "Remove", Ui.text(), Ui.fill(Ui.RED), this::remove);
    }

    private void buildForm(CustomPanelAPI p, float x, float y, float w, float bottom, boolean wide) {
        float fx = x + LABEL_W;
        float fw = w - LABEL_W;
        boolean copy = picked.source != null && ModLocks.locked(picked.source.file().modId());
        float bw = copy ? Ui.buttonWidth("Copy to my mod") : EditorPanel.SMALL_W;
        // the narrow form has no room for file and line beside a trigger box that holds DialogOptionSelected and OpenInteractionDialog whole; the list's tooltip has them
        float triggerW = wide ? 200f : 176f;
        float idW = wide ? 200f : fw - bw - 12f - TRIGGER_X - 16f - triggerW;
        label(p, x, y, FIELD_H, "Id", null);
        float tx = fx + idW + 16f;
        Ui.text(p, tx, y, TRIGGER_X - 4f, FIELD_H, "Trigger", Ui.INS15, Ui.gray(), Alignment.LMID);
        float sx = tx + TRIGGER_X + triggerW + 12f;
        float sw = x + w - bw - 12f - sx;
        if (sw >= 56f && picked.file() != null) {
            String line = picked.source != null && picked.source.line() > 0 ? "line " + picked.source.line() : "new row";
            String full = picked.file().shortName() + Entry.SEP + line;
            Ui.text(p, sx, y, sw, FIELD_H, Ui.width(full, Ui.INS15) + 2f <= sw ? full : line, Ui.INS15, Ui.gray(), Alignment.LMID);
        }
        if (copy) {
            RuleFiles.RuleFile target = editor.copyTarget(picked.source);
            String reason = target == null ? null : RuleFiles.copyBlock(picked.source.file(), target);
            ButtonAPI button = Ui.button(p, x + w - bw, y, bw, "Copy to my mod", Ui.base(), Ui.dark(), reason != null ? null : () -> editor.copy(picked.source, target));
            if (reason != null) Ui.tooltip(p, button, 360f, TooltipMakerAPI.TooltipLocation.BELOW, reason);
        } else {
            Ui.button(p, x + w - bw, y, bw, "Apply", Ui.base(), Ui.dark(), picked.locked() || problem != null || !changed ? null : () -> {
                apply();
                editor.redraw();
            });
        }

        // conditions, script and text share what the top row and the option lines leave, as 46 : 64 : 46
        float optionsH = OPTIONS_SHOWN * (OPTION_H + OPTION_GAP) - OPTION_GAP;
        float top = y + FIELD_H + EditorPanel.GAP;
        float room = bottom - optionsH - top - 3f * EditorPanel.GAP;
        float small = (float) Math.floor(room * 46f / 156f);
        float scriptH = room - 2f * small;
        float conditionsY = top;
        float scriptY = conditionsY + small + EditorPanel.GAP;
        float textY = scriptY + scriptH + EditorPanel.GAP;
        float optionsY = textY + small + EditorPanel.GAP;

        int score = Trace.score(value("conditions"));
        int variants = RowEdits.variants(value("text")).size();
        int count = 0;
        for (OptionFields line : options) count += dropped(line) ? 0 : 1;
        label(p, x, conditionsY, 20f, "Conditions", score < 0 ? null : "score " + score);
        label(p, x, scriptY, 20f, "Script", null);
        label(p, x, textY, 20f, "Text", variants > 1 ? variants + " variants" : null);
        label(p, x, optionsY, OPTION_H, "Options", String.valueOf(count));

        // the field with the focus goes in last: its token list draws over the fields added before it and takes their clicks
        List<Runnable> last = new ArrayList<>();
        place(p, fields.get("id"), fx, y, idW, FIELD_H, last);
        place(p, fields.get("trigger"), tx + TRIGGER_X, y, triggerW, FIELD_H, last);
        place(p, fields.get("conditions"), fx, conditionsY, fw, small, last);
        place(p, fields.get("script"), fx, scriptY, fw, scriptH, last);
        place(p, fields.get("text"), fx, textY, fw, small, last);
        buildOptions(p, fx, optionsY, fw, wide, last);
        for (Runnable add : last) add.run();
    }

    private static void label(CustomPanelAPI p, float x, float y, float h, String name, String note) {
        // beside a one line box the label is centred in the box's height, beside a text box it stands at the first line
        Ui.text(p, x, y + (h > 20f ? 0f : 2f), LABEL_W - 8f, h, name, Ui.INS15, Ui.gray(), Alignment.LMID);
        if (note != null) Ui.text(p, x, y + 21f, LABEL_W - 8f, 20f, note, Ui.INS15, Ui.gray(), Alignment.LMID);
    }

    private static void place(CustomPanelAPI p, MultilineTextField field, float x, float y, float w, float h, List<Runnable> last) {
        Runnable add = () -> p.addComponent(p.createCustomPanel(w, h, field)).inTL(x, y);
        if (field.isFocused()) last.add(add);
        else add.run();
    }

    // one line per option: order, id, label; an option no row answers gets the quest marker and Add row. the wheel moves the lines when there are more than fit
    private void buildOptions(CustomPanelAPI p, float x, float y, float w, boolean wide, List<Runnable> last) {
        float idW = wide ? 180f : 140f;
        int most = Math.max(0, options.size() - OPTIONS_SHOWN);
        optionTop = Math.max(0, Math.min(most, optionTop));
        float barW = most > 0 ? BAR_W + 4f : 0f;
        for (int i = optionTop; i < Math.min(options.size(), optionTop + OPTIONS_SHOWN); i++) {
            OptionFields line = options.get(i);
            float rowY = y + (i - optionTop) * (OPTION_H + OPTION_GAP);
            String id = line.id().getText().trim();
            boolean missing = !picked.locked() && !id.isEmpty() && unanswered.contains(id);
            float labelX = x + ORDER_W + 4f + idW + 4f;
            float labelW = x + w - barW - labelX - (missing ? MARK + ADD_W + 16f : 0f);
            place(p, line.order(), x, rowY, ORDER_W, OPTION_H, last);
            place(p, line.id(), x + ORDER_W + 4f, rowY, idW, OPTION_H, last);
            place(p, line.label(), labelX, rowY, labelW, OPTION_H, last);
            if (!missing) continue;
            CustomPanelAPI mark = questMark(p, labelX + labelW + 8f, rowY + (float) Math.floor((OPTION_H - MARK) / 2f));
            ButtonAPI add = Ui.button(p, x + w - barW - ADD_W, rowY - 1f, ADD_W, "Add row", Ui.base(), Ui.dark(), () -> answer(id));
            String[] tip = {"No row answers this option. Adds one after this row."};
            Ui.tooltip(p, mark, 300f, TooltipMakerAPI.TooltipLocation.ABOVE, tip);
            Ui.tooltip(p, add, 300f, TooltipMakerAPI.TooltipLocation.ABOVE, tip);
        }
        if (most == 0) return;
        float h = OPTIONS_SHOWN * (OPTION_H + OPTION_GAP) - OPTION_GAP;
        int top = optionTop;
        int size = options.size();
        // added after the fields, so it sees the wheel before them
        last.add(0, () -> p.addComponent(p.createCustomPanel(w, h, new Ui.Canvas((pos, alpha) -> {
            float barX = pos.getX() + pos.getWidth() - BAR_W;
            float thumb = Math.max(12f, (float) Math.floor(h * OPTIONS_SHOWN / size));
            Ui.quad(barX, pos.getY(), BAR_W, h, Ui.dark(), alpha);
            Ui.quad(barX, pos.getY() + h - thumb - (float) Math.floor((h - thumb) * top / most), BAR_W, thumb, Ui.base(), alpha);
        }) {
            @Override
            public void processInput(List<InputEventAPI> events) {
                if (pos == null) return;
                for (InputEventAPI event : events) {
                    if (event.isConsumed() || !event.isMouseScrollEvent()) continue;
                    float ex = event.getX(), ey = event.getY();
                    boolean inside = ex >= pos.getX() && ex <= pos.getX() + pos.getWidth() && ey >= pos.getY() && ey <= pos.getY() + pos.getHeight();
                    if (!inside) continue;
                    // a consumed event throws on getEventValue
                    int step = event.getEventValue() > 0 ? -1 : 1;
                    event.consume();
                    optionTop = Math.max(0, Math.min(most, optionTop + step));
                    editor.redraw();
                }
            }
        })).inTL(x, y));
    }

    // the game's quest (!), which fills its whole sprite
    private static CustomPanelAPI questMark(CustomPanelAPI parent, float x, float y) {
        SpriteAPI sprite = Global.getSettings().getSprite("intel", "important");
        return Ui.painted(parent, x, y, MARK, MARK, (pos, alpha) -> {
            sprite.setSize(MARK, MARK);
            sprite.setAlphaMult(alpha);
            sprite.setNormalBlend();
            sprite.render(Math.round(pos.getX()), Math.round(pos.getY()));
        });
    }

    // the status line for the selected row: why it can't be edited, or the problem of what is typed
    void status() {
        if (picked == null) editor.status("", Ui.gray());
        else if (picked.file() == null) editor.status("Not found in a rules file of the game or an enabled mod", Ui.gray());
        else if (picked.locked()) editor.status(picked.file().modName() + " is locked in the Mods tab.", Ui.gray());
        else if (problem != null) editor.status(problem, Ui.neg());
        else if (warning != null) editor.status(warning, Misc.getHighlightColor());
        else editor.status("", Ui.gray());
    }
}
