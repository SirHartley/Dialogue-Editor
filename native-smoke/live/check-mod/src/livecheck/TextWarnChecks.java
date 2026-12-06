package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.TextChecks;
import dialogueeditor.tracking.RulesReloadPatch;

import java.awt.Color;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

// PR 20: text checks in the Edit and Advanced views, the Save summary, the shorter load error
public final class TextWarnChecks {

    private static final String RULES = "data/campaign/rules.csv";
    private static final String SECOND = "data/campaign/de_second.csv";
    private static final String OPENING = "Fixture opening text.";
    private static final int KEY_BACK = 14;
    private static final int KEY_RETURN = 28;
    private static final int PAD = 20000;

    private static byte[] rulesBytes;
    private static byte[] secondBytes;
    private static float wide;
    private static CustomPanelAPI mock;

    private TextWarnChecks() {
    }

    private static MultilineTextField field() {
        return TokenChecks.field();
    }

    private static void send(MultilineTextField f, InputEventAPI event) {
        List<InputEventAPI> events = new ArrayList<>();
        events.add(event);
        f.processInput(events);
    }

    private static void type(MultilineTextField f, String s) {
        for (char ch : s.toCharArray()) send(f, FakeEvent.key(0, ch, false));
    }

    private static void enter(MultilineTextField f) {
        send(f, FakeEvent.key(KEY_RETURN, '\n', false));
    }

    private static String warning() {
        return (String) De.get(De.panel(), "fieldWarning", String.class);
    }

    private static Color color() {
        return (Color) De.get(De.panel(), "statusColor", Color.class);
    }

    private static String tone() {
        Color c = color();
        if (Misc.getHighlightColor().equals(c)) return "yellow";
        if (Misc.getPositiveHighlightColor().equals(c)) return "green";
        if (Misc.getNegativeHighlightColor().equals(c)) return "red";
        if (Misc.getGrayColor().equals(c)) return "gray";
        return String.valueOf(c);
    }

    private static String state() {
        return "status '" + De.status() + "' " + tone() + ", warning " + warning();
    }

    // the caret leaves the field, as a click elsewhere does
    private static void leave() {
        De.set(field(), "focused", boolean.class, false);
        De.call(De.panel(), "warnField", MethodType.methodType(void.class));
    }

    private static void clearStatus() {
        De.call(De.panel(), "status", MethodType.methodType(void.class, String.class, Color.class), "", Misc.getGrayColor());
        Tools.rebuild();
    }

