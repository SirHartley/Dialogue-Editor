package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;
import dialogueeditor.tracking.RulesReloadPatch;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// PR 16 Advanced view: place, row list, form, checks before Apply, Apply and Save with a load, new rows, locks, cost, 360 px
public final class AdvancedChecks {

    private static final String RULES = "data/campaign/rules.csv";
    private static final String SECOND = "data/campaign/de_second.csv";

    private static byte[] rulesBytes;
    private static byte[] secondBytes;
    private static float[] lean;
    private static String brokenFrom;

    private AdvancedChecks() {
    }

    // the Java dialog of the "no rule fired" check
    private static final class JavaPlugin implements InteractionDialogPlugin {

        private InteractionDialogAPI dialog;

        public void init(InteractionDialogAPI dialog) {
            this.dialog = dialog;
            dialog.getTextPanel().addPara("Java dialog text.");
            dialog.getOptionPanel().addOption("Leave", "leave");
        }

        public void optionSelected(String text, Object data) {
            dialog.dismiss();
        }

        public void optionMousedOver(String text, Object data) {
        }

        public void advance(float amount) {
        }

        public void backFromEngagement(EngagementResultAPI result) {
        }

        public Object getContext() {
            return null;
        }

        public Map<String, MemoryAPI> getMemoryMap() {
            return null;
        }
    }

    static Object adv() {
        return De.get(De.panel(), "advancedView", De.editorClass("AdvancedView"));
    }

    private static Class<?> rowClass() {
        return De.editorClass("AdvancedView$Row");
    }

    static void advanced(boolean on) {
        De.call(De.panel(), "view", MethodType.methodType(void.class, boolean.class, boolean.class), false, on);
    }

    private static boolean isAdvanced() {
        return (Boolean) De.get(De.panel(), "advanced", boolean.class);
    }

    static List<?> rows() {
        return (List<?>) De.get(adv(), "rows", List.class);
    }

    private static Object picked() {
        return De.get(adv(), "picked", rowClass());
    }

    private static String cell(Object row, String column) {
        return row == null ? null : (String) De.call(row, "cell", MethodType.methodType(String.class, String.class), column);
    }

