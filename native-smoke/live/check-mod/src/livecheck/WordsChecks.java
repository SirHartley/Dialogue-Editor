package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;

import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

// PR 17 word lists in the Advanced view: commands, triggers and option ids in Trigger, Conditions and Script, Closest for an unknown command
public final class WordsChecks {

    private static final int KEY_ESCAPE = 1;
    private static final int KEY_TAB = 15;
    private static final int KEY_RETURN = 28;
    private static final int KEY_SPACE = 57;
    private static final int KEY_DOWN = 208;

    private static MultilineTextField f;
    private static byte[] rulesBytes;

    private WordsChecks() {
    }

    private static void use(String column) {
        f = AdvancedChecks.field(column);
    }

    private static void send(InputEventAPI event) {
        List<InputEventAPI> events = new ArrayList<>();
        events.add(event);
        f.processInput(events);
    }

    private static void type(String s) {
        for (char ch : s.toCharArray()) send(FakeEvent.key(0, ch, false));
    }

    private static void key(int code, boolean ctrl) {
        send(FakeEvent.key(code, code == KEY_RETURN ? '\n' : code == KEY_SPACE ? ' ' : code == KEY_TAB ? '\t' : '\0', ctrl));
    }

    private static void set(String s) {
        De.call(f, "focus", MethodType.methodType(void.class));
        De.call(f, "replace", MethodType.methodType(void.class, int.class, int.class, String.class, boolean.class), 0, f.getText().length(), s, false);
        De.call(f, "moveTo", MethodType.methodType(void.class, int.class, boolean.class), s.length(), false);
    }

    private static boolean open() {
        return (Boolean) De.get(f, "listOpen", boolean.class);
    }

    private static boolean words() {
        return (Boolean) De.get(f, "listWords", boolean.class);
    }

    private static List<?> matches() {
        return (List<?>) De.get(f, "matches", List.class);
    }

    private static String part(Object match, String what) {
        Object t = De.call(match, "token", MethodType.methodType(De.editorClass("Tokens$Token")));
        return (String) De.call(t, what, MethodType.methodType(String.class));
    }

    private static List<String> names() {
        List<String> out = new ArrayList<>();
        if (!open()) return out;
        for (Object m : matches()) out.add(part(m, "name"));
        return out;
    }

