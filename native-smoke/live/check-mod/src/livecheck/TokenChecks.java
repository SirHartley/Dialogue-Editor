package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// token autosuggest in the text field: list, keys, colours, unknown names, ctrl+enter, placement at 600 and 360 px, cost at 20k global keys
public final class TokenChecks {

    private static final int KEY_ESCAPE = 1;
    private static final int KEY_BACK = 14;
    private static final int KEY_RETURN = 28;
    private static final int KEY_SPACE = 57;
    private static final int KEY_DOWN = 208;
    private static final int PAD = 20000;

    private TokenChecks() {
    }

    static MultilineTextField field() {
        return (MultilineTextField) De.get(De.panel(), "field", MultilineTextField.class);
    }

    private static void send(InputEventAPI event) {
        List<InputEventAPI> events = new ArrayList<>();
        events.add(event);
        field().processInput(events);
    }

    private static void type(String s) {
        for (char ch : s.toCharArray()) send(FakeEvent.key(0, ch, false));
    }

    private static void key(int code, boolean ctrl) {
        send(FakeEvent.key(code, code == KEY_RETURN ? '\n' : code == KEY_SPACE ? ' ' : '\0', ctrl));
    }

    // what select all and typing does, without opening the list
    private static void setText(String s) {
        MultilineTextField f = field();
        De.call(f, "focus", MethodType.methodType(void.class));
        De.call(f, "replace", MethodType.methodType(void.class, int.class, int.class, String.class, boolean.class), 0, f.getText().length(), s, false);
        De.call(f, "moveTo", MethodType.methodType(void.class, int.class, boolean.class), s.length(), false);
    }

    private static boolean listOpen() {
        return (Boolean) De.get(field(), "listOpen", boolean.class);
    }

    private static List<?> matches() {
        return (List<?>) De.get(field(), "matches", List.class);
    }

    private static Object token(Object match) {
        return De.call(match, "token", MethodType.methodType(De.editorClass("Tokens$Token")));
    }

    private static String name(int i) {
        return (String) De.call(token(matches().get(i)), "name", MethodType.methodType(String.class));
    }

