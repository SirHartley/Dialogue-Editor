package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.MultilineTextField;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.tracking.RulesReloadPatch;
import org.json.JSONArray;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// PR 23: highlights in the Edit view field, colour row, Apply and Save of SetTextHighlights / SetTextHighlightColors, locked cases
public final class HighlightChecks {

    private static final String RULES = "data/campaign/rules.csv";
    private static final String OPENING = "Fixture opening text.";
    private static final String CHECKS = "live_checks";
    private static final int KEY_H = 35;
    private static final int KEY_Z = 44;
    private static final int KEY_Y = 21;
    private static final int KEY_DELETE = 211;

    private static float wide;

    private HighlightChecks() {
    }

    private static MultilineTextField field() {
        return TokenChecks.field();
    }

    private static void send(InputEventAPI event) {
        List<InputEventAPI> events = new ArrayList<>();
        events.add(event);
        field().processInput(events);
    }

    private static void ctrl(int code, char ch) {
        send(FakeEvent.key(code, ch, true));
    }

    private static void ctrlH() {
        De.call(field(), "focus", MethodType.methodType(void.class));
        ctrl(KEY_H, 'h');
        Tools.rebuild();
    }

    private static void type(String s) {
        for (char ch : s.toCharArray()) send(FakeEvent.key(0, ch, false));
    }

    private static void caret(int at) {
        De.call(field(), "focus", MethodType.methodType(void.class));
        De.call(field(), "moveTo", MethodType.methodType(void.class, int.class, boolean.class), at, false);
    }

    private static void select(int from, int to) {
        caret(from);
        De.call(field(), "moveTo", MethodType.methodType(void.class, int.class, boolean.class), to, true);
    }

    private static void text(String s) {
        Tools.type(field(), s);
    }

    private static List<?> rawMarks() {
        return (List<?>) De.call(field(), "marks", MethodType.methodType(List.class));
    }

    // "start-end:colour" per mark
    private static String marks() {
        List<String> out = new ArrayList<>();
        for (Object m : rawMarks()) {
            int start = (Integer) De.call(m, "start", MethodType.methodType(int.class));
            int end = (Integer) De.call(m, "end", MethodType.methodType(int.class));
            String colour = (String) De.call(m, "colour", MethodType.methodType(String.class));
            out.add(start + "-" + end + ":" + colour);
        }
        return String.join(",", out);
    }

    private static boolean colourRow() {
        for (String name : new String[]{"Default", "Good", "Bad", "Gray", "Story", "Set"}) {
            if (JournalChecks.exact(name) == null) return false;
        }
        return true;
    }

    private static String press(String name) {
        ButtonAPI b = JournalChecks.exact(name);
        if (b == null) return "no button " + name;
        if (!(b.getCustomData() instanceof Runnable action)) return "button " + name + " has no action";
        action.run();
        Tools.rebuild();
        return null;
    }

    private static MultilineTextField colourField() {
        return (MultilineTextField) De.get(De.panel(), "colourField", MultilineTextField.class);
    }

    private static void clearStatus() {
        De.call(De.panel(), "status", MethodType.methodType(void.class, String.class, java.awt.Color.class), "", com.fs.starfarer.api.util.Misc.getGrayColor());
    }

    private static String tone() {
        java.awt.Color c = (java.awt.Color) De.get(De.panel(), "statusColor", java.awt.Color.class);
        if (com.fs.starfarer.api.util.Misc.getHighlightColor().equals(c)) return "yellow";
        if (com.fs.starfarer.api.util.Misc.getNegativeHighlightColor().equals(c)) return "red";
        if (com.fs.starfarer.api.util.Misc.getPositiveHighlightColor().equals(c)) return "green";
        return "gray";
    }

    private static void selectOpening() {
        De.select(JournalChecks.opening());
    }

    private static String script() {
        return String.valueOf(JournalChecks.cell("rules.csv", "de_open", "script"));
    }

