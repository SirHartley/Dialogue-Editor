package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.RulesReloadPatch;
import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

// PR 21: unsaved edits in saves/common over a restart (journal in one run, restore in the next), Reload file, live flag after a load
public final class JournalChecks {

    private static final String FILE = "dialogueeditor_pending.json";
    private static final String RULES = "data/campaign/rules.csv";
    private static final String SECOND = "data/campaign/de_second.csv";
    private static final String OPENING = "Fixture opening text.";
    private static final String CHECKS = "live_checks";

    private static byte[] rulesBytes;
    private static byte[] secondBytes;
    private static int offered;
    private static float wide;

    private JournalChecks() {
    }

    // files

    static RuleFiles.RuleFile file(String name) {
        String path = Global.getSettings().getModManager().getModSpec(De.CHECK_MOD).getPath();
        for (RuleFiles.RuleFile f : RuleFiles.files()) {
            boolean mine = f.path().toAbsolutePath().normalize().startsWith(java.nio.file.Paths.get(path).toAbsolutePath().normalize());
            if (mine && f.path().getFileName().toString().equals(name)) return f;
        }
        return null;
    }

    static byte[] read(String name) {
        try {
            return RuleFiles.read(file(name).path());
        } catch (Exception e) {
            throw new IllegalStateException("can't read " + name, e);
        }
    }

    static String text(String name) {
        return new String(read(name), StandardCharsets.UTF_8);
    }

    static void write(String name, byte[] bytes) {
        try {
            RuleFiles.write(file(name), bytes);
        } catch (Exception e) {
            throw new IllegalStateException("can't write " + name, e);
        }
    }

    // a change made outside the game: the editor is not told
    static boolean outside(String name, String from, String to) {
        String now = text(name);
        if (!now.contains(from)) return false;
        raw(name, now.replaceFirst(java.util.regex.Pattern.quote(from), java.util.regex.Matcher.quoteReplacement(to)).getBytes(StandardCharsets.UTF_8));
        return true;
    }