    // the opening's text row, whatever was applied over it
    private static int opening() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text |") && rows.get(i).endsWith(" | null")) return i;
        }
        return -1;
    }

    private static String line(List<String> lines, String file) {
        for (String line : lines) {
            if (line.contains(file)) return line;
        }
        return "";
    }

    private static int option(String label) {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Option |") && rows.get(i).contains(label)) return i;
        }
        return -1;
    }

    private static String words(int length) {
        StringBuilder b = new StringBuilder();
        while (b.length() < length) b.append("Words go on. ");
        return b.substring(0, length).trim();
    }

    private static RuleFiles.RuleFile file(String name) {
        String path = Global.getSettings().getModManager().getModSpec(De.CHECK_MOD).getPath();
        for (RuleFiles.RuleFile f : RuleFiles.files()) {
            boolean mine = f.path().toAbsolutePath().normalize().startsWith(java.nio.file.Paths.get(path).toAbsolutePath().normalize());
            if (mine && f.path().getFileName().toString().equals(name)) return f;
        }
        return null;
    }

    private static byte[] read(String name) {
        try {
            return RuleFiles.read(file(name).path());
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

    private static String loadReason(String message) {
        try {
            return (String) MethodHandles.privateLookupIn(EditorPanel.class, MethodHandles.lookup())
                    .findStatic(EditorPanel.class, "loadReason", MethodType.methodType(String.class, String.class)).invoke(message);
        } catch (Throwable t) {
            return "loadReason failed: " + t;
        }
    }

    // the runner stops the game on any "Error loading" text in the log, notes included
    private static String quiet(String s) {
        return s == null ? null : s.replace("Error loading", "E rror loading");
    }

    private static String chain(Runnable r) {
        try {
            r.run();
            return null;
        } catch (Throwable t) {
            StringBuilder b = new StringBuilder();
            for (Throwable e = t; e != null; e = e.getCause() == e ? null : e.getCause()) b.append(" <- ").append(e.getClass().getName()).append(": ").append(e.getMessage());
            return b.substring(4);
        }
    }

    private static String summary() {
        return String.join(" | ", PendingEdits.summary());
    }

    // the Save tooltip as its creator builds it, placed above Save in the editor; the real one needs a mouse over the button
    private static void mockTooltip(Ctx c, String where) {
        dropMock();
        ButtonAPI save = De.button("Save");
        List<String> lines = PendingEdits.summary();
        CustomPanelAPI p = Global.getSettings().createCustom(360f, 400f, null);
        TooltipMakerAPI t = p.createUIElement(360f, 400f, false);
        t.addPara("Save writes", Misc.getHighlightColor(), 0f);
        for (String line : lines) t.addPara(line, 10f);
        p.addUIElement(t).inTL(0f, 0f);
        float h = t.getHeightSoFar();
        p.getPosition().setSize(360f, h);
        PositionAPI s = save.getPosition();
        PositionAPI r = De.root().getPosition();
        float x = Math.min(s.getX(), Global.getSettings().getScreenWidth() - 360f);
        float y = s.getY() + s.getHeight() + 5f;
        UIPanelAPI root = De.root();
        root.addComponent(p).inBL(x - r.getX(), y - r.getY());
        mock = p;
        c.note(where + ": tooltip mock 360 x " + h + " at x " + x + ", bottom " + y + "; screen " + Global.getSettings().getScreenWidth() + " x " + Global.getSettings().getScreenHeight());
        c.expect(y + h <= Global.getSettings().getScreenHeight(), where + ": the tooltip fits above Save on screen");
        c.expect(x >= 0f && x + 360f <= Global.getSettings().getScreenWidth(), where + ": the tooltip fits the screen width");
    }

    private static void dropMock() {
        if (mock != null && mock.getParent() != null) mock.getParent().removeComponent(mock);
        mock = null;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            rulesBytes = read("rules.csv");
            secondBytes = read("de_second.csv");
            Global.getSector().getMemoryWithoutUpdate().set("$de_adv_ok", true);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            // the editor reopens in Advanced when an earlier group closed it there
            AdvancedChecks.advanced(false);
            c.frames(5);
        });

        // 3. Edit view
        steps.add(c -> {
            wide = De.root().getPosition().getWidth();
            int i = opening();
            c.expect(i >= 0, "opening text is listed");
            De.select(i);
            clearStatus();
            Tools.type(field(), "Two  spaces here.");
            c.note("two spaces: " + state());
            c.eq(De.status(), "Two spaces after \"Two\".", "two spaces between words are named");
            c.eq(tone(), "yellow", "the two spaces line is yellow");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("text-spaces-600"));
        steps.add(c -> {
            Tools.type(field(), "Ends with spaces.   \nNext line.  ");
            c.note("trailing spaces: " + state());
            c.eq(warning(), null, "spaces at the end of a line are not named");
            c.eq(De.status(), "", "the status line is clear again");
            Tools.type(field(), "He said \"hi");
            type(field(), " there");
            c.note("open quote, caret on its line: " + state());
            c.eq(warning(), null, "an open quote is not named while the caret stays on its line");
            enter(field());
            c.note("after Enter: " + state() + ", text " + field().getText().replace('\n', '|'));
            c.eq(De.status(), "Odd number of quotes, one may not be closed.", "Enter after an open quote names it");
            Tools.type(field(), "He said \"hi");
            c.eq(warning(), null, "a new open quote with the caret behind it is not named");
            leave();
            c.note("open quote, caret left: " + state());
            c.eq(De.status(), "Odd number of quotes, one may not be closed.", "the caret leaving names the open quote");
            Tools.type(field(), "He said \"hi\" and left.");
            c.eq(warning(), null, "closed quotes are not named");
            Tools.type(field(), "One \"a\".\nOR\nTwo \"open.\n");
            c.note("variant 2 quote: " + state());
            c.eq(De.status(), "Variant 2: odd number of quotes, one may not be closed.", "an open quote in variant 2 is named with its variant");
            Tools.type(field(), "He said \"hi");
            enter(field());
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("text-quote-600"));
        steps.add(c -> {
            String longOne = words(584);
            Tools.type(field(), longOne);
            c.note("long paragraph: " + state());
            c.eq(De.status(), "Paragraph 1 has " + longOne.length() + " characters, over 500.", "a paragraph over 500 characters is named");
            String second = words(521);
            Tools.type(field(), "Short one.\n\n" + second);
            c.eq(De.status(), "Paragraph 2 has " + second.length() + " characters, over 500.", "the long paragraph is counted past empty lines");
            Tools.type(field(), words(500));
            c.eq(warning(), null, "500 characters are not named");
            Tools.type(field(), longOne);
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("text-long-600"));
        steps.add(c -> {
            Tools.type(field(), "Hi $deNotAToken  two");
            c.note("token and two spaces: " + state());
            c.expect(De.status().startsWith("$deNotAToken"), "an unknown token wins over the text warning");
            Tools.type(field(), "Hi  there.");
            c.eq(De.status(), "Two spaces after \"Hi\".", "the text warning follows once the token is gone");
            int pending = PendingEdits.size();
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            c.note("apply with a warning: " + state());
            c.eq(De.status(), "Applied, " + (pending + 1) + " unsaved. Two spaces after \"Hi\".", "Apply goes through and keeps the warning");
            c.eq(tone(), "yellow", "Apply with a warning is yellow");
            c.expect(De.shownText().contains("Hi  there."), "the applied text shows in the dialog");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("text-applied-600"));
        steps.add(c -> {
            Tools.type(field(), "Hi there.");
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            c.note("apply without a warning: " + state());
            c.expect(De.status().equals("Applied, " + PendingEdits.size() + " unsaved"), "Apply without a warning keeps the old line");
            c.eq(tone(), "green", "Apply without a warning is green");
            int o = option("Go to A");
            c.expect(o >= 0, "the Go to A option is listed");
            if (o >= 0) De.select(o);
            clearStatus();
            Tools.type(field(), "Go  to A");
            c.note("option two spaces: " + state());
            c.eq(De.status(), "Two spaces after \"Go\".", "an option label gets the spaces check");
            Tools.type(field(), "Go to \"A");
            leave();
            c.note("option open quote: " + state());
            c.eq(De.status(), "Odd number of quotes, one may not be closed.", "an option label gets the quote check");
            Tools.type(field(), "Go  to A");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("text-option-600"));
        steps.add(c -> {
            De.select(opening());
            clearStatus();
            Tools.type(field(), "Two  spaces here.");
            PositionAPIHolder.narrow();
            Tools.rebuild();
            c.note("360 px: " + state());
            c.frames(2);
        });
        steps.add(c -> c.shot("text-spaces-360"));
        steps.add(c -> {
            Tools.type(field(), words(584));
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("text-long-360"));
        steps.add(c -> {
            Tools.type(field(), "Hi  there.");
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            c.note("360 px apply: " + state());
            c.frames(2);
        });
        steps.add(c -> c.shot("text-applied-360"));

        // keystroke cost with a long text
        steps.add(c -> {
            PositionAPI r = De.root().getPosition();
            r.setSize(wide, r.getHeight());
            Tools.rebuild();
            StringBuilder b = new StringBuilder();
            while (b.length() < 2000) b.append(words(390)).append('\n');
            String text = b.substring(0, 2000);
            long start = System.nanoTime();
            for (int i = 0; i < 1000; i++) TextChecks.text(text, -1);
            c.note("TextChecks.text on 2000 characters: " + String.format("%.3f", (System.nanoTime() - start) / 1e6 / 1000) + " ms");
            Tools.type(field(), "Short text.");
            start = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                type(field(), "a");
                send(field(), FakeEvent.key(KEY_BACK, '\0', false));
            }
            double shortMs = (System.nanoTime() - start) / 1e6 / 40;
            Tools.type(field(), text);
            start = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                type(field(), "a");
                send(field(), FakeEvent.key(KEY_BACK, '\0', false));
            }
            double longMs = (System.nanoTime() - start) / 1e6 / 40;
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.set("$de_pad_" + i, "value " + i, 30f);
            start = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                type(field(), "a");
                send(field(), FakeEvent.key(KEY_BACK, '\0', false));
            }
            double padMs = (System.nanoTime() - start) / 1e6 / 40;
            for (int i = 0; i < PAD; i++) global.unset("$de_pad_" + i);
            c.note("keystroke: short text " + String.format("%.2f", shortMs) + " ms, 2000 characters " + String.format("%.2f", longMs) + " ms, 2000 characters at " + (global.getKeys().size() + PAD) + " global keys " + String.format("%.2f", padMs) + " ms");
            c.expect(longMs < 20.0, "a keystroke in 2000 characters stays under 20 ms (" + String.format("%.2f", longMs) + " ms)");
            c.expect(padMs < 50.0, "a keystroke in 2000 characters at 20k keys stays under 50 ms (" + String.format("%.2f", padMs) + " ms)");
        });

        // 2. save summary; Back runs the opening again, so its entry matches the rule once more
        steps.add(c -> {
            PendingEdits.clear();
            De.resetText("de_open", OPENING);
            De.click("Go to A", "de_a");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("rows after Back: " + De.rows());
            c.eq(PendingEdits.summary().size(), 0, "nothing pending, no summary lines");
            c.expect(De.button("Save") != null && "Save".equals(De.button("Save").getText()), "nothing pending, Save has no count");
            int i = opening();
            c.expect(i >= 0, "the opening text is listed");
            De.select(i);
            De.applyText("Fixture opening text. One.");
            c.note("one live text edit: " + summary());
            List<String> one = PendingEdits.summary();
            c.eq(one.size(), 1, "one file in the summary");
            c.expect(one.size() == 1 && one.get(0).endsWith("data/campaign/rules.csv, 1 row edited"), "a live text edit: rules.csv, 1 row edited, no load");
            De.select(opening());
            De.applyText("Fixture opening text. Two.");
            c.note("two edits on one row: " + summary() + ", pending " + PendingEdits.size());
            c.expect(summary().endsWith("data/campaign/rules.csv, 1 row edited"), "two edits on the same row count as 1 row edited");
            De.click("Second path", "de_second");
            c.frames(5);
        });
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            c.expect(AdvancedChecks.pick("de_second"), "de_second is listed");
            De.call(AdvancedChecks.adv(), "newRow", MethodType.methodType(void.class));
            Tools.rebuild();
            Tools.type(AdvancedChecks.field("id"), "de_tc_new");
            Tools.type(AdvancedChecks.field("trigger"), "DETestNever");
            Tools.type(AdvancedChecks.field("text"), "Summary row.");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            List<String> lines = PendingEdits.summary();
            c.note("with a new row in de_second: " + summary());
            c.eq(lines.size(), 2, "two files in the summary");
            c.expect(line(lines, "de_second.csv").endsWith("data/campaign/de_second.csv, 1 new row. Loads the file again"), "de_second: 1 new row, loads again");
            c.expect(AdvancedChecks.pick("de_second"), "de_second can be picked again");
            Tools.type(AdvancedChecks.field("script"), "$de_tc_ran = true");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            lines = PendingEdits.summary();
            c.note("with a script edit too: " + summary());
            c.expect(line(lines, "de_second.csv").endsWith("de_second.csv, 1 row edited, 1 new row. Loads the file again"), "de_second: 1 row edited, 1 new row, loads again");
            c.expect(line(lines, "rules.csv").endsWith("rules.csv, 1 row edited"), "the live rules.csv line still has no load");
            ButtonAPI save = De.button("Save");
            c.note("save button: " + (save == null ? null : save.getText()));
            c.expect(save != null && save.getText().equals("Save (" + PendingEdits.size() + ")"), "Save shows the count");
            AdvancedChecks.advanced(false);
            Tools.rebuild();
            mockTooltip(c, "600 px");
            c.frames(2);
        });
        steps.add(c -> c.shot("save-summary-600"));
        steps.add(c -> {
            dropMock();
            PositionAPIHolder.narrow();
            Tools.rebuild();
            mockTooltip(c, "360 px");
            c.frames(2);
        });
        steps.add(c -> c.shot("save-summary-360"));
        steps.add(c -> {
            dropMock();
            PositionAPI r = De.root().getPosition();
            r.setSize(wide, r.getHeight());
            De.lock(De.CHECK_MOD, true);
            List<String> lines = PendingEdits.summary();
            c.note("locked: " + summary());
            boolean all = !lines.isEmpty();
            for (String line : lines) all &= line.endsWith(". Locked in the Mods tab, not saved");
            c.expect(all, "a locked mod's lines say Locked in the Mods tab, not saved");
            De.lock(De.CHECK_MOD, false);
            Tools.rebuild();
            c.note("tooltips held after rebuild: " + ((List<?>) De.staticGet(De.editorClass("Ui"), "TOOLTIPS", List.class)).size());
        });

        // 4. Advanced view
        steps.add(c -> {
            PendingEdits.clear();
            De.resetText("de_open", OPENING);
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            c.expect(AdvancedChecks.pick("de_adv"), "de_adv can be picked");
            MultilineTextField text = AdvancedChecks.field("text");
            Tools.type(text, "Advanced  text one.\nOR\nAdvanced text two.");
            c.note("advanced two spaces: " + De.status() + " " + tone());
            c.eq(De.status(), "Two spaces after \"Advanced\".", "the Text cell gets the spaces check");
            c.eq(tone(), "yellow", "the Text cell warning is yellow");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-text-spaces"));
        steps.add(c -> {
            MultilineTextField text = AdvancedChecks.field("text");
            Tools.type(text, "Advanced text one.\nOR\nAdvanced \"two.");
            c.note("advanced variant 2 quote, caret on its line: " + De.status());
            c.eq(De.get(AdvancedChecks.adv(), "warning", String.class), null, "the open quote is not named while the caret is on its line");
            De.set(text, "focused", boolean.class, false);
            De.call(AdvancedChecks.adv(), "edited", MethodType.methodType(void.class));
            Tools.rebuild();
            c.note("advanced variant 2 quote, caret left: " + De.status());
            c.eq(De.status(), "Variant 2: odd number of quotes, one may not be closed.", "Advanced names the variant of the open quote");
            Tools.type(text, "Advanced text one.\nOR\n" + words(584));
            c.note("advanced long: " + De.status());
            c.eq(De.status(), "Paragraph 2 has 584 characters, over 500.", "Advanced names the long paragraph");
            Tools.type(AdvancedChecks.field("id"), "");
            c.note("advanced id empty with a warning: " + De.status() + " " + tone());
            c.eq(De.status(), "A row needs an id.", "a red problem wins over the warning");
            c.eq(tone(), "red", "the problem is red");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-text-red-wins"));
        steps.add(c -> {
            Tools.type(AdvancedChecks.field("id"), "de_adv");
            c.note("id back: " + De.status() + " " + tone());
            c.eq(tone(), "yellow", "the warning comes back once the problem is gone");
            Tools.type(AdvancedChecks.field("text"), "Advanced  text one.\nOR\nAdvanced text two.");
            int pending = PendingEdits.size();
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            c.note("advanced apply with a warning: " + De.status() + " " + tone());
            c.eq(De.status(), "Applied, " + (pending + 1) + " unsaved. Two spaces after \"Advanced\".", "Advanced Apply with a warning names it");
            c.eq(tone(), "yellow", "Advanced Apply with a warning is yellow");
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-text-applied"));
        steps.add(c -> {
            Tools.type(AdvancedChecks.field("text"), "Advanced text one.\nOR\nAdvanced text two.");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            c.note("advanced apply without a warning: " + De.status() + " " + tone());
            c.expect(De.status().endsWith("unsaved. Conditions, script and new rows load with Save."), "Advanced Apply without a warning keeps the old line");
            c.eq(tone(), "green", "Advanced Apply without a warning is green");
            Tools.type(AdvancedChecks.field("text"), "Advanced  text one.");
            c.eq(tone(), "yellow", "warning before the row switch");
            De.call(AdvancedChecks.adv(), "newRow", MethodType.methodType(void.class));
            Tools.rebuild();
            c.note("after picking a new row: '" + De.status() + "' " + tone() + ", warning " + De.get(AdvancedChecks.adv(), "warning", String.class));
            c.expect(!De.status().startsWith("Two spaces"), "picking another row clears the warning");
            De.call(AdvancedChecks.adv(), "remove", MethodType.methodType(void.class));
            Tools.rebuild();
            AdvancedChecks.pick("de_adv");
            c.note("back on de_adv: '" + De.status() + "' " + tone());
            c.expect(!De.status().startsWith("Two spaces"), "back on the row, the warning of the dropped typing is gone");
        });

        // 1. load errors
        steps.add(c -> {
            PendingEdits.clear();
            String missing = null;
            try {
                RulesReloadPatch.reload("data/campaign/de_gone.csv", null, null);
            } catch (RuntimeException e) {
                missing = e.getMessage();
            }
            c.note("missing path loader message: " + quiet(missing));
            String reason = loadReason(missing);
            String line = "Loading data/campaign/de_gone.csv failed: " + reason + " The game holds part of it until a later load or a restart.";
            c.eq(reason, "not found in the game or an enabled mod.", "the reason names no path");
            c.note("missing path status line (loadReason of the loader message): " + quiet(line) + " (" + line.length() + " chars)");
            c.expect(reason.contains("not found in the game or an enabled mod"), "the mod path list is replaced");
            c.expect(!reason.contains("mods/") && !reason.contains("mods\\") && !reason.contains("starsector-core"), "no install or mod path is left in the reason");
            De.call(De.panel(), "status", MethodType.methodType(void.class, String.class, Color.class), line, Misc.getNegativeHighlightColor());
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("load-missing-600"));
        steps.add(c -> {
            String good = new String(secondBytes, StandardCharsets.UTF_8);
            String nl = good.contains("\r\n") ? "\r\n" : "\n";
            write("de_second.csv", (good + (good.endsWith("\n") ? "" : nl) + "de_second,DialogOptionSelected,$option == de_second,,Duplicate second text.,," + nl).getBytes(StandardCharsets.UTF_8));
            String dry = chain(() -> RulesReloadPatch.reload(SECOND, null, null));
            boolean safe = dry != null && !dry.contains("Error loading");
            c.note("duplicate dry run: " + quiet(dry));
            c.expect(safe, "a duplicate key load error has no loader text the runner stops on");
            if (safe) {
                try {
                    @SuppressWarnings("unchecked")
                    List<PendingEdits.Written> written = (List<PendingEdits.Written>) MethodHandles.privateLookupIn(PendingEdits.class, MethodHandles.lookup())
                            .findStaticGetter(PendingEdits.class, "written", List.class).invoke();
                    written.clear();
                    written.add(new PendingEdits.Written(file("de_second.csv"), null));
                } catch (Throwable t) {
                    throw new IllegalStateException("can't stage the written file", t);
                }
                @SuppressWarnings("unchecked")
                List<String> report = (List<String>) De.call(De.panel(), "loadWritten", MethodType.methodType(List.class));
                c.note("loadWritten report: " + quiet(String.join(" | ", report)));
                c.expect(report.size() == 1 && report.get(0).startsWith("Loading " + SECOND + " failed: Duplicate key [de_second"), "a duplicate key load names the key");
                c.expect(report.size() == 1 && !report.get(0).contains("mods/") && !report.get(0).contains("mods\\"), "the duplicate key line holds no long path");
                if (!report.isEmpty()) De.call(De.panel(), "status", MethodType.methodType(void.class, String.class, Color.class), report.get(0), Misc.getNegativeHighlightColor());
            }
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("load-duplicate-600"));
        steps.add(c -> {
            AdvancedChecks.advanced(false);
            PositionAPIHolder.narrow();
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("load-duplicate-360"));

        // restore
        steps.add(c -> {
            write("rules.csv", rulesBytes);
            write("de_second.csv", secondBytes);
            c.eq(chain(() -> RulesReloadPatch.reload(RULES, null, null)), null, "rules.csv loads again");
            c.eq(chain(() -> RulesReloadPatch.reload(SECOND, null, null)), null, "de_second.csv loads again");
            PendingEdits.clear();
            De.resetText("de_open", OPENING);
            Global.getSector().getMemoryWithoutUpdate().unset("$de_adv_ok");
            if (De.panel() != null) {
                AdvancedChecks.advanced(false);
                EditorPanel.toggle(De.dialog());
            }
            if (De.dialog() != null) De.dialog().dismiss();
            De.resetLocks();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