    private static List<String> first(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(n, matches().size()); i++) {
            Object t = token(matches().get(i));
            out.add(De.call(t, "name", MethodType.methodType(String.class)) + "=" + De.call(t, "value", MethodType.methodType(String.class))
                    + " (" + De.call(t, "source", MethodType.methodType(String.class)) + ")");
        }
        return out;
    }

    private static float[] box() {
        return (float[]) De.call(field(), "listBox", MethodType.methodType(float[].class));
    }

    private static String tokenWarning() {
        return (String) De.get(De.panel(), "fieldWarning", String.class);
    }

    private static void inBounds(Ctx c, String where) {
        float[] b = box();
        PositionAPI r = De.root().getPosition();
        c.note(where + ": list box x " + b[0] + " top " + b[1] + " w " + b[2] + " h " + b[3] + ", panel x " + r.getX() + " y " + r.getY() + " w " + r.getWidth() + " h " + r.getHeight());
        c.expect(b[0] >= r.getX() - 0.5f && b[0] + b[2] <= r.getX() + r.getWidth() + 0.5f, where + ": list stays inside the panel width");
        c.expect(b[1] <= r.getY() + r.getHeight() + 0.5f && b[1] - b[3] >= r.getY() - 0.5f, where + ": list stays inside the panel height");
    }

    // below the caret line when that fits in the panel, else above it
    private static void placement(Ctx c, String where) {
        MultilineTextField f = field();
        float[] b = box();
        int cursor = (Integer) De.get(f, "cursor", int.class);
        int line = (Integer) De.call(f, "lineOf", MethodType.methodType(int.class, int.class), cursor);
        float textTop = (Float) De.call(f, "textTop", MethodType.methodType(float.class));
        float view = (Float) De.call(f, "viewHeight", MethodType.methodType(float.class));
        float lineH = (Float) De.get(f, "lineHeight", float.class);
        float scroll = (Float) De.get(f, "scroll", float.class);
        float lineTop = Math.min(textTop, Math.max(textTop - view + lineH, textTop + scroll - line * lineH));
        PositionAPI r = De.root().getPosition();
        boolean fitsBelow = lineTop - lineH - 2f - b[3] >= r.getY() + 4f;
        boolean below = b[1] <= lineTop - lineH + 0.5f;
        boolean above = b[1] - b[3] >= lineTop - 0.5f;
        c.note(where + ": caret line " + line + " top " + lineTop + ", list top " + b[1] + " bottom " + (b[1] - b[3]) + ", fits below " + fitsBelow);
        c.expect(fitsBelow ? below : above, where + ": list sits " + (fitsBelow ? "below" : "above") + " the caret line without covering it");
    }

    // the field's box is the last child of its parent, so the engine hands it clicks before the strips under the list
    private static Boolean fieldLast(Object node, Object plugin) {
        List<?> children;
        try {
            children = (List<?>) MethodHandles.privateLookupIn(node.getClass(), MethodHandles.lookup())
                    .findVirtual(node.getClass(), "getChildrenCopy", MethodType.methodType(List.class)).invoke(node);
        } catch (Throwable t) {
            return null;
        }
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            if (child instanceof CustomPanelAPI p && p.getPlugin() == plugin) return i == children.size() - 1;
            Boolean deeper = fieldLast(child, plugin);
            if (deeper != null) return deeper;
        }
        return null;
    }

    private static String runs(String part) {
        @SuppressWarnings("unchecked")
        Map<Integer, List<?>> drawn = (Map<Integer, List<?>>) De.get(field(), "drawn", Map.class);
        StringBuilder out = new StringBuilder();
        for (List<?> line : drawn.values()) {
            for (Object run : line) {
                Object string = De.call(run, "string", MethodType.methodType(org.lazywizard.lazylib.ui.LazyFont.DrawableString.class));
                String text = ((org.lazywizard.lazylib.ui.LazyFont.DrawableString) string).getText();
                int tone = (Integer) De.call(run, "tone", MethodType.methodType(int.class));
                if (part == null || text.contains(part)) out.append('[').append(text).append(':').append(tone).append(']');
            }
        }
        return out.toString();
    }

    private static int tone(String exact) {
        @SuppressWarnings("unchecked")
        Map<Integer, List<?>> drawn = (Map<Integer, List<?>>) De.get(field(), "drawn", Map.class);
        for (List<?> line : drawn.values()) {
            for (Object run : line) {
                Object string = De.call(run, "string", MethodType.methodType(org.lazywizard.lazylib.ui.LazyFont.DrawableString.class));
                if (exact.equals(((org.lazywizard.lazylib.ui.LazyFont.DrawableString) string).getText())) return (Integer) De.call(run, "tone", MethodType.methodType(int.class));
            }
        }
        return -1;
    }

    private static void selectOpening(Ctx c) {
        int opening = De.find("Fixture opening text.");
        c.expect(opening >= 0, "opening text is listed");
        if (opening >= 0) De.select(opening);
    }

    // the opening text was applied over earlier in the group, so take any editable text row
    private static int firstText() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text |") && rows.get(i).endsWith(" | null")) return i;
        }
        return -1;
    }

    private static double ms(long start, int n) {
        return (System.nanoTime() - start) / 1e6 / n;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening(c);
            c.frames(3);
        });
        steps.add(c -> {
            setText("Hello ");
            type("$pla");
            c.expect(listOpen(), "typing $pla opens the list");
            c.note("list for $pla: " + matches().size() + " names, first " + first(6));
            c.expect(!matches().isEmpty() && name(0).toLowerCase().startsWith("$pla"), "first name starts with what was typed");
            c.frames(2);
        });
        steps.add(c -> c.shot("tokens-list-600"));
        steps.add(c -> {
            inBounds(c, "600 px");
            placement(c, "600 px");
            float[] b = box();
            for (ButtonAPI button : De.buttons(De.root())) {
                PositionAPI p = button.getPosition();
                if (button.getText() != null && p.getX() < b[0] + b[2] && b[0] < p.getX() + p.getWidth() && p.getY() < b[1] && b[1] - b[3] < p.getY() + p.getHeight()) {
                    c.note("600 px: list covers button " + button.getText());
                }
            }
            c.eq(fieldLast(De.root(), field()), Boolean.TRUE, "field box is the last child, so it takes clicks before the strips under the list");
            key(KEY_DOWN, false);
            c.eq(De.get(field(), "listPick", int.class), 1, "down moves the pick to the second name");
            String second = name(1);
            key(KEY_RETURN, false);
            c.eq(field().getText(), "Hello " + second, "enter puts the picked name in place of $pla");
            c.expect(!listOpen(), "enter closes the list");
        });
        steps.add(c -> {
            type(" $");
            c.expect(listOpen(), "typing $ opens the list");
            key(KEY_ESCAPE, false);
            c.expect(!listOpen(), "esc closes the list");
            c.expect(field().isFocused(), "esc with the list open keeps the field focused");
            String before = field().getText();
            type(" ");
            key(KEY_SPACE, true);
            c.expect(listOpen(), "ctrl+space opens the list on a space");
            c.note("ctrl+space list: " + matches().size() + " names, first " + first(4));
            c.eq(field().getText(), before + " ", "ctrl+space types nothing");
        });
        steps.add(c -> {
            float[] b = box();
            int top = (Integer) De.get(field(), "listTop", int.class);
            String third = name(top + 2);
            String before = field().getText();
            int pending = PendingEdits.size();
            String status = De.status();
            send(FakeEvent.click(b[0] + 30f, b[1] - 4f - 2.5f * 20f));
            c.eq(field().getText(), before + third, "a click on the third row puts its name in");
            c.expect(!listOpen(), "the click closes the list");
            c.eq(PendingEdits.size(), pending, "the click on the list applies nothing");
            c.eq(De.status(), status, "the click on the list leaves the status line alone");
        });
        steps.add(c -> {
            De.set(De.panel(), "status", String.class, "");
            setText("Typing ");
            type("$pla");
            key(KEY_ESCAPE, false);
            c.frames(3);
        });
        steps.add(c -> {
            c.note("while typing: runs " + runs("$pla") + ", warning " + tokenWarning() + ", status '" + De.status() + "'");
            c.eq(tone("$pla"), 0, "a name the caret is still writing keeps the text colour");
            c.eq(tokenWarning(), null, "a name the caret is still writing is not named in the status line");
            type(" ");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("after the caret left: runs " + runs("$pla") + ", warning " + tokenWarning() + ", status '" + De.status() + "'");
            c.eq(tone("$pla"), 2, "the name turns the unknown colour once the caret leaves it");
            c.expect(tokenWarning() != null && tokenWarning().startsWith("$pla is not a known token."), "the status line names it once the caret leaves it");
        });
        steps.add(c -> {
            De.set(De.panel(), "status", String.class, "");
            setText("Known $playerName and $deNoSuchTok here.");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("runs: " + runs(null));
            c.eq(tone("$playerName"), 1, "$playerName is drawn in the known colour");
            c.eq(tone("$deNoSuchTok"), 2, "$deNoSuchTok is drawn in the unknown colour");
            c.note("status: " + De.status());
            c.expect(De.status().startsWith("$deNoSuchTok is not a known token."), "status line names the unknown token");
            c.shot("tokens-colours");
        });
        steps.add(c -> {
            int pending = PendingEdits.size();
            c.eq(De.press("Apply"), null, "Apply can be pressed with an unknown token");
            c.note("status after apply: " + De.status());
            c.expect(De.status().startsWith("Applied") && De.status().contains("$deNoSuchTok is not a known token."), "apply goes through and keeps the warning");
            c.eq(PendingEdits.size(), pending + 1, "apply stages the edit");
            c.expect(De.shownText().contains("$deNoSuchTok") || De.shownText().contains("Known "), "applied text reaches the dialog");
        });
        steps.add(c -> {
            setText("Hi $playerNme.");
            c.note("warning: " + tokenWarning() + ", status: " + De.status());
            c.expect(tokenWarning() != null && tokenWarning().contains("Closest: $playerName"), "a typo names $playerName as closest");
            De.set(De.panel(), "status", String.class, "");
            setText("Ctrl enter applied text.");
            key(KEY_RETURN, true);
            c.eq(field().getText(), "Ctrl enter applied text.", "ctrl+enter adds no line break");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("status after ctrl+enter: " + De.status());
            c.expect(De.status().startsWith("Applied"), "ctrl+enter applies");
            c.expect(De.shownText().contains("Ctrl enter applied text."), "ctrl+enter text reaches the dialog");
        });
        steps.add(c -> {
            setText("line\n".repeat(40));
            type("$");
            c.expect(listOpen(), "list opens on the last line");
            c.frames(2);
        });
        steps.add(c -> {
            inBounds(c, "600 px last line");
            placement(c, "600 px last line");
            c.shot("tokens-flip-600");
        });
        steps.add(c -> {
            key(KEY_ESCAPE, false);
            PositionAPI root = De.root().getPosition();
            root.setSize(360f, root.getHeight());
            De.call(De.panel(), "rebuild", MethodType.methodType(void.class));
            c.frames(5);
        });
        steps.add(c -> {
            c.near(De.root().getPosition().getWidth(), 360f, 0.5f, "panel is 360 px wide");
            setText("Hi ");
            type("$pla");
            c.expect(listOpen(), "360 px: typing $pla opens the list");
            c.frames(2);
        });
        steps.add(c -> {
            inBounds(c, "360 px");
            placement(c, "360 px");
            c.shot("tokens-list-360");
        });
        steps.add(c -> {
            key(KEY_ESCAPE, false);
            setText("line\n".repeat(40));
            type("$");
            c.frames(2);
        });
        steps.add(c -> {
            c.expect(listOpen(), "360 px: list opens on the last line");
            inBounds(c, "360 px last line");
            placement(c, "360 px last line");
            c.shot("tokens-flip-360");
        });
        steps.add(c -> {
            key(KEY_ESCAPE, false);
            EditorPanel.toggle(De.dialog());
            PendingEdits.clear();
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            int opening = firstText();
            c.expect(opening >= 0, "an editable text entry is listed for the timing");
            c.note("timing entry: " + (opening >= 0 ? De.rows().get(opening) : "none"));
            long start = System.nanoTime();
            for (int i = 0; i < 10; i++) De.select(opening);
            double base = ms(start, 10);
            MemoryAPI global = Global.getSector().getMemoryWithoutUpdate();
            for (int i = 0; i < PAD; i++) global.set("$de_pad_" + i, "value " + i, 30f);
            start = System.nanoTime();
            for (int i = 0; i < 10; i++) De.select(opening);
            double padded = ms(start, 10);
            c.note("select a text entry (token index of the dialog): " + String.format("%.2f", base) + " ms, with " + global.getKeys().size() + " global keys " + String.format("%.2f", padded) + " ms");
            c.expect(padded < 100.0, "select with " + PAD + " extra global keys stays under 100 ms (" + String.format("%.2f", padded) + " ms)");
            RuleFiles.forgetNames();
            De.select(opening);
            setText("A ");
            start = System.nanoTime();
            type("$");
            double firstList = ms(start, 1);
            c.note("first $ after the editor opens (reads the names of every rules file, " + matches().size() + " shown): " + String.format("%.2f", firstList) + " ms");
            c.expect(firstList < 1000.0, "first list stays under 1000 ms (" + String.format("%.2f", firstList) + " ms)");
            start = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                type("p");
                key(KEY_BACK, false);
            }
            double keyMs = ms(start, 40);
            c.note("keystroke with the list open at " + global.getKeys().size() + " global keys: " + String.format("%.2f", keyMs) + " ms");
            c.expect(keyMs < 50.0, "a keystroke with the list open stays under 50 ms (" + String.format("%.2f", keyMs) + " ms)");
            for (int i = 0; i < PAD; i++) global.unset("$de_pad_" + i);
            key(KEY_ESCAPE, false);
            De.resetText("de_open", "Fixture opening text.");
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