    // written past RuleFiles, so the editor is not told
    private static void raw(String name, byte[] bytes) {
        try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(file(name).path(), java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING)) {
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
        } catch (Exception e) {
            throw new IllegalStateException("can't write " + name + " outside", e);
        }
    }

    private static void append(String name, String row) {
        String now = text(name);
        String nl = now.contains("\r\n") ? "\r\n" : "\n";
        raw(name, (now + (now.endsWith("\n") ? "" : nl) + row + nl).getBytes(StandardCharsets.UTF_8));
    }

    static String cell(String name, String row, String column) {
        String v = De.cell(dialogueeditor.rules.RulesCsv.parse(read(name)), row, column);
        return v == null ? null : v.replace("\r", "");
    }

    static void keep() {
        rulesBytes = read("rules.csv");
        secondBytes = read("de_second.csv");
    }

    static void restoreFiles(Ctx c) {
        write("rules.csv", rulesBytes);
        write("de_second.csv", secondBytes);
        c.eq(error(() -> RulesReloadPatch.reload(RULES, null, null)), null, "rules.csv loads again");
        c.eq(error(() -> RulesReloadPatch.reload(SECOND, null, null)), null, "de_second.csv loads again");
    }

    static String error(Runnable r) {
        try {
            r.run();
            return null;
        } catch (Throwable t) {
            return (t.getClass().getName() + ": " + t.getMessage()).replace("Error loading", "E rror loading");
        }
    }

    // journal

    static boolean journal() {
        return Global.getSettings().fileExistsInCommon(FILE);
    }

    private static JSONObject json() {
        try {
            return journal() ? new JSONObject(Global.getSettings().readTextFileFromCommon(FILE)) : null;
        } catch (Exception e) {
            throw new IllegalStateException("can't read the journal", e);
        }
    }

    private static int count(JSONObject json) {
        if (json == null) return 0;
        int n = 0;
        for (String list : new String[]{"edits", "copies", "added"}) n += json.optJSONArray(list) == null ? 0 : json.optJSONArray(list).length();
        return n;
    }

    static JSONArray list(String name) {
        JSONObject json = json();
        return json == null || json.optJSONArray(name) == null ? new JSONArray() : json.optJSONArray(name);
    }

    private static JSONObject edit(String row, String column) {
        JSONArray edits = list("edits");
        for (int i = 0; i < edits.length(); i++) {
            JSONObject e = edits.optJSONObject(i);
            if (row.equals(e.optString("row")) && column.equals(e.optString("column"))) return e;
        }
        return null;
    }

    private static String keys(JSONObject o) {
        if (o == null) return "null";
        List<String> out = new ArrayList<>();
        java.util.Iterator<?> it = o.keys();
        while (it.hasNext()) out.add(String.valueOf(it.next()));
        java.util.Collections.sort(out);
        return String.join(",", out);
    }

    private static void journalStatic(String field, boolean value) {
        Class<?> j = De.editorClass("EditJournal");
        try {
            MethodHandles.privateLookupIn(j, MethodHandles.lookup()).findStaticSetter(j, field, boolean.class).invoke(value);
        } catch (Throwable t) {
            throw new IllegalStateException("can't set EditJournal." + field, t);
        }
    }

    private static void store() {
        Class<?> j = De.editorClass("EditJournal");
        try {
            MethodHandles.privateLookupIn(j, MethodHandles.lookup()).findStatic(j, "store", MethodType.methodType(void.class)).invoke();
        } catch (Throwable t) {
            throw new IllegalStateException("can't call EditJournal.store", t);
        }
    }

    // a journal as the last run would leave it, and a run that has not offered yet
    private static void lastRun(String json) {
        try {
            Global.getSettings().writeTextFileToCommon(FILE, json);
        } catch (Exception e) {
            throw new IllegalStateException("can't write the journal", e);
        }
        journalStatic("asked", false);
        journalStatic("resolved", false);
    }

    private static String editJson(String mod, String row, String column, String before, String after) throws Exception {
        JSONObject e = new JSONObject();
        e.put("mod", mod);
        e.put("path", RULES);
        e.put("row", row);
        e.put("column", column);
        e.put("before", before);
        e.put("after", after);
        e.put("note", "text");
        e.put("text", true);
        JSONObject json = new JSONObject();
        json.put("edits", new JSONArray().put(e));
        json.put("copies", new JSONArray());
        json.put("added", new JSONArray());
        return json.toString();
    }

    // editor

    static int opening() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text |") && rows.get(i).endsWith(" | null")) return i;
        }
        return -1;
    }

    static int option(String label) {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Option |") && rows.get(i).contains(label)) return i;
        }
        return -1;
    }

    static ButtonAPI exact(String text) {
        for (ButtonAPI b : De.buttons(De.root())) {
            if (text.equals(b.getText())) return b;
        }
        return null;
    }

    private static boolean popup() {
        return De.warningShowing();
    }

    private static LabelAPI label(Object node, String text) {
        if (node instanceof LabelAPI l && text.equals(l.getText())) return l;
        try {
            List<?> children = (List<?>) MethodHandles.privateLookupIn(node.getClass(), MethodHandles.lookup())
                    .findVirtual(node.getClass(), "getChildrenCopy", MethodType.methodType(List.class)).invoke(node);
            for (Object child : children) {
                LabelAPI found = label(child, text);
                if (found != null) return found;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void apply(String text) {
        De.applyText(text);
        Tools.rebuild();
    }

    private static int lockedVanillaText() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text") && De.state(i).startsWith("Vanilla")) return i;
        }
        return -1;
    }

    // run A: stages one change of each kind and ends the run with them unsaved
    public static List<Step> write() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            if (journal()) {
                c.note("a journal was left from an earlier run, deleted: " + Global.getSettings().readTextFileFromCommon(FILE));
                Global.getSettings().deleteTextFileFromCommon(FILE);
            }
            rulesBytes = read("rules.csv");
            secondBytes = read("de_second.csv");
            Global.getSector().getMemoryWithoutUpdate().set("$de_adv_ok", true);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(!popup(), "no offer without a journal");
            c.expect(!journal(), "no journal while nothing is staged");
            De.select(opening());
            long start = System.nanoTime();
            apply("Fixture opening text. Saved one.");
            c.note("apply with the journal write: " + String.format("%.2f", (System.nanoTime() - start) / 1e6) + " ms");
            c.expect(journal(), "a text edit writes the journal");
            De.click("Second path", "de_second");
            c.frames(5);
        });
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            c.expect(AdvancedChecks.pick("de_second"), "de_second is listed");
            Tools.type(AdvancedChecks.field("script"), "$de_jr_ran = true");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            c.eq(list("edits").length(), 2, "the journal holds both edits");
            c.expect(outside("de_second.csv", "$option == de_second,,", "$option == de_second,$de_out = true,"), "de_second's script is changed outside the game");
            De.save();
            c.note("save with one file changed outside: " + De.status());
            c.expect(De.status().contains("script no longer matches the file"), "the changed file is not saved and says why");
            c.expect(journal(), "the journal stays");
            JSONArray edits = list("edits");
            boolean onlySecond = edits.length() == 1;
            for (int i = 0; i < edits.length(); i++) onlySecond &= SECOND.equals(edits.optJSONObject(i).optString("path"));
            c.note("journal after the partial save: " + json());
            c.expect(onlySecond, "the journal keeps only the file that failed");
            PendingEdits.clear();
            c.expect(!journal(), "dropping all staged changes deletes the journal");
            restoreFiles(c);
            AdvancedChecks.advanced(false);
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            De.select(opening());
            apply("Fixture opening text. Saved two.");
            c.expect(journal(), "the journal is written again");
            De.save();
            c.note("save all: " + De.status());
            c.expect(!journal(), "a save of everything deletes the journal");
            restoreFiles(c);
            De.click("Go to A", "de_a");
            De.back();
            c.frames(5);
        });

        // the changes left for the next run
        steps.add(c -> {
            c.note("rows after Back: " + De.rows());
            De.select(opening());
            apply("Fixture opening text. From the last session.");
            JSONObject e = edit("de_open", "text");
            c.note("journal text edit: " + e);
            c.expect(e != null && CHECKS.equals(e.optString("mod")) && RULES.equals(e.optString("path")), "text edit: mod and path");
            c.expect(e != null && OPENING.equals(e.optString("before")) && e.optString("after").contains("From the last session"), "text edit: before and after");
            c.note("text edit keys: " + keys(e));
            int o = option("Go to A");
            c.expect(o >= 0, "Go to A is listed");
            if (o >= 0) De.select(o);
            apply("Go to A from the last session");
            JSONObject opt = edit("de_open", "options");
            c.note("journal option edit: " + opt);
            c.expect(opt != null && opt.optString("after").contains("Go to A from the last session"), "option label edit is in the journal");
            long start = System.nanoTime();
            for (int i = 0; i < 20; i++) store();
            c.note("EditJournal.store with 2 edits: " + String.format("%.2f", (System.nanoTime() - start) / 1e6 / 20) + " ms");
            De.click("Advanced", "de_adv");
            c.frames(5);
        });
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            c.expect(AdvancedChecks.pick("de_adv"), "de_adv is listed");
            Tools.type(AdvancedChecks.field("conditions"), "$option == de_adv\n$global.de_adv_ok score:6");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            JSONObject e = edit("de_adv", "conditions");
            c.note("journal conditions edit: " + e);
            c.expect(e != null && e.optString("after").contains("score:6"), "Advanced conditions edit is in the journal");
            De.call(AdvancedChecks.adv(), "newRow", MethodType.methodType(void.class));
            Tools.rebuild();
            Tools.type(AdvancedChecks.field("id"), "de_jr_new");
            Tools.type(AdvancedChecks.field("trigger"), "DETestNever");
            Tools.type(AdvancedChecks.field("text"), "Journal row.");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            JSONArray added = list("added");
            c.note("journal added: " + added);
            c.expect(added.length() == 1 && added.optJSONObject(0).optJSONObject("cells") != null && "de_jr_new".equals(added.optJSONObject(0).optJSONObject("cells").optString("id")), "new row with its cells is in the journal");
            c.expect(added.length() == 1 && added.optJSONObject(0).optJSONArray("header") != null && added.optJSONObject(0).has("behind"), "new row keeps header and place");
            AdvancedChecks.advanced(false);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            De.lock(null, true);
            De.target(CHECKS);
            c.expect(WarningChecks.market() != null && Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int row = lockedVanillaText();
            c.expect(row >= 0, "a locked vanilla text row is listed");
            if (row >= 0) {
                De.select(row);
                c.eq(De.press("Copy"), null, "Copy to my mod can be pressed");
            }
            c.note("copy: " + De.status());
            JSONArray copies = list("copies");
            c.note("journal copies: " + copies);
            c.expect(copies.length() == 1 && copies.optJSONObject(0).optJSONObject("origin") != null && copies.optJSONObject(0).optJSONObject("cells") != null, "the copy with origin and cells is in the journal");
            c.note("journal at the end of run A (" + count(json()) + " changes): " + json());
            c.eq(count(json()), 5, "five changes are left for the next run");
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            De.lock(null, false);
            Global.getSector().getMemoryWithoutUpdate().unset("$de_adv_ok");
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }

    // run B, first group of a new game: the offer, Restore and Save, then Escape, a disabled mod and a changed cell
    public static List<Step> restore() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            rulesBytes = read("rules.csv");
            secondBytes = read("de_second.csv");
            offered = count(json());
            c.note("journal from the last run (" + offered + " changes): " + json());
            c.expect(offered > 0, "the last run left its journal");
            De.locks("setWarned", MethodType.methodType(void.class));
            Global.getSector().getMemoryWithoutUpdate().set("$de_adv_ok", true);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(popup(), "the offer shows when the editor opens");
            String all = De.dialogText();
            c.note("popup text: " + all.replace('\n', '|'));
            String want = "The last session ended with " + offered + (offered == 1 ? " applied change that was" : " applied changes that were") + " not saved.";
            c.note("offer wanted (seen on the capture, the popup is not under the dialog): " + want);
            c.expect(!De.onTop(), "the editor stays under the offer");
            c.shot("journal-offer");
        });
        steps.add(c -> c.key("ENTER"));
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.expect(!popup(), "Enter closes the offer");
            c.note("after Restore: " + De.status() + "; pending " + PendingEdits.size() + "; summary " + PendingEdits.summary());
            c.eq(De.status(), "Restored " + offered + (offered == 1 ? " change, Save writes it." : " changes, Save writes them."), "Restore names the count");
            c.eq(PendingEdits.size(), offered, "every change is staged again");
            ButtonAPI save = De.button("Save");
            c.expect(save != null && ("Save (" + offered + ")").equals(save.getText()), "Save shows the count");
            c.expect(De.onTop(), "the editor is on top again");
            int o = opening();
            c.expect(o >= 0, "the opening text is listed");
            if (o >= 0) {
                c.note("opening entry: " + De.rows().get(o) + " / " + De.state(o));
                c.expect(De.state(o).contains("edit from the last session, shows after Save"), "the restored row says it shows after Save");
            }
            c.frames(2);
        });
        steps.add(c -> c.shot("journal-restored"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(!popup(), "no second offer in the same run");
            c.eq(PendingEdits.size(), offered, "the changes stay staged over close and open");
            double ms;
            long start = System.nanoTime();
            De.save();
            ms = (System.nanoTime() - start) / 1e6;
            c.note("save of the restored changes: " + String.format("%.1f", ms) + " ms; " + De.status());
            c.eq(PendingEdits.size(), 0, "Save writes every restored change");
            c.expect(!journal(), "the journal is gone after the save");
            c.note("files: de_open text " + cell("rules.csv", "de_open", "text") + "; de_open notes " + cell("rules.csv", "de_open", "notes")
                    + "; de_adv conditions " + cell("rules.csv", "de_adv", "conditions") + "; de_jr_new text " + cell("rules.csv", "de_jr_new", "text"));
            c.eq(cell("rules.csv", "de_open", "text"), "Fixture opening text. From the last session.", "the restored text is in the file");
            c.expect(cell("rules.csv", "de_open", "notes") != null && cell("rules.csv", "de_open", "notes").contains("edited ingame"), "the restored row has its review note");
            c.expect(String.valueOf(cell("rules.csv", "de_adv", "conditions")).contains("score:6"), "the restored conditions are in the file");
            c.eq(cell("rules.csv", "de_jr_new", "text"), "Journal row.", "the restored new row is in the file");
            De.click("Go to A from the last session", "de_a");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after Back: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains("From the last session"), "the game shows the restored text after the load");
            boolean label = false;
            for (ButtonAPI b : De.buttons(De.dialog())) label |= b.getText() != null && b.getText().contains("Go to A from the last session");
            c.expect(label, "the restored option label shows");
            restoreFiles(c);
            De.resetText("de_open", OPENING);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });

        // Escape
        steps.add(c -> {
            try {
                lastRun(editJson(CHECKS, "de_open", "text", OPENING, "Escape text."));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(popup(), "a new journal is offered");
            c.key("ESCAPE");
        });
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.expect(!popup(), "Escape closes the offer");
            c.expect(De.dialog() != null && De.panel() != null, "Escape leaves dialog and editor open");
            c.eq(PendingEdits.size(), 0, "Escape stages nothing");
            c.expect(!journal(), "Escape deletes the journal");
            c.note("after Escape: '" + De.status() + "'");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(!popup(), "no offer after Escape in the same run");
            try {
                JSONObject json = new JSONObject(editJson("de_not_enabled", "de_open", "text", OPENING, "Lost text."));
                json.getJSONArray("edits").put(new JSONObject(editJson(CHECKS, "de_open", "text", OPENING, "Kept text.")).getJSONArray("edits").getJSONObject(0));
                lastRun(json.toString());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(popup(), "a journal with a disabled mod is offered");
            c.key("ENTER");
        });
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.note("restore with a disabled mod: " + De.status());
            c.eq(De.status(), "Restored 1 change, Save writes it. 1 not restored: mod not enabled or row gone.", "a disabled mod's change is named as lost");
            c.eq(PendingEdits.size(), 1, "the other change is staged");
            c.frames(2);
        });
        steps.add(c -> c.shot("journal-lost"));

        // a restored cell changed outside the game
        steps.add(c -> {
            PendingEdits.clear();
            c.expect(outside("rules.csv", "Fixture opening text.,", "Fixture opening text changed outside.,"), "the opening cell is changed outside");
            try {
                lastRun(editJson(CHECKS, "de_open", "text", OPENING, "Restored over a changed cell."));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> c.key("ENTER"));
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.note("restore over a changed cell: " + De.status() + "; pending " + PendingEdits.size());
            c.eq(PendingEdits.size(), 1, "the edit stays staged");
            De.save();
            c.note("save over a changed cell: " + De.status());
            c.expect(De.status().contains("text no longer matches the file"), "Save says the text no longer matches");
            c.eq(PendingEdits.size(), 1, "the edit stays after the failed save");
            Tools.rebuild();
            int o = opening();
            if (o >= 0) De.select(o);
            c.note("entry: " + (o >= 0 ? De.rows().get(o) + " / " + De.state(o) : "none"));
            c.expect(exact("Reload file") != null, "the entry offers Reload file");
            c.frames(2);
        });
        steps.add(c -> c.shot("journal-stuck"));
        steps.add(c -> {
            c.eq(De.press("Reload file"), null, "Reload file can be pressed");
            c.note("reload file: " + De.status() + "; pending " + PendingEdits.size());
            c.expect(De.status().startsWith("Loaded ") && De.status().contains(" again. Dropped de_open"), "Reload file loads the file and names the dropped edit after");
            c.eq(PendingEdits.size(), 0, "nothing staged after the drop");
            c.expect(!journal(), "no journal after the drop");
            restoreFiles(c);
            De.resetText("de_open", OPENING);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            Global.getSector().getMemoryWithoutUpdate().unset("$de_adv_ok");
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }

    // Reload file, and staged live edits after any load of their path
    public static List<Step> reloadFile() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            rulesBytes = read("rules.csv");
            secondBytes = read("de_second.csv");
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            wide = De.root().getPosition().getWidth();
            c.expect(outside("rules.csv", "Fixture opening text.,", "Fixture opening text changed outside.,"), "the opening text is changed outside");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int o = opening();
            c.expect(o >= 0, "opening text is listed");
            if (o >= 0) De.select(o);
            c.note("changed outside: " + (o >= 0 ? De.state(o) : "none"));
            c.expect(o >= 0 && De.state(o).contains("file changed since the game loaded it"), "the entry says the file changed");
            c.expect(exact("Reload file") != null, "Reload file shows");
            c.expect(exact("Apply") == null, "Apply is not shown in its place");
            c.frames(2);
        });
        steps.add(c -> c.shot("reload-file-600"));
        steps.add(c -> {
            PositionAPIHolder.narrow();
            Tools.rebuild();
            ButtonAPI b = exact("Reload file");
            LabelAPI id = label(De.root(), "de_open");
            PositionAPI bp = b == null ? null : b.getPosition();
            PositionAPI ip = id == null ? null : ((UIComponentAPI) id).getPosition();
            c.note("360 px: button " + (bp == null ? null : bp.getX() + "+" + bp.getWidth()) + ", id label " + (ip == null ? "not whole" : ip.getX() + "+" + id.computeTextWidth(id.getText())));
            c.expect(bp != null && ip != null && ip.getX() + id.computeTextWidth(id.getText()) <= bp.getX(), "360 px: the row id ends before Reload file");
            c.expect(b != null && "Reload file".equals(b.getText()), "360 px: Reload file label is whole");
            c.frames(2);
        });
        steps.add(c -> c.shot("reload-file-360"));
        steps.add(c -> {
            PositionAPI r = De.root().getPosition();
            r.setSize(wide, r.getHeight());
            Tools.rebuild();
            long start = System.nanoTime();
            c.eq(De.press("Reload file"), null, "Reload file can be pressed");
            c.note("reload file: " + String.format("%.1f", (System.nanoTime() - start) / 1e6) + " ms; " + De.status());
            c.expect(De.status().startsWith("Loaded ") && De.status().endsWith(" again."), "Reload file loads the path");
            int o = opening();
            c.expect(o >= 0 && !De.state(o).contains("file changed"), "the entry is normal again");
            if (o >= 0) De.select(o);
            c.expect(exact("Apply") != null, "Apply is back");
            De.click("Go to A", "de_a");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after Back: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains("Fixture opening text changed outside."), "the dialog shows the new text after Back");
            AdvancedChecks.advanced(true);
            c.expect(AdvancedChecks.pick("de_open"), "de_open is listed in Advanced");
            De.call(AdvancedChecks.adv(), "newRow", MethodType.methodType(void.class));
            Tools.rebuild();
            Tools.type(AdvancedChecks.field("id"), "de_rf_keep");
            Tools.type(AdvancedChecks.field("trigger"), "DETestNever");
            Tools.type(AdvancedChecks.field("text"), "Kept row.");
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            AdvancedChecks.advanced(false);
            De.select(opening());
            apply("Staged over the outside text.");
            c.eq(PendingEdits.size(), 2, "a new row and a text edit are staged");
            c.expect(outside("rules.csv", "Fixture opening text changed outside.,", "Changed under the edit.,"), "the staged cell is changed outside");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int o = opening();
            if (o >= 0) De.select(o);
            c.note("staged and changed: " + (o >= 0 ? De.rows().get(o) + " / " + De.state(o) : "none") + "; status " + De.status());
            c.expect(exact("Reload file") != null, "a staged edit that no longer applies offers Reload file");
            De.save();
            c.note("save: " + De.status());
            c.expect(De.status().contains("no longer matches the file"), "Save fails for the file");
            c.eq(PendingEdits.size(), 2, "both stay staged");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("reload-file-stuck"));
        steps.add(c -> {
            int o = opening();
            if (o >= 0) De.select(o);
            c.eq(De.press("Reload file"), null, "Reload file can be pressed");
            c.note("reload file with a dropped edit: " + De.status() + "; pending " + PendingEdits.size());
            c.expect(De.status().startsWith("Loaded ") && De.status().contains(" again. Dropped de_open "), "the file loads and the dropped edit is named after");
            c.eq(PendingEdits.size(), 1, "the new row stays staged");
            c.frames(2);
        });
        steps.add(c -> c.shot("reload-file-dropped"));
        // PR 24: a file changed right after a load is flagged without Back
        steps.add(c -> {
            append("rules.csv", "de_rf_keep,DETestNever,,,Outside row.,,");
            c.expect(outside("rules.csv", "Changed under the edit.,", "Changed again.,"), "the opening text is changed again");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int o = opening();
            if (o >= 0) De.select(o);
            c.note("changed right after a load, no Back: " + (o >= 0 ? De.state(o) : "none"));
            c.expect(o >= 0 && De.state(o).contains("file changed since the game loaded it"), "a change right after a load is flagged without Back");
            c.eq(De.press("Reload file"), null, "Reload file can be pressed");
            c.note("reload file with the id in the file: " + De.status());
            c.expect(De.status().contains("Dropped new row de_rf_keep (the file has that id now)."), "a new row whose id the file has now is dropped");
            c.eq(PendingEdits.size(), 0, "nothing staged");
        });
        steps.add(c -> {
            append("rules.csv", "de_rf_bad,DETestNever,$x = 1,,Bad row.,,");
            c.expect(outside("rules.csv", "Changed again.,", "Changed with a bad row.,"), "the opening text is changed with a bad row");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int o = opening();
            if (o >= 0) De.select(o);
            c.eq(De.press("Reload file"), null, "Reload file can be pressed");
            c.note("reload file with a bad row: " + De.status());
            c.expect(De.status().startsWith("Not loaded: ") && De.status().contains("Fix the row and reload"), "a row the loader stops on is named and nothing loads");
            c.expect(De.status().contains("row de_rf_bad: Conditions line 1: = sets a value, use == to compare."), "reload file: the bad row and the short = wording");
            c.expect(dialogueeditor.tracking.DialogueTracker.rule("de_open") == null || !String.valueOf(dialogueeditor.tracking.DialogueTracker.rule("de_open").getText()).contains("bad row"), "the game keeps the rules it has");
            String shown = Tools.text();
            c.note("600 px reload file status as shown: " + shown.lines().filter(l -> l.startsWith("Not loaded")).toList());
            c.expect(shown.replace('\n', ' ').contains("use == to compare."), "600 px: the reload file status is whole up to compare.");
            c.frames(2);
        });
        steps.add(c -> c.shot("reload-file-bad"));
        steps.add(c -> {
            restoreFiles(c);
            String now = text("rules.csv");
            String nl = now.contains("\r\n") ? "\r\n" : "\n";
            write("rules.csv", (now + (now.endsWith("\n") ? "" : nl) + "de_rf_bad,DETestNever,$x = 1,,Bad row.,," + nl).getBytes(StandardCharsets.UTF_8));
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int o = opening();
            c.note("save beside a bad row: opening " + (o >= 0 ? De.state(o) : "not found"));
            if (o >= 0) De.select(o);
            De.applyText("Saved beside a bad row.");
            c.note("staged " + PendingEdits.size());
            De.save();
            c.note("save beside a bad row: " + De.status());
            c.expect(De.status().startsWith("Not loaded: ") && De.status().contains("de_rf_bad") && De.status().contains("= sets a value, use == to compare."), "save beside a bad row: status starts Not loaded and names the row");
            String shown = Tools.text();
            c.note("600 px save status as shown: " + shown.lines().filter(l -> l.startsWith("Not loaded")).toList());
            c.expect(shown.replace('\n', ' ').contains("use == to compare."), "600 px: the save status is whole up to compare.");
            c.frames(2);
        });
        steps.add(c -> c.shot("save-bad-row"));

        // live flag after a load of the path
        steps.add(c -> {
            restoreFiles(c);
            De.resetText("de_open", OPENING);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens on the original file");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            De.select(opening());
            apply("Live A text.");
            List<PendingEdits.Edit> edits = PendingEdits.edits();
            c.expect(edits.size() == 1 && edits.get(0).live(), "the text edit is live");
            c.note("summary before the load: " + PendingEdits.summary());
            try {
                @SuppressWarnings("unchecked")
                List<PendingEdits.Written> written = (List<PendingEdits.Written>) MethodHandles.privateLookupIn(PendingEdits.class, MethodHandles.lookup())
                        .findStaticGetter(PendingEdits.class, "written", List.class).invoke();
                written.clear();
                RuleFiles.RuleFile vanilla = null;
                for (RuleFiles.RuleFile f : RuleFiles.files()) if (f.vanilla() && f.relative().equals(RULES)) vanilla = f;
                written.add(new PendingEdits.Written(vanilla, null));
            } catch (Throwable t) {
                throw new IllegalStateException("can't stage the written file", t);
            }
            long start = System.nanoTime();
            @SuppressWarnings("unchecked")
            List<String> report = (List<String>) De.call(De.panel(), "loadWritten", MethodType.methodType(List.class));
            c.note("load of " + RULES + " as a save of another file would: " + String.format("%.1f", (System.nanoTime() - start) / 1e6) + " ms; " + report);
            edits = PendingEdits.edits();
            c.expect(edits.size() == 1 && !edits.get(0).live(), "after the load the edit is not live");
            c.note("summary after the load: " + PendingEdits.summary());
            c.expect(String.join("|", PendingEdits.summary()).contains("Loads the file again"), "the summary says Save loads the file");
            De.click("Go to A", "de_a");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after the load and Back: " + De.shownText().replace('\n', '|'));
            De.save();
            c.note("save A: " + De.status());
            c.expect(De.status().contains("loaded"), "Save of A loads the path again");
            De.click("Go to A", "de_a");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after Save and Back: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains("Live A text."), "the dialog shows A's text after Back");
            restoreFiles(c);
            PendingEdits.clear();
            De.resetText("de_open", OPENING);
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            De.resetLocks();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