    private static String first(int n) {
        if (!open()) return "closed";
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, matches().size()); i++) {
            Object m = matches().get(i);
            out.add(part(m, "name") + "=" + part(m, "value") + " (" + part(m, "source") + ")");
        }
        return out.toString();
    }

    private static String source(int i) {
        return open() && matches().size() > i ? part(matches().get(i), "source") : null;
    }

    private static double timed(Runnable r) {
        long start = System.nanoTime();
        r.run();
        return (System.nanoTime() - start) / 1e6;
    }

    private static void none(Ctx c, String column, String text, String what) {
        use(column);
        set("");
        type(text);
        c.note("no list " + what + ": " + first(3));
        c.expect(!open() || !words(), "no word list " + what);
    }

    private static String text() {
        return f.getText().replace("\r", "");
    }

    private static RuleFiles.RuleFile rulesFile() {
        String path = Global.getSettings().getModManager().getModSpec(De.CHECK_MOD).getPath();
        for (RuleFiles.RuleFile file : RuleFiles.files()) {
            boolean mine = file.path().toAbsolutePath().normalize().startsWith(java.nio.file.Paths.get(path).toAbsolutePath().normalize());
            if (mine && file.path().getFileName().toString().equals("rules.csv")) return file;
        }
        return null;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            try {
                rulesBytes = RuleFiles.read(rulesFile().path());
            } catch (Exception e) {
                c.expect(false, "fixture reads: " + e);
            }
            Global.getSector().getMemoryWithoutUpdate().set("$de_adv_ok", true);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Advanced", "de_adv");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            c.expect(AdvancedChecks.pick("de_adv"), "de_adv is listed");
            use("script");
            set("");
            double ms = timed(() -> type("F"));
            c.note("first command list after the editor opened: " + String.format("%.1f", ms) + " ms; " + first(5));
            c.expect(ms < 250.0, "the first command list stays under 250 ms (" + String.format("%.1f", ms) + ")");
            type("ir");
            c.expect(open() && words() && names().contains("FireBest") && names().contains("FireAll"), "the first word of a script line lists commands");
            c.eq(source(0), "command", "command source");
            set("");
            type("DECh");
            c.note("mod command: " + first(3));
            c.expect(names().contains("DECheckCmd"), "a mod's own command is listed");
            set("");
            type("FireBest ");
            c.note("after FireBest and a space: " + first(3));
            type("DETest");
            c.note("FireBest DETest: " + first(5));
            c.expect(names().contains("DETestOpen") && "trigger".equals(source(0)), "after FireBest the list holds triggers");
            c.expect(first(5).contains(" row"), "triggers show their row count");
            set("");
            type("FireAll DETr");
            c.expect(names().contains("DETraceAll"), "after FireAll the list holds triggers");
            for (String cmd : new String[]{"SetEnabled ", "SetOptionText ", "SetOptionColor ", "SetTooltip ", "SetShortcut ", "SetStoryOption ", "RemoveOption "}) {
                set("");
                type(cmd + "de_");
                c.expect(names().contains("de_adv_x"), "after " + cmd.trim() + " the list holds option ids (" + first(2) + ")");
            }
            set("");
            type("SetEnabled ");
            key(KEY_SPACE, true);
            c.note("SetEnabled options: " + first(4));
            c.eq(source(0), "this row", "the row's own options come first");
            set("");
            type("$option = de_");
            c.expect(names().contains("de_adv_lone"), "after $option = the list holds option ids");
        });
        steps.add(c -> {
            use("conditions");
            set("");
            type("Fire");
            c.expect(open() && words() && names().contains("FireBest"), "the first word of a conditions line lists commands");
            set("");
            type("!DECh");
            c.expect(names().contains("DECheckCmd"), "the word behind ! lists commands (" + first(2) + ")");
            set("");
            type("$option == de_adv");
            c.expect(names().contains("de_adv_x"), "behind $option == option ids (" + first(2) + ")");
            set("");
            type("$option != de_adv");
            c.expect(names().contains("de_adv_x"), "behind $option != option ids");
            set("");
            type("$glo");
            c.note("$ line in conditions: " + first(3));
            c.expect(open() && !words(), "a line that starts with $ shows the $name list");
            use("trigger");
            set("");
            type("DETest");
            c.note("trigger field: " + first(3));
            c.expect(names().contains("DETestOpen"), "the Trigger field lists triggers");
            c.frames(2);
        });
        steps.add(c -> c.shot("words-trigger"));
        steps.add(c -> {
            float[] b = (float[]) De.call(f, "listBox", MethodType.methodType(float[].class));
            PositionAPI r = De.root().getPosition();
            c.note("trigger list box x " + b[0] + " top " + b[1] + " w " + b[2] + " h " + b[3] + "; panel x " + r.getX() + " y " + r.getY() + " w " + r.getWidth() + " h " + r.getHeight());
            c.expect(b[0] >= r.getX() - 0.5f && b[0] + b[2] <= r.getX() + r.getWidth() + 0.5f && b[1] - b[3] >= r.getY() - 0.5f, "the trigger list stays inside the panel");
            none(c, "script", "AddText \"Fire", "inside a quote");
            none(c, "script", "# Fire", "in a # line");
            none(c, "text", "Fire", "in the Text field");
            none(c, "id", "Fire", "in the Id field");
            f = AdvancedChecks.option(0, "id");
            set("");
            type("Fire");
            c.expect(!open() || !words(), "no word list in an option line");
        });
        steps.add(c -> {
            use("script");
            set("");
            type("FireB");
            key(KEY_TAB, false);
            c.note("tab: " + text().replace('\n', '|'));
            c.expect(text().startsWith("FireBest"), "Tab takes the pick");
            set("");
            type("FireB");
            key(KEY_RETURN, false);
            c.note("plain enter: " + text().replace('\n', '|'));
            c.eq(text(), "FireB\n", "plain Enter keeps the typed word and makes a new line");
            set("");
            type("Fire");
            key(KEY_DOWN, false);
            String second = open() && matches().size() > 1 ? part(matches().get(1), "name") : null;
            key(KEY_RETURN, false);
            c.note("down enter: " + text().replace('\n', '|') + " (second " + second + ")");
            c.expect(second != null && text().startsWith(second), "Enter takes the pick after Down");
            set("");
            type("Fire");
            key(KEY_ESCAPE, false);
            c.expect(!open(), "Esc closes the list");
            set("FireBest ");
            key(KEY_SPACE, true);
            c.note("ctrl+space after FireBest: " + first(3));
            c.expect(open() && words() && "trigger".equals(source(0)), "Ctrl+Space opens the trigger list at an empty place");
            set("");
            type("FireBest mymod_NewThing");
            key(KEY_RETURN, false);
            c.eq(text(), "FireBest mymod_NewThing\n", "a trigger that does not exist yet stays as typed");
            use("conditions");
            set("");
            type("$de_a");
            boolean dollar = open() && !words();
            String pick = dollar ? part(matches().get(0), "name") : null;
            key(KEY_RETURN, false);
            c.note("$ list enter: " + text().replace('\n', '|') + " (pick " + pick + ")");
            c.expect(dollar && pick != null && text().startsWith(pick), "Enter takes the $name pick as before");
            use("script");
            set("FireBset X");
            c.note("unknown command: " + AdvancedChecks.problem());
            c.expect(AdvancedChecks.problem() != null && AdvancedChecks.problem().contains("FireBset is not a command. Closest: FireBest."), "unknown command names the closest");
            StringBuilder longScript = new StringBuilder();
            for (int i = 0; i < 40; i++) longScript.append("$de_line").append(i).append(" = ").append(i).append('\n');
            set(longScript.toString());
            double worst = 0, sum = 0;
            for (char ch : "FireBest DETe".toCharArray()) {
                double ms = timed(() -> type(String.valueOf(ch)));
                worst = Math.max(worst, ms);
                sum += ms;
            }
            c.note("keystrokes in a 40 line script: avg " + String.format("%.1f", sum / 13) + " ms, worst " + String.format("%.1f", worst) + " ms");
            c.expect(worst < 100.0, "a keystroke in a long script stays under 100 ms");
            Tools.rebuild();
            c.frames(2);
        });
        steps.add(c -> c.shot("words-script"));
        steps.add(c -> {
            String now = new String(rulesBytes, StandardCharsets.UTF_8);
            String nl = now.contains("\r\n") ? "\r\n" : "\n";
            String changed = now + (now.endsWith("\n") ? "" : nl) + "de_words_new,DETestNever,,DEWordsNewCmd,,," + nl;
            try {
                RuleFiles.write(rulesFile(), changed.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                c.expect(false, "fixture writes: " + e);
            }
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            AdvancedChecks.advanced(true);
            AdvancedChecks.pick("de_adv");
            use("script");
            set("");
            type("DEWords");
            c.note("after the file changed and the editor opened again: " + first(3));
            c.expect(names().contains("DEWordsNewCmd"), "a command added to a file outside the game is listed after the editor opens again");
            try {
                RuleFiles.write(rulesFile(), rulesBytes);
            } catch (Exception e) {
                c.expect(false, "fixture restored: " + e);
            }
            PendingEdits.clear();
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            Global.getSector().getMemoryWithoutUpdate().unset("$de_adv_ok");
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
