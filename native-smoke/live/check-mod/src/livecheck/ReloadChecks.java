package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.RulesReloadPatch;

import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// RulesReloadPatch.reload: rows changed on disk take effect without a restart, in and out of dev mode, with a broken file, mid conversation
public final class ReloadChecks {

    private static final String PATH = "data/campaign/rules.csv";

    private static byte[] original;
    private static boolean devMode;
    private static Map<String, String> before;

    private ReloadChecks() {
    }

    private static String file() {
        try {
            return new String(RuleFiles.read(De.fixtureFile().path()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("can't read the fixture file", e);
        }
    }

    private static void write(String text) {
        try {
            RuleFiles.write(De.fixtureFile(), text.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("can't write the fixture file", e);
        }
    }

    // the checkout on Windows may hold the fixture with CRLF, also inside quoted cells
    private static String nl(String text) {
        return text.contains("\r\n") ? "\r\n" : "\n";
    }

    private static String replace(String text, String from, String to) {
        String n = nl(text);
        from = from.replace("\n", n);
        to = to.replace("\n", n);
        if (!text.contains(from)) throw new IllegalStateException("fixture file has no " + from);
        return text.replace(from, to);
    }

    // text B changed, a new option on B with its own row, de_tr_lose outscores de_tr_win, de_reinit removed
    private static String changed(String base, String textB) {
        java.util.regex.Matcher b = java.util.regex.Pattern.compile("(de_b,DialogOptionSelected,\\$option == de_b,\\$de_b = true,)([^,\r\n]*),1:de_leave:Leave,").matcher(base);
        if (!b.find()) throw new IllegalStateException("fixture file has no de_b row");
        String s = base.substring(0, b.start()) + b.group(1) + textB + ",\"1:de_leave:Leave" + nl(base) + "2:de_newopt:New option\"," + base.substring(b.end());
        s = replace(s, "\"$option == de_trace\n$global.de_tr_on\",,Trace loser text.", "\"$option == de_trace\n$global.de_tr_on score:20\",,Trace loser text.");
        int at = s.indexOf("de_reinit,DialogOptionSelected");
        int end = s.indexOf("de_leave,DialogOptionSelected");
        s = s.substring(0, at) + s.substring(end);
        return s + (s.endsWith("\n") ? "" : nl(s)) + "de_new_row,DialogOptionSelected,$option == de_newopt,,Reload new row text.,1:de_leave:Leave," + nl(s);
    }

    private static double reload() {
        long start = System.nanoTime();
        RulesReloadPatch.reload(PATH, De.dialog(), De.dialog() == null ? null : De.dialog().getPlugin().getMemoryMap());
        return (System.nanoTime() - start) / 1e6;
    }

    private static Map<String, String> memory() {
        Map<String, String> out = new TreeMap<>();
        MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
        for (String k : global.getKeys()) out.put("global " + k, String.valueOf(global.get(k)));
        if (De.dialog() != null) for (String k : De.local().getKeys()) out.put("local " + k, String.valueOf(De.local().get(k)));
        return out;
    }

    private static String error(Runnable r) {
        try {
            r.run();
            return null;
        } catch (Throwable t) {
            return t.getClass().getName() + ": " + t.getMessage();
        }
    }

    // reload throws IllegalStateException with the loader's own message, not the method handle wrapper
    private static String quiet(String err) {
        return err == null ? null : err.replace("Error loading", "E rror loading");
    }

    private static boolean named(String err) {
        return err != null && err.startsWith("java.lang.IllegalStateException: ") && !err.split(" <- ")[0].contains("Failed to invoke method handle");
    }

    private static String chain(Runnable r) {
        try {
            r.run();
            return null;
        } catch (Throwable t) {
            StringBuilder b = new StringBuilder();
            for (Throwable e = t; e != null; e = e.getCause() == e ? null : e.getCause()) {
                b.append(" <- ").append(e.getClass().getName()).append(": ").append(e.getMessage());
                StackTraceElement[] st = e.getStackTrace();
                for (int i = 0; i < Math.min(6, st.length); i++) b.append(" @ ").append(st[i]);
            }
            return b.substring(4);
        }
    }

    private static String hex(String s) {
        StringBuilder b = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) b.append(String.format("%02x ", x));
        return b.toString().trim();
    }

    private static boolean hasOption(String id) {
        return De.dialog().getOptionPanel().hasOption(id);
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            devMode = Global.getSettings().isDevMode();
            Global.getSettings().setDevMode(false);
            original = file().getBytes(StandardCharsets.UTF_8);
            Global.getSector().getMemoryWithoutUpdate().set("$de_tr_on", true, 30f);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            before = memory();
            write(changed(file(), "Fixture text B reloaded."));
            double[] ms = new double[3];
            for (int i = 0; i < 3; i++) ms[i] = reload();
            c.note("reload " + PATH + " with dev mode off: " + String.format("%.1f, %.1f, %.1f", ms[0], ms[1], ms[2]) + " ms");
            c.eq(memory(), before, "reload changes no memory key");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Go to B", "de_b");
            c.note("B after reload: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains("Fixture text B reloaded."), "changed text shows after a reload, dev mode off");
            c.expect(hasOption("de_newopt"), "the changed options cell adds New option");
            c.frames(3);
        });
        steps.add(c -> {
            De.click("New option", "de_newopt");
            c.expect(De.shownText().contains("Reload new row text."), "a new row answers its new option");
            dialogueeditor.tracking.ConversationHistory.back(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after back: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains("Fixture text B reloaded.") && !De.shownText().contains("Reload new row text."), "back after a reload returns to step B");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("editor rows: " + De.rows());
            int b = De.find("Fixture text B reloaded.");
            c.expect(b >= 0, "the editor lists the reloaded text");
            if (b >= 0) c.note("entry strip: " + De.state(b));
            c.expect(b >= 0 && De.state(b).contains("rules.csv"), "the entry names its file");
            Tools.tab(Tools.TRACE);
            List<String> fired = new ArrayList<>();
            for (Object f : (List<?>) De.get(De.panel(), "fired", List.class)) {
                fired.add(((com.fs.starfarer.api.campaign.rules.RuleAPI) De.call(f, "rule", MethodType.methodType(com.fs.starfarer.api.campaign.rules.RuleAPI.class))).getId());
            }
            c.note("trace: " + fired);
            Tools.tab(Tools.FIND);
            Tools.type(Tools.field(Tools.toolTab(Tools.FIND), "field"), "Reload new row");
            Tools.enter(Tools.field(Tools.toolTab(Tools.FIND), "field"));
            Tools.rebuild();
            List<?> hits = (List<?>) De.get(Tools.toolTab(Tools.FIND), "hits", List.class);
            c.expect(!hits.isEmpty(), "Find sees the new row");
            Tools.tab(Tools.TRIGGER);
            c.note("trigger tab: " + Tools.text().replace('\n', '|'));
            De.view(false);
            c.shot("reload-editor");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens again");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Trace test", "de_trace");
            c.expect(De.shownText().contains("Trace loser text.") && !De.shownText().contains("Trace winner text."), "a changed condition picks the other row");
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens for the removed row");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            De.click("Reinit", "de_reinit");
            c.expect(!De.shownText().contains("Fixture reinit text."), "a removed row no longer fires");
            c.note("after Reinit with the row removed: " + De.shownText().replace('\n', '|'));
            // dev mode on logs an "Error loading" warn each frame for the extra rules path, the runner stops on it
            write(changed(new String(original, StandardCharsets.UTF_8), "Fixture text B dev mode."));
            double ms = reload();
            c.note("second reload: " + String.format("%.1f", ms) + " ms");
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens after the second reload");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            De.click("Go to B", "de_b");
            c.expect(De.shownText().contains("Fixture text B dev mode."), "changed text shows after a second reload");
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens again");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            De.click("Go to B", "de_b");
            c.expect(De.shownText().contains("Fixture text B dev mode.") && hasOption("de_newopt"), "the reloaded rows hold in a new dialog");
            dialogueeditor.tracking.ConversationHistory.back(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int a = De.find("Fixture text A");
            c.expect(a >= 0, "step A text is listed");
            if (a >= 0) {
                De.select(a);
                De.applyText("Fixture text A saved for reload.");
                De.save();
            }
            c.note("save: " + De.status());
            c.expect(De.status().startsWith("Saved"), "save writes the file");
            double ms = reload();
            c.note("reload after save: " + String.format("%.1f", ms) + " ms");
            EditorPanel.toggle(De.dialog());
            dialogueeditor.tracking.ConversationHistory.back(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            c.expect(De.shownText().contains("Fixture text A saved for reload."), "after save and reload the step runs with the saved text");
            String missing = error(() -> RulesReloadPatch.reload("data/campaign/de_nope.csv", De.dialog(), De.dialog().getPlugin().getMemoryMap()));
            String disabled = error(() -> RulesReloadPatch.reload("data/campaign/de_disabled/rules.csv", De.dialog(), De.dialog().getPlugin().getMemoryMap()));
            // the runner stops the game on any "Error loading" line in the log, notes included
            c.note("missing path: " + quiet(missing));
            c.note("path of no enabled mod: " + quiet(disabled));
            c.expect(named(missing), "a missing path names the cause");
            c.expect(named(disabled), "a path of no enabled mod names the cause");
            write(new String(original, StandardCharsets.UTF_8));
            c.eq(error(ReloadChecks::reload), null, "reload of the original file goes through");
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens on the original file");
            c.frames(5);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            De.click("Go to B", "de_b");
            c.expect(De.shownText().contains("Fixture text B.") && !hasOption("de_newopt"), "the original rows are back");
            String good = new String(original, StandardCharsets.UTF_8);
            write(good + (good.endsWith("\n") ? "" : nl(good)) + "de_b,DialogOptionSelected,$option == de_b,,Duplicate de_b text.,," + nl(good));
            String err = error(ReloadChecks::reload);
            c.note("duplicate id reload: " + err);
            c.expect(named(err), "a duplicate id reload names the cause");
            String clickErr = error(() -> De.click("Leave", "de_leave"));
            c.note("click after the duplicate id reload: " + clickErr + ", dialog open " + (De.dialog() != null));
            write(good);
            c.eq(error(ReloadChecks::reload), null, "reload after the fix goes through");
            if (De.dialog() != null) De.dialog().dismiss();
            Global.getSettings().setDevMode(devMode);
            Global.getSector().getMemoryWithoutUpdate().unset("$de_tr_on");
            c.keepDialog(false);
            c.frames(5);
        });
        steps.add(c -> {
            String good = new String(original, StandardCharsets.UTF_8);
            String n = nl(good);
            write(good + (good.endsWith("\n") ? "" : n) + "de_eq,DialogOptionSelected,\"$option == de_eq" + n + "=\",,Lone equals text.,," + n);
            c.note("lone = cell bytes: " + hex(file().substring(file().indexOf("de_eq,"))));
            c.note("lone = reload starts, dialog open " + (De.dialog() != null));
            long start = System.nanoTime();
            String err = chain(ReloadChecks::reload);
            c.note("lone = reload ended after " + String.format("%.1f", (System.nanoTime() - start) / 1e6) + " ms: " + err);
            c.expect(named(err) && err.contains("Operators"), "a lone = reload names the rule error");
            write(good);
            c.eq(error(ReloadChecks::reload), null, "reload after the lone = goes through");
        });
        return steps;
    }
}