    private static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Object row : rows()) out.add(cell(row, "id").trim() + (De.get(row, "added", PendingEdits.Added.class) != null ? "(new)" : ""));
        return out;
    }

    private static Object row(String id) {
        for (Object row : rows()) {
            if (cell(row, "id").trim().equals(id)) return row;
        }
        return null;
    }

    static boolean pick(String id) {
        Object row = row(id);
        if (row == null) return false;
        pickRow(row);
        return true;
    }

    private static void pickRow(Object row) {
        De.call(adv(), "select", MethodType.methodType(void.class, rowClass()), row);
        De.call(adv(), "status", MethodType.methodType(void.class));
        Tools.rebuild();
    }

    static MultilineTextField field(String column) {
        return (MultilineTextField) ((Map<?, ?>) De.get(adv(), "fields", Map.class)).get(column);
    }

    private static List<?> options() {
        return (List<?>) De.get(adv(), "options", List.class);
    }

    // only three option lines are placed; a line below them gets a position once the list is moved to it
    static void showOption(int i) {
        De.set(adv(), "optionTop", int.class, Math.max(0, i - 2));
        Tools.rebuild();
    }

    static MultilineTextField option(int i, String part) {
        return (MultilineTextField) De.call(options().get(i), part, MethodType.methodType(MultilineTextField.class));
    }

    static String problem() {
        return (String) De.get(adv(), "problem", String.class);
    }

    private static void apply() {
        De.call(adv(), "apply", MethodType.methodType(void.class));
        Tools.rebuild();
    }

    private static void advCall(String method) {
        De.call(adv(), method, MethodType.methodType(void.class));
        Tools.rebuild();
    }

    private static String where(Object row) {
        try {
            Class<?> view = De.editorClass("AdvancedView");
            return (String) MethodHandles.privateLookupIn(view, MethodHandles.lookup()).findStatic(view, "where", MethodType.methodType(String.class, rowClass())).invoke(row);
        } catch (Throwable t) {
            return "where failed: " + t;
        }
    }

    private static TooltipMakerAPI list() {
        return (TooltipMakerAPI) De.get(adv(), "list", TooltipMakerAPI.class);
    }

    private static float fieldWidth(String column) {
        PositionAPI p = (PositionAPI) De.get(field(column), "position", PositionAPI.class);
        return p == null ? -1f : p.getWidth();
    }

    private static boolean clear(String button) {
        ButtonAPI b = exact(button);
        PositionAPI t = (PositionAPI) De.get(field("trigger"), "position", PositionAPI.class);
        if (b == null || t == null) return false;
        PositionAPI p = b.getPosition();
        return p.getX() >= t.getX() + t.getWidth() + 1f || p.getX() + p.getWidth() <= t.getX() - 1f;
    }

    private static void inSight(Ctx c, int index, String what) {
        TooltipMakerAPI l = list();
        if (l == null || l.getExternalScroller() == null || index < 0) {
            c.note(what + ": no list or row");
            return;
        }
        float offset = l.getExternalScroller().getYOffset();
        float window = l.getExternalScroller().getPosition().getHeight();
        float top = index * 26f;
        c.note(what + ": row " + index + " at " + top + ", offset " + offset + ", window " + window);
        c.expect(top >= offset - 1f && top + 22f <= offset + window + 1f, what + " is scrolled into sight");
    }

    private static PositionAPI textPos() {
        return ((UIComponentAPI) De.dialog().getTextPanel()).getPosition();
    }

    private static float[] rootBox() {
        PositionAPI p = De.root().getPosition();
        return new float[]{p.getX(), p.getY() + p.getHeight(), p.getWidth(), p.getX() + p.getWidth()};
    }

    private static String box(float[] b) {
        return "x " + b[0] + ", top " + b[1] + ", w " + b[2] + ", right " + b[3];
    }

    private static RuleFiles.RuleFile file(String name) {
        String path = Global.getSettings().getModManager().getModSpec(De.CHECK_MOD).getPath();
        for (RuleFiles.RuleFile f : RuleFiles.files()) {
            boolean mine = f.path().toAbsolutePath().normalize().startsWith(java.nio.file.Paths.get(path).toAbsolutePath().normalize());
            if (mine && f.path().getFileName().toString().equals(name)) return f;
        }
        return null;
    }

    private static String read(String name) {
        try {
            return new String(RuleFiles.read(file(name).path()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("can't read " + name, e);
        }
    }

    private static void write(String name, byte[] bytes) {
        try {
            RuleFiles.write(file(name), bytes);
        } catch (Exception e) {
            throw new IllegalStateException("can't write " + name, e);
        }
    }

    private static RulesCsv csv(String name) {
        return RulesCsv.parse(read(name).getBytes(StandardCharsets.UTF_8));
    }

    private static String fileCell(String name, String row, String column) {
        String v = De.cell(csv(name), row, column);
        return v == null ? null : v.replace("\r", "");
    }

    private static List<String> fileIds(String name) {
        List<String> out = new ArrayList<>();
        RulesCsv csv = csv(name);
        int id = csv.column("id");
        for (RulesCsv.Row r : csv.rows()) {
            String v = r.comment() ? "" : r.value(id);
            if (v != null && v.startsWith("de_")) out.add(v);
        }
        return out;
    }

    private static double timed(Runnable r) {
        long start = System.nanoTime();
        r.run();
        return (System.nanoTime() - start) / 1e6;
    }

    private static void key(MultilineTextField f, FakeEvent e) {
        List<InputEventAPI> events = new ArrayList<>();
        events.add(e);
        f.processInput(events);
    }

    private static String focusedColumn() {
        for (var e : ((Map<?, ?>) De.get(adv(), "fields", Map.class)).entrySet()) {
            if (((MultilineTextField) e.getValue()).isFocused()) return (String) e.getKey();
        }
        for (int i = 0; i < options().size(); i++) {
            for (String part : new String[]{"order", "id", "label"}) {
                if (option(i, part).isFocused()) return "option " + i + " " + part;
            }
        }
        return null;
    }

    // types into a field of the form, reads the red status and that Apply stages nothing
    private static void refused(Ctx c, String what, Runnable typing, String want) {
        pick("de_adv");
        typing.run();
        String p = problem();
        int before = PendingEdits.size();
        apply();
        c.note("check " + what + ": " + p);
        c.expect(p != null && (want == null || p.contains(want)), what + " is refused" + (want == null ? "" : " with \"" + want + "\""));
        c.eq(PendingEdits.size(), before, what + ": Apply stages nothing");
    }

    private static void passes(Ctx c, String what, Runnable typing) {
        pick("de_adv");
        typing.run();
        c.note("check " + what + ": " + problem());
        c.eq(problem(), null, what + " passes the checks");
    }

    private static ButtonAPI exact(String text) {
        for (ButtonAPI b : De.buttons(De.root())) {
            if (text.equals(b.getText())) return b;
        }
        return null;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            rulesBytes = read("rules.csv").getBytes(StandardCharsets.UTF_8);
            secondBytes = read("de_second.csv").getBytes(StandardCharsets.UTF_8);
            c.note("fixture line ends: " + (read("rules.csv").contains("\r\n") ? "CRLF" : "LF"));
            Global.getSector().getMemoryWithoutUpdate().set("$de_adv_ok", true);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });

        // 1. toggle and place
        steps.add(c -> {
            lean = rootBox();
            c.note("open Advanced at the fixture opening: " + String.format("%.1f", timed(() -> advanced(true))) + " ms");
            advanced(false);
            c.note("Edit view again: " + De.get(De.panel(), "advanced", boolean.class));
            PositionAPI t = textPos();
            c.note("lean " + box(lean) + "; text panel x " + t.getX() + ", top " + (t.getY() + t.getHeight()) + ", w " + t.getWidth() + "; leanW " + De.get(De.panel(), "leanW", float.class));
            c.note("lean bottom row text: " + Tools.text().replace('\n', '|'));
            advanced(true);
            c.frames(3);
        });
        steps.add(c -> {
            float[] b = rootBox();
            PositionAPI t = textPos();
            float leanW = (Float) De.get(De.panel(), "leanW", float.class);
            c.note("advanced " + box(b));
            c.expect(Math.abs(b[0] - t.getX()) <= 1f, "Advanced starts at the text panel's left edge (" + b[0] + " vs " + t.getX() + ")");
            c.expect(Math.abs(b[2] - (t.getWidth() + 10f + leanW)) <= 1f, "Advanced is text width + 10 + lean width wide (" + b[2] + ")");
            c.expect(Math.abs(b[3] - lean[3]) <= 1f, "the right edge stays (" + b[3] + " vs " + lean[3] + ")");
            c.expect(Math.abs(b[1] - lean[1]) <= 1f, "the top stays (" + b[1] + " vs " + lean[1] + ")");
            String all = Tools.text();
            c.expect(all.contains("Dialogue editor  Advanced"), "title reads Dialogue editor  Advanced");
            c.note("advanced at the opening: rows " + ids() + "; text " + all.replace('\n', '|'));
            c.expect(De.onTop(), "the wide editor is on top of the dialog");
            c.shot("adv-opening");
        });
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(isAdvanced(), "a step change keeps the Advanced view");
            float[] b = rootBox();
            c.expect(Math.abs(b[3] - lean[3]) <= 1f && Math.abs(b[1] - lean[1]) <= 1f, "a step change keeps the place (" + box(b) + ")");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after close and Ctrl+E: advanced " + isAdvanced() + ", " + box(rootBox()));
            c.expect(isAdvanced(), "closed in Advanced, Ctrl+E opens in Advanced");
            if (!isAdvanced()) advanced(true);
            c.expect(isAdvanced(), "Advanced is on");
            float[] b = rootBox();
            c.expect(Math.abs(b[3] - lean[3]) <= 1f && Math.abs(b[0] - textPos().getX()) <= 1f, "reopened in Advanced at the same place (" + box(b) + ")");
            advanced(false);
            float[] l = rootBox();
            c.expect(Math.abs(l[2] - lean[2]) <= 1f && Math.abs(l[0] - lean[0]) <= 1f, "Edit goes back to the lean width and place (" + box(l) + ")");
            De.view(true);
            float[] tl = rootBox();
            c.expect(Math.abs(tl[2] - lean[2]) <= 1f && Math.abs(tl[0] - lean[0]) <= 1f, "Tools is lean too (" + box(tl) + ")");
            advanced(true);
            c.frames(3);
        });

        // 2. row list and 3. form
        steps.add(c -> {
            c.note("rows at de_adv: " + ids());
            c.expect(row("de_adv") != null, "the step's row de_adv is listed");
            String all = Tools.text();
            c.expect(all.contains("Rows of this step"), "the list head reads Rows of this step");
            c.expect(pick("de_adv"), "de_adv can be picked");
            String tip = where(picked());
            c.note("de_adv tooltip: " + tip);
            c.expect(tip.startsWith("DialogOptionSelected") && tip.contains("line "), "row tooltip is trigger · mod · file · line");
            boolean same = true;
            StringBuilder diff = new StringBuilder();
            for (String column : new String[]{"id", "trigger", "conditions", "script", "text"}) {
                String inFile = fileCell("rules.csv", "de_adv", column);
                String shown = field(column).getText().replace("\r", "");
                if (!shown.equals(inFile)) {
                    same = false;
                    diff.append(column).append(": ").append(shown.replace('\n', '|')).append(" vs ").append(inFile == null ? null : inFile.replace('\n', '|')).append("; ");
                }
            }
            c.expect(same, "the fields show the row's cells as in the file " + diff);
            c.expect(field("conditions").getText().contains("\n"), "multi line conditions stay multi line");
            c.expect(field("text").getText().replace("\r", "").contains("\nOR\n"), "text variants show with their OR lines");
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < options().size(); i++) lines.add(option(i, "order").getText() + ":" + option(i, "id").getText() + ":" + option(i, "label").getText());
            c.note("option lines: " + lines);
            c.eq(options().size(), 4, "3 options plus one empty line");
            String form = Tools.text();
            c.note("form text: " + form.replace('\n', '|'));
            c.expect(form.contains("score "), "the conditions label shows a score");
            c.expect(form.contains("2 variants"), "the text label shows 2 variants");
            c.expect(exact("Add row") != null, "the unanswered option offers Add row");
            c.expect(exact("Apply") != null, "Apply sits on the top row");
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-form"));
        steps.add(c -> {
            De.call(field("id"), "focus", MethodType.methodType(void.class));
            List<String> order = new ArrayList<>();
            order.add(focusedColumn());
            for (int i = 0; i < 6; i++) {
                MultilineTextField now = null;
                for (var e : ((Map<?, ?>) De.get(adv(), "fields", Map.class)).values()) if (((MultilineTextField) e).isFocused()) now = (MultilineTextField) e;
                if (now == null) for (int j = 0; j < options().size() && now == null; j++) for (String part : new String[]{"order", "id", "label"}) if (option(j, part).isFocused()) now = option(j, part);
                if (now == null) break;
                key(now, FakeEvent.key(15, '\t', false));
                order.add(focusedColumn());
            }
            c.note("tab order: " + order);
            c.expect(order.size() > 5 && "trigger".equals(order.get(1)) && "conditions".equals(order.get(2)) && "script".equals(order.get(3)) && "text".equals(order.get(4)),
                    "Tab goes id, trigger, conditions, script, text");
            MultilineTextField text = field("text");
            De.call(text, "focus", MethodType.methodType(void.class));
            key(text, FakeEvent.shiftKey(15, '\t'));
            c.eq(focusedColumn(), "script", "Shift+Tab goes back to script");
            MultilineTextField script = field("script");
            Tools.type(script, "$");
            key(script, FakeEvent.key(57, ' ', true));
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-tokens"));

        // 4. checks before Apply
        steps.add(c -> {
            refused(c, "empty id", () -> Tools.type(field("id"), ""), "A row needs an id.");
            refused(c, "empty trigger", () -> Tools.type(field("trigger"), ""), "A row needs a trigger.");
            refused(c, "id with #", () -> Tools.type(field("id"), "#de_adv"), "#");
            refused(c, "= in conditions", () -> Tools.type(field("conditions"), "$option == de_adv\n$de_x = 1"), "= sets a value, use == to compare.");
            refused(c, "== in script", () -> Tools.type(field("script"), "$de_x == 1"), "== compares, use = to set a value.");
            refused(c, "lone = line", () -> Tools.type(field("conditions"), "$option == de_adv\n="), null);
            refused(c, "$ option id", () -> Tools.type(option(0, "id"), "$de_adv_x"), null);
            refused(c, "unknown command in script", () -> Tools.type(field("script"), "NotACommand"), "Script line 1: NotACommand is not a command.");
            refused(c, "unknown command in conditions", () -> Tools.type(field("conditions"), "$option == de_adv\nNotACommandEither"), "is not a command");
            passes(c, "the mod's own command", () -> Tools.type(field("script"), "DECheckCmd"));
            passes(c, "a vanilla command", () -> Tools.type(field("script"), "AddText \"x\""));
            refused(c, "option without id", () -> {
                int last = options().size() - 1;
                showOption(last);
                Tools.type(option(last, "label"), "Label only");
            }, "needs an id");
            refused(c, "option id with a colon", () -> Tools.type(option(0, "id"), "de:x"), "colon");
            refused(c, "order that is no number", () -> Tools.type(option(0, "order"), "x"), "number");
            refused(c, "id another row has", () -> Tools.type(field("id"), "de_b"), "is already in");
            pick("de_adv");
            c.note("status after the checks: " + De.status());
        });
        steps.add(c -> {
            refused(c, "= in conditions (shot)", () -> Tools.type(field("conditions"), "$option == de_adv\n$de_x = 1"), null);
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-refused"));

        // 5. a text only edit in the lean view loads nothing
        steps.add(c -> {
            pick("de_adv");
            advanced(false);
            int text = De.find("Advanced text");
            c.expect(text >= 0, "the lean view lists the de_adv text");
            if (text >= 0) {
                De.select(text);
                De.applyText("Advanced text one lean.");
            }
            double ms = timed(De::save);
            c.note("lean text save: " + String.format("%.1f", ms) + " ms, " + De.status());
            c.expect(De.status().startsWith("Saved") && !De.status().contains("loaded"), "a text only save loads nothing");
            c.expect(ms < 1000.0, "a text only save takes no load time (" + String.format("%.1f", ms) + " ms)");
            advanced(true);
        });

        // 5. Apply with Ctrl+Enter, Save with a load, Back runs the step with it
        steps.add(c -> {
            pick("de_adv");
            Tools.type(field("script"), "$de_adv_ran = true\n$de_adv_ran2 = true");
            Tools.type(option(0, "label"), "Answered option edited");
            int last = options().size() - 1;
            showOption(last);
            Tools.type(option(last, "id"), "de_adv_more");
            Tools.type(option(last, "label"), "More option");
            c.note("lines after typing in the last: " + options().size());
            c.expect(options().size() == 5, "typing in the last option line adds an empty one");
            // ctrl+enter reaches the field with the focus, the last one typed in
            key(option(options().size() - 2, "label"), FakeEvent.key(28, '\n', true));
            c.frames(3);
        });
        steps.add(c -> {
            c.note("after ctrl+enter: " + De.status() + "; pending " + PendingEdits.size());
            c.expect(De.status().startsWith("Applied") && De.status().contains("load with Save"), "Ctrl+Enter applies with the load wording");
            c.expect(cell(picked(), "id").trim().equals("de_adv"), "the selection stays over Apply");
            c.expect(!Boolean.TRUE.equals(De.local().get("$de_adv_ran2")), "the script change does not run before Save");
            double ms = timed(De::save);
            c.note("advanced save with a load of " + RULES + ": " + String.format("%.1f", ms) + " ms; " + De.status());
            c.expect(De.status().startsWith("Saved 1 row and loaded it."), "status: Saved 1 row and loaded it");
            String script = fileCell("rules.csv", "de_adv", "script");
            String options = fileCell("rules.csv", "de_adv", "options");
            String notes = fileCell("rules.csv", "de_adv", "notes");
            c.note("saved cells: script " + script.replace('\n', '|') + "; options " + options.replace('\n', '|') + "; notes " + notes);
            c.expect(script.contains("$de_adv_ran2 = true"), "the file has the new script");
            c.expect(options.contains("#kept comment") && options.contains("de_adv_more:More option") && options.contains("Answered option edited"), "options keep the # line and get the new line");
            String[] optionLines = options.split("\n");
            c.expect(optionLines.length > 1 && optionLines[1].equals("#kept comment"), "the # line stays behind the option line it stood behind");
            c.expect(notes.contains("edited ingame - for review"), "the notes cell has the review note");
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-saved"));
        steps.add(c -> {
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(Boolean.TRUE.equals(De.local().get("$de_adv_ran2")) || "true".equals(String.valueOf(De.local().get("$de_adv_ran2"))), "the saved script runs after Back");
            c.expect(De.dialog().getOptionPanel().hasOption("de_adv_more"), "the new option shows");
            boolean label = false;
            for (ButtonAPI b : De.buttons(De.dialog())) label |= b.getText() != null && b.getText().contains("Answered option edited");
            c.expect(label, "the changed label shows on the option button");
        });

        // 6. new rows
        steps.add(c -> {
            pick("de_adv");
            advCall("newRow");
            c.note("new row: " + De.status() + "; rows " + ids());
            c.expect(ids().contains("(new)"), "the new row is listed as new without an id");
            c.expect(Tools.text().contains("no id yet"), "the list says no id yet");
            c.expect(exact("Remove") != null, "Remove shows on a row not saved");
            Tools.type(field("id"), "de_adv_new1");
            Tools.type(field("trigger"), "DETestNever");
            Tools.type(field("text"), "New one.");
            apply();
            c.note("apply new row 1: " + De.status());
            pick("de_adv");
            c.expect(exact("Remove") == null, "no Remove on a saved row");
            advCall("newRow");
            Tools.type(field("id"), "de_adv_new1");
            Tools.type(field("trigger"), "DETestNever");
            String p = problem();
            c.note("same id as another new row: " + p);
            c.expect(p != null && p.contains("already a new row"), "an id another new row has is refused");
            Tools.type(field("id"), "de_adv_new2");
            apply();
            pick("de_adv");
            advCall("duplicate");
            c.note("duplicate: " + De.status() + "; rows " + ids());
            c.expect(row("de_adv2") != null, "Duplicate gives a free id");
            c.eq(field("script").getText().replace("\r", ""), fileCell("rules.csv", "de_adv", "script"), "Duplicate copies the cells");
            int before = rows().size();
            advCall("remove");
            c.eq(rows().size(), before - 1, "Remove drops the new row");
            pick("de_adv");
            De.call(adv(), "answer", MethodType.methodType(void.class, String.class), "de_adv_lone");
            Tools.rebuild();
            c.note("answer: " + De.status() + "; rows " + ids());
            c.eq(field("trigger").getText(), "DialogOptionSelected", "the answer row's trigger");
            c.eq(field("conditions").getText(), "$option == de_adv_lone", "the answer row's conditions");
            Tools.type(field("text"), "Lone answered.");
            apply();
            c.note("rows before save: " + ids());
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-new"));
        steps.add(c -> {
            double ms = timed(De::save);
            c.note("new rows save: " + String.format("%.1f", ms) + " ms; " + De.status());
            c.expect(De.status().startsWith("Saved") && De.status().contains("loaded"), "new rows save and load");
            List<String> order = fileIds("rules.csv");
            c.note("file order: " + order);
            int at = order.indexOf("de_adv");
            c.expect(at >= 0 && order.subList(at, order.size()).equals(List.of("de_adv", "de_adv_new1", "de_adv_new2", "de_adv_lone")),
                    "new rows sit behind de_adv (multi line, last row) in order");
            String notes = fileCell("rules.csv", "de_adv_new1", "notes");
            c.note("new row notes: " + notes);
            c.expect(notes != null && notes.contains("new row"), "review note says new row");
            String raw = read("rules.csv");
            c.expect(!raw.contains("\r\n") || !raw.replace("\r\n", "").contains("\n"), "the file keeps one kind of line end");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Lone option", "de_adv_lone");
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after the lone option: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains("Lone answered."), "after the load the option answers");
            De.back();
            c.frames(5);
        });

        // a changed condition picks the other row; a mod file path loads on its own
        steps.add(c -> {
            c.expect(pick("de_adv") || isAdvanced(), "de_adv listed again");
            pick("de_adv");
            Tools.type(field("conditions"), "$option == de_adv\n$global.de_adv_missing");
            apply();
            double ms = timed(De::save);
            c.note("condition save: " + String.format("%.1f", ms) + " ms; " + De.status());
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after the condition change: " + De.shownText().replace('\n', '|') + "; rows " + ids());
            c.expect(De.shownText().contains("Advanced alt text."), "the changed condition picks the other row");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Second path", "de_second");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(pick("de_second"), "de_second is listed");
            Tools.type(field("script"), "$de_second_ran = true");
            apply();
            double ms = timed(De::save);
            c.note("advanced save with a load of " + SECOND + ": " + String.format("%.1f", ms) + " ms; " + De.status());
            c.expect(De.status().contains("loaded"), "a mod's own path loads with Save");
            De.back();
            c.frames(5);
        });

        // a broken row the save does not touch
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            String now = read("rules.csv");
            brokenFrom = now;
            String broken = now.replace("de_adv_last,DETestNever,,,", "de_adv_last,DETestNever,,$de_x == 1,");
            c.expect(!broken.equals(now), "the fixture row can be broken by hand");
            write("rules.csv", broken.getBytes(StandardCharsets.UTF_8));
            c.expect(pick("de_adv_alt"), "de_adv_alt is listed");
            Tools.type(field("text"), "Advanced alt text changed.");
            Tools.type(option(0, "label"), "Leave now");
            apply();
            double ms = timed(De::save);
            c.note("save beside a broken row: " + String.format("%.1f", ms) + " ms; " + De.status());
            c.expect(De.status().startsWith("Not loaded: ") && De.status().contains("Fix the row and save again"), "a broken row stops the load, status starts with the problem");
            c.eq(fileCell("rules.csv", "de_adv_alt", "text"), "Advanced alt text changed.", "the edit is saved");
            String altOptions = fileCell("rules.csv", "de_adv_alt", "options");
            c.note("de_adv_alt options after save: " + altOptions.replace('\n', '|'));
            c.expect(altOptions.startsWith("#top line\n") && altOptions.contains("Leave now"), "a # line at the top of the cell stays on top");
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-not-loaded"));
        steps.add(c -> {
            write("rules.csv", read("rules.csv").replace("de_adv_last,DETestNever,,$de_x == 1,", "de_adv_last,DETestNever,,,").getBytes(StandardCharsets.UTF_8));
            c.expect(pick("de_adv_alt"), "de_adv_alt is listed");
            Tools.type(field("id"), "de_adv_alt2");
            apply();
            double ms = timed(De::save);
            c.note("rename save: " + String.format("%.1f", ms) + " ms; " + De.status() + "; rows " + ids());
            c.expect(row("de_adv_alt2") != null, "a renamed row stays listed");
            // lean edits after a load in the same conversation
            advanced(false);
            int text = De.find("Advanced alt text");
            c.expect(text >= 0, "the lean view lists the renamed row's text");
            if (text >= 0) {
                De.select(text);
                c.note("renamed row's lean entry: " + De.state(text) + "; Apply button " + (exact("Apply") != null));
                ButtonAPI apply = exact("Apply");
                c.expect(apply == null || !apply.isEnabled(), "no live Apply on a lean entry whose row got another id");
                c.expect(De.state(text).contains("another id") || De.status().contains("another id"), "the entry says the row got another id");
                int before = PendingEdits.size();
                De.applyText("Lean after load.");
                c.note("apply called anyway: " + De.status());
                c.expect(!De.status().contains("Error"), "apply on it refuses with its reason, no error");
                c.eq(PendingEdits.size(), before, "nothing staged for it");
            }
            PendingEdits.clear();
            advanced(true);
        });

        // 7. locks
        steps.add(c -> {
            De.lock(De.CHECK_MOD, true);
            De.refresh();
            Object first = rows().isEmpty() ? null : rows().get(0);
            if (first != null) pickRow(first);
            boolean locked = first != null && (Boolean) De.get(field("id"), "locked", boolean.class);
            c.note("locked rows " + ids() + "; status " + De.status());
            c.expect(locked, "fields of a locked mod are read only");
            c.expect(exact("Copy to my mod") != null && exact("Apply") == null, "Copy to my mod in place of Apply");
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-locked"));
        steps.add(c -> {
            advCall("newRow");
            c.note("new row with the mod locked and no target: tools " + De.get(De.panel(), "tools", boolean.class) + ", tab " + De.get(De.panel(), "tab", int.class) + ", " + De.status());
            c.expect(De.status().contains("Mark the mod copies go to first"), "no target: the Mods tab asks for one");
            De.lock(De.CHECK_MOD, false);
            De.refresh();
            advanced(true);
        });

        // 2. a step no rule fired (Java dialog)
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(new JavaPlugin(), De.fixtureTarget()), "Java dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            try {
                EditorPanel.toggle(De.dialog());
            } catch (RuntimeException e) {
                c.note("java dialog: Ctrl+E threw " + e);
            }
            c.frames(5);
        });
        steps.add(c -> {
            if (De.panel() != null) {
                advanced(true);
                c.note("java dialog: rows " + ids() + "; " + Tools.text().replace('\n', '|'));
                c.expect(Tools.text().contains("No rule fired in this step."), "a Java step says No rule fired in this step.");
            } else {
                c.note("java dialog: the editor does not open");
            }
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-java"));
        steps.add(c -> {
            if (De.panel() != null) EditorPanel.toggle(De.dialog());
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });

        // restore the fixture files and the game's rules
        steps.add(c -> {
            write("rules.csv", rulesBytes);
            write("de_second.csv", secondBytes);
            double a = timed(() -> RulesReloadPatch.reload(RULES, null, null));
            double b = timed(() -> RulesReloadPatch.reload(SECOND, null, null));
            c.note("restore loads: " + RULES + " " + String.format("%.1f", a) + " ms, " + SECOND + " " + String.format("%.1f", b) + " ms");
            PendingEdits.clear();
            Global.getSector().getMemoryWithoutUpdate().unset("$de_adv_ok");
            De.resetLocks();
            c.expect(WarningChecks.market() != null && Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });

        // 1. warning, fleet and market pictures, 8. cost on vanilla rows
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("market: warning showing " + De.warningShowing() + ", opened in Advanced " + isAdvanced());
            c.expect(isAdvanced(), "the next dialog opens in Advanced too");
            advanced(false);
            double open = timed(() -> advanced(true));
            c.note("open Advanced at the market: " + String.format("%.1f", open) + " ms; rows " + ids());
            c.expect(De.onTop() || De.warningShowing(), "the wide editor is above the market picture");
            TooltipMakerAPI l = list();
            if (l != null && l.getExternalScroller() != null) {
                float window = l.getExternalScroller().getPosition().getHeight();
                c.note("market list: content " + l.getHeightSoFar() + ", window " + window + " (" + (int) ((window + 4f) / 26f) + " rows)");
                c.expect(window + 4f >= 7f * 26f - 1f, "7 rows fit the list");
            }
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-market"));
        steps.add(c -> {
            if (De.warningShowing()) c.key("ENTER");
        });
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.note("warning after Enter: " + De.warningShowing() + ", editor on top " + De.onTop());
            StringBuilder times = new StringBuilder();
            double worst = 0;
            for (Object row : new ArrayList<>(rows())) {
                double ms = timed(() -> pickRow(row));
                worst = Math.max(worst, ms);
                times.append(cell(row, "id").trim()).append(' ').append(String.format("%.1f", ms)).append("; ");
            }
            c.note("row switch at the market: " + times);
            c.expect(worst < 250.0, "switching rows stays under 250 ms (worst " + String.format("%.1f", worst) + ")");
            TooltipMakerAPI l = list();
            if (l != null && l.getExternalScroller() != null && l.getHeightSoFar() > l.getExternalScroller().getPosition().getHeight() + 26f) {
                l.getExternalScroller().setYOffset(26f);
                pickRow(rows().get(rows().size() - 1));
            }
            c.frames(3);
        });
        steps.add(c -> {
            TooltipMakerAPI l = list();
            if (l != null && l.getExternalScroller() != null && l.getHeightSoFar() > l.getExternalScroller().getPosition().getHeight() + 26f) {
                // since PR 18 a picked row is scrolled into sight, so the offset only moves as far as that needs
                float window = l.getExternalScroller().getPosition().getHeight();
                float top = (rows().size() - 1) * 26f;
                float want = Math.min(Math.max(top + 22f + 2f - window, 26f), Math.max(0f, l.getHeightSoFar() - window));
                c.expect(Math.abs(l.getExternalScroller().getYOffset() - want) <= 1f, "the row list moves only as far as the picked row needs (want " + want + ", got " + l.getExternalScroller().getYOffset() + ")");
            }
            Object vanilla = null;
            for (Object row : rows()) {
                RuleFiles.Source s = (RuleFiles.Source) De.get(row, "source", RuleFiles.Source.class);
                if (vanilla == null && s != null && s.file().vanilla()) vanilla = row;
            }
            c.expect(vanilla != null, "a vanilla row is listed at the market");
            if (vanilla != null) {
                pickRow(vanilla);
                String id = cell(vanilla, "id").trim();
                String typed = "";
                double worst = 0, sum = 0;
                for (char ch : "de_typed_id".toCharArray()) {
                    typed += ch;
                    String t = typed;
                    double ms = timed(() -> {
                        Tools.type(field("id"), t);
                        Tools.rebuild();
                    });
                    worst = Math.max(worst, ms);
                    sum += ms;
                }
                c.note("Id typing on vanilla row " + id + ": avg " + String.format("%.1f", sum / 11) + " ms, worst " + String.format("%.1f", worst) + " ms");
                c.expect(worst < 200.0, "a keystroke in the Id field of a vanilla row stays under 200 ms");
                pickRow(vanilla);
            }
            PendingEdits.clear();
        });

        // 360 px lean width: three toggles, then the narrow Advanced layout
        steps.add(c -> {
            advanced(false);
            PositionAPIHolder.narrow();
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> {
            ButtonAPI close = exact("Close");
            ButtonAPI save = De.button("Save");
            float right = De.root().getPosition().getX() + De.root().getPosition().getWidth();
            c.note("360 lean: overlaps " + De.overlaps() + "; Close " + (close == null ? null : De.where(close.getPosition())) + ", Save " + (save == null ? null : De.where(save.getPosition())));
            c.expect(close != null && save != null && save.getPosition().getX() + save.getPosition().getWidth() <= right + 0.5f, "Close and Save fit at 360 px");
            c.expect(De.overlaps().isEmpty(), "nothing overlaps at 360 px");
            List<String> cut = new ArrayList<>();
            for (String line : Tools.text().split("\n")) {
                String head = line.endsWith("...") ? line.substring(0, line.length() - 3) : null;
                for (String name : new String[]{"Edit", "Tools", "Advanced"}) if (head != null && name.startsWith(head)) cut.add(line);
            }
            c.eq(cut, List.of(), "the three toggles read whole at 360 px");
            c.shot("adv-toggles-360");
        });
        steps.add(c -> {
            advanced(true);
            PositionAPI t = textPos();
            PositionAPI root = De.root().getPosition();
            root.setSize(t.getWidth() + 10f + 360f, root.getHeight());
            Tools.rebuild();
            c.note("advanced at 360 lean: " + box(rootBox()) + "; overlaps " + De.overlaps() + "; trigger box w " + fieldWidth("trigger") + ", id box w " + fieldWidth("id"));
            pick(cell(rows().get(0), "id").trim());
            c.expect(clear("Apply"), "Apply does not touch the Trigger box at 870 px");
            c.expect(!Tools.text().contains("rules.csv · line"), "no file and line in the form at 870 px");
            De.lock(null, true);
            De.refresh();
            pick(cell(rows().get(0), "id").trim());
            c.note("870 locked vanilla: id box w " + fieldWidth("id") + ", trigger box w " + fieldWidth("trigger"));
            c.expect(clear("Copy to my mod"), "Copy to my mod does not touch the Trigger box at 870 px");
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-360-locked"));
        steps.add(c -> {
            De.lock(null, false);
            De.refresh();
            pick(cell(rows().get(0), "id").trim());
            c.frames(2);
        });
        steps.add(c -> {
            inSight(c, 0, "the first row");
            pick(cell(rows().get(rows().size() - 1), "id").trim());
            c.frames(2);
        });
        steps.add(c -> {
            inSight(c, rows().size() - 1, "the last row");
            advCall("newRow");
            c.frames(2);
        });
        steps.add(c -> {
            Object p = picked();
            inSight(c, rows().indexOf(p), "a new row below the fold");
            if (p != null && De.get(p, "added", PendingEdits.Added.class) != null) advCall("remove");
            PendingEdits.clear();
            pick(cell(rows().get(0), "id").trim());
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-360"));
        steps.add(c -> {
            PendingEdits.clear();
            advanced(false);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            De.quiet();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