    // a script for de_open written outside the game, loaded, and the step run again
    private static void openingScript(String script) {
        String cell = "\"" + script.replace("\"", "\"\"") + "\"";
        String now = JournalChecks.text("rules.csv");
        String head = "de_open,DETestOpen,,";
        int at = now.indexOf(head);
        int end = now.indexOf(",Fixture opening text.", at);
        JournalChecks.write("rules.csv", (now.substring(0, at + head.length()) + cell + now.substring(end)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        RulesReloadPatch.reload(RULES, null, null);
    }

    private static void back() {
        De.click("Go to A", "de_a");
        De.back();
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            JournalChecks.keep();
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
            selectOpening();
            text(OPENING);
            PositionAPI before = (PositionAPI) De.get(field(), "position", PositionAPI.class);
            float h0 = before == null ? -1f : before.getHeight();
            caret(10);
            ctrlH();
            c.note("ctrl+h in opening: marks " + marks() + ", status '" + De.status() + "'");
            c.eq(marks(), "8-15:null", "ctrl+h marks the word at the caret");
            c.expect(colourRow(), "the colour row shows Default, Good, Bad, Gray, Story, Set");
            PositionAPI after = (PositionAPI) De.get(field(), "position", PositionAPI.class);
            c.note("field height " + h0 + " -> " + (after == null ? -1f : after.getHeight()));
            c.expect(after != null && after.getHeight() < h0, "the field gets shorter for the colour row");
            c.frames(2);
        });
        steps.add(c -> c.shot("hl-marked-600"));
        steps.add(c -> {
            caret(10);
            ctrlH();
            c.eq(marks(), "", "ctrl+h again takes the mark off");
            c.expect(!colourRow(), "the colour row goes with the last mark");
            select(8, 20);
            ctrlH();
            c.eq(marks(), "8-20:null", "a selection is marked exactly");
            ctrlH();
            c.eq(marks(), "", "ctrl+h on the selection takes it off");
            select(7, 16);
            ctrlH();
            c.eq(marks(), "8-15:null", "spaces at the selection's ends are trimmed");
            ctrlH();
            text("Line one\nLine two");
            select(5, 13);
            ctrlH();
            c.eq(marks(), "", "a selection over a line break marks nothing");
            text("Ludd, the (Ludd) way.");
            caret(2);
            ctrlH();
            caret(12);
            ctrlH();
            c.note("punctuation: " + marks());
            c.eq(marks(), "0-4:null,11-15:null", "marks skip the comma and the brackets");
            caret(2);
            clearStatus();
            c.eq(press("Bad"), null, "Bad can be pressed");
            c.note("bad on the first: " + marks() + ", status '" + De.status() + "'");
            c.eq(marks(), "0-4:bad,11-15:null", "Bad colours the mark at the caret");
            c.eq(De.status(), "Colour set, Apply keeps it", "status for one mark");
            caret(18);
            c.eq(press("Good"), null, "Good can be pressed");
            c.eq(marks(), "0-4:good,11-15:good", "Good with the caret outside colours all marks");
            c.eq(De.status(), "Colour set for all 2 highlights, Apply keeps it", "status for all marks");
            caret(2);
            Tools.rebuild();
            Tools.type(colourField(), "255,0,255,255");
            c.eq(press("Set"), null, "Set can be pressed");
            c.note("set rgba: " + marks());
            c.expect(marks().startsWith("0-4:255,0,255,255"), "Set takes an rgba colour");
            caret(12);
            Tools.rebuild();
            Tools.type(colourField(), "hegemony");
            c.eq(press("Set"), null, "Set can be pressed again");
            c.expect(marks().endsWith("11-15:hegemony"), "Set takes a faction id");
            caret(2);
            Tools.rebuild();
            c.eq(colourField().getText(), "255,0,255,255", "the colour field shows the colour of the mark at the caret");
            caret(12);
            Tools.rebuild();
            c.eq(colourField().getText(), "hegemony", "moving into the other mark shows its colour");
            c.frames(2);
        });
        steps.add(c -> c.shot("hl-colours-600"));
        steps.add(c -> {
            De.call(field(), "focus", MethodType.methodType(void.class));
            String before = marks();
            ctrl(KEY_Z, 'z');
            String undone = marks();
            ctrl(KEY_Y, 'y');
            c.note("undo/redo: " + before + " -> " + undone + " -> " + marks());
            c.expect(!undone.equals(before), "ctrl+z takes back the last colour");
            c.eq(marks(), before, "ctrl+y does it again");
            text("Ludd way.");
            caret(2);
            ctrlH();
            caret(4);
            type("y");
            c.eq(marks(), "0-5:null", "a letter at a mark's end grows it");
            type(",");
            c.eq(marks(), "0-5:null", "a comma at a mark's end does not");
            select(3, 8);
            send(FakeEvent.key(KEY_DELETE, '\0', false));
            c.note("delete across the edge: '" + field().getText() + "' marks " + marks());
            c.eq(marks(), "0-3:null", "what is left of the mark stays marked");
            text("Ludd and Ludd.");
            clearStatus();
            caret(11);
            ctrlH();
            c.note("second Ludd: '" + De.status() + "' " + tone());
            c.eq(De.status(), "An earlier \"Ludd\" gets the highlight", "marking the second of two words warns");
            ctrlH();
            text(OPENING);
            clearStatus();
            select(8, 12);
            ctrlH();
            c.note("part of a word: '" + De.status() + "' " + tone());
            c.eq(De.status(), "Highlight \"open\" is not a whole word", "marking part of a word warns");
            c.eq(tone(), "yellow", "the warning is yellow");
            ctrlH();
        });

        // apply and save, marks only
        steps.add(c -> {
            text(OPENING);
            caret(10);
            ctrlH();
            press("Bad");
            int before = PendingEdits.size();
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            List<PendingEdits.Edit> edits = PendingEdits.edits();
            List<String> notes = new ArrayList<>();
            for (PendingEdits.Edit e : edits) notes.add(e.rowId() + " " + e.column() + " " + e.note() + " live " + e.live());
            c.note("apply marks only: '" + De.status() + "'; edits " + notes);
            c.eq(PendingEdits.size(), before + 1, "marks only stage one edit");
            c.expect(edits.size() == 1 && "script".equals(edits.get(0).column()) && "highlights".equals(edits.get(0).note()), "the edit is the script's highlights");
            JSONArray journal = JournalChecks.list("edits");
            c.note("journal: " + journal);
            c.expect(journal.toString().contains("highlights"), "the journal keeps the highlights edit");
            c.frames(2);
        });
        steps.add(c -> c.shot("hl-applied"));
        steps.add(c -> {
            long start = System.nanoTime();
            De.save();
            c.note("save highlights: " + String.format("%.1f", (System.nanoTime() - start) / 1e6) + " ms; " + De.status());
            String script = script();
            c.note("de_open script: " + script.replace('\n', '|') + "; notes " + JournalChecks.cell("rules.csv", "de_open", "notes"));
            int colours = script.indexOf("SetTextHighlightColors");
            int words = script.indexOf("SetTextHighlights ");
            c.expect(colours >= 0 && words > colours, "the colour line stands before the words line");
            c.expect(script.contains("opening") && script.contains("bad"), "the lines name the word and colour");
            String notes = String.valueOf(JournalChecks.cell("rules.csv", "de_open", "notes"));
            c.expect(notes.contains("highlights") && !notes.contains("check highlights"), "the review note says highlights");
            c.expect(De.status().contains("loaded"), "Save loads the file");
            back();
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening();
            c.note("after Back: marks " + marks());
            c.eq(marks(), "8-15:bad", "the saved highlight shows as a mark");
            c.frames(2);
        });
        steps.add(c -> c.shot("hl-saved"));

        // text and marks; a colour only change keeps the words line
        steps.add(c -> {
            String wordsLine = script().lines().filter(l -> l.startsWith("SetTextHighlights ")).findFirst().orElse("");
            caret(10);
            press("Good");
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            De.save();
            String now = script().lines().filter(l -> l.startsWith("SetTextHighlights ")).findFirst().orElse("");
            c.note("colour only: words line '" + wordsLine + "' -> '" + now + "'; " + script().replace('\n', '|'));
            c.eq(now, wordsLine, "a colour change keeps the words line byte for byte");
            back();
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening();
            caret(10);
            type("x");
            c.note("typed in the mark: '" + field().getText() + "' " + marks());
            int before = PendingEdits.size();
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            List<String> notes = new ArrayList<>();
            for (PendingEdits.Edit e : PendingEdits.edits()) notes.add(e.column() + " " + e.note());
            c.note("apply text and marks: '" + De.status() + "'; " + notes);
            c.eq(PendingEdits.size(), before + 2, "text and highlights are both staged");
            De.save();
            c.note("after save: text " + JournalChecks.cell("rules.csv", "de_open", "text") + "; script " + script().replace('\n', '|'));
            c.expect(script().contains("SetTextHighlights opxening"), "the words line follows the new word");
            back();
            c.frames(5);
        });

        // locked cases
        steps.add(c -> {
            JournalChecks.restoreFiles(c);
            openingScript("SetTextHighlights opening\nSetTextHighlights text");
            back();
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening();
            clearStatus();
            ctrlH();
            c.note("two lines: '" + De.status() + "' " + tone());
            c.eq(De.status(), "Two highlight lines for this text, use the Advanced view", "two highlight lines lock it");
            c.eq(tone(), "red", "the lock reason is red");
            openingScript("SetTextHighlights opening\nSetTextHighlightColors bad");
            back();
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening();
            clearStatus();
            ctrlH();
            c.note("colour after words: '" + De.status() + "'");
            c.eq(De.status(), "The colour line after the highlights clears them, use the Advanced view", "a colour line after the words locks it");
            openingScript("SetTextHighlights nothere");
            back();
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening();
            clearStatus();
            ctrlH();
            c.note("word not in the text: '" + De.status() + "'");
            c.eq(De.status(), "A highlight word is not in this text, use the Advanced view", "a word not in the text locks it");
            openingScript("SetTextHighlights $playerName");
            back();
            c.frames(5);
        });
        steps.add(c -> {
            selectOpening();
            c.note("token word: text '" + field().getText() + "' marks " + marks());
            JournalChecks.restoreFiles(c);
            back();
            c.frames(5);
        });
        steps.add(c -> {
            int o = JournalChecks.option("Go to A");
            if (o >= 0) De.select(o);
            clearStatus();
            ctrlH();
            c.note("option entry: '" + De.status() + "'");
            c.eq(De.status(), "Highlights are set on the shown text and AddText lines", "an option entry can't be highlighted");
            De.lock(CHECKS, true);
            De.refresh();
            List<String> rows = De.rows();
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).startsWith("Text |")) {
                    De.select(i);
                    break;
                }
            }
            clearStatus();
            ctrlH();
            c.note("locked mod: '" + De.status() + "'");
            c.expect(De.status().contains("locked"), "a locked mod gives its lock reason");
            De.lock(CHECKS, false);
            De.refresh();
        });

        // 360 px and cost
        steps.add(c -> {
            De.lock(CHECKS, false);
            De.refresh();
            selectOpening();
            text("One two three four five six.");
            for (int at : new int[]{1, 5, 9, 15, 20}) {
                caret(at);
                ctrlH();
            }
            c.note("five marks: " + marks());
            long start = System.nanoTime();
            for (int i = 0; i < 20; i++) {
                caret(field().getText().length());
                type("a");
                send(FakeEvent.key(14, '\0', false));
            }
            c.note("keystroke with 5 marks: " + String.format("%.2f", (System.nanoTime() - start) / 1e6 / 40) + " ms");
            caret(1);
            PositionAPIHolder.narrow();
            Tools.rebuild();
            PositionAPI f = (PositionAPI) De.get(field(), "position", PositionAPI.class);
            c.note("360 px: field height " + (f == null ? -1f : f.getHeight()) + ", colour row whole " + colourRow());
            c.expect(colourRow(), "360 px: every colour button is whole");
            c.expect(f != null && f.getHeight() >= 24f, "360 px: the field keeps a line");
            c.frames(2);
        });
        steps.add(c -> c.shot("hl-360"));
        steps.add(c -> {
            PositionAPI r = De.root().getPosition();
            r.setSize(wide, r.getHeight());
            PendingEdits.clear();
            JournalChecks.restoreFiles(c);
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
