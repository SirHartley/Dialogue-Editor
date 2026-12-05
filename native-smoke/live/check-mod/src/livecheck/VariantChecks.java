package livecheck;

import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;
import dialogueeditor.tracking.DialogueTracker;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// text variants unfold in the entry list: numbered rows, Add variant, edit, add, remove, save with the review note, locks, Back, 360 px
public final class VariantChecks {

    private static final String[] ORIGINAL = {"Variant one.", "Variant two.", "Variant three."};

    private static byte[] file;
    private static List<String> expected;
    private static int edited;
    private static int removed;

    private VariantChecks() {
    }

    private static int textRow() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text") && "de_var".equals(De.ruleId(i)) && !De.entries().get(i).getClass().getSimpleName().equals("VariantEntry")) return i;
        }
        return -1;
    }

    private static List<Integer> variantRows() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < De.entries().size(); i++) {
            if (De.entries().get(i).getClass().getSimpleName().equals("VariantEntry")) out.add(i);
        }
        return out;
    }

    private static int addRow() {
        List<String> rows = De.rows();
        for (int i : variantRows()) {
            if (rows.get(i).contains("Add variant")) return i;
        }
        return -1;
    }

    private static double fold(int row) {
        Object entry = De.entries().get(row);
        long start = System.nanoTime();
        De.call(De.panel(), "fold", MethodType.methodType(void.class, De.editorClass("TextEntry")), entry);
        return (System.nanoTime() - start) / 1e6;
    }

    private static RuleAPI rule() {
        return DialogueTracker.rule("de_var");
    }

    private static int selected() {
        return (Integer) De.get(De.panel(), "selected", int.class);
    }

    private static void selectRow(int i) {
        De.select(i);
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            try {
                file = RuleFiles.read(De.fixtureFile().path());
            } catch (Exception e) {
                c.expect(false, "fixture file reads: " + e);
            }
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Variants", "de_var");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int t = textRow();
            c.note("rows: " + De.rows());
            c.expect(t >= 0, "the variant text is listed");
            if (t < 0) return;
            c.expect(De.rows().get(t).startsWith("Text ") && De.rows().get(t).contains("/3"), "its kind reads Text k/3");
            c.expect(variantRows().isEmpty(), "folded shut at first");
            double ms = fold(t);
            c.note("unfold: " + String.format("%.2f", ms) + " ms; rows " + De.rows());
            c.eq(variantRows().size(), 3, "unfolded: two other variants and Add variant");
            c.expect(addRow() == variantRows().get(variantRows().size() - 1), "Add variant is the last row under the text");
            c.near((Float) De.get(De.panel(), "listOffset", float.class), textRow() * 26f, 0.5f, "the text's row goes to the top");
            c.frames(3);
        });
        steps.add(c -> c.shot("variants-open"));
        steps.add(c -> {
            selectRow(variantRows().get(0));
            int t = textRow();
            double ms = fold(t);
            c.note("fold shut: " + String.format("%.2f", ms) + " ms");
            c.expect(variantRows().isEmpty(), "a second click folds shut");
            c.eq(selected(), textRow(), "a selected variant row passes the selection to its text");
            fold(textRow());
            int first = variantRows().get(0);
            edited = Integer.parseInt(De.rows().get(first).split(" \\| ")[0].trim()) - 1;
            selectRow(first);
            De.applyText("Variant edited.");
            c.note("edit variant " + (edited + 1) + ": " + De.status());
            c.expect(De.status().startsWith("Applied"), "apply on a variant row");
            c.eq(rule().getText().get(edited), "Variant edited.", "the game uses the edited variant");
            c.expect(De.rows().get(selected()).contains("Variant edited."), "the row shows the new text and stays selected");
            expected = new ArrayList<>(List.of(ORIGINAL));
            expected.set(edited, "Variant edited.");
        });
        steps.add(c -> {
            selectRow(addRow());
            De.applyText("");
            c.eq(De.status(), "Type the text of the new variant first", "an empty new variant is refused");
            selectRow(addRow());
            De.applyText("Variant four.");
            c.note("add: " + De.status() + "; rows " + De.rows());
            c.eq(rule().getText().size(), 4, "the game has one more variant");
            c.expect(De.rows().get(textRow()).contains("/4"), "the text's kind reads /4");
            c.expect(De.rows().get(selected()).contains("Variant four.") && selected() == addRow() - 1, "the new row sits above Add variant and is selected");
            expected.add("Variant four.");
        });
        steps.add(c -> {
            int row = -1;
            for (int i : variantRows()) {
                String r = De.rows().get(i);
                if (!r.contains("Variant edited.") && !r.contains("Variant four.") && !r.contains("Add variant")) row = i;
            }
            c.expect(row >= 0, "an untouched variant row is listed");
            if (row < 0) return;
            removed = Integer.parseInt(De.rows().get(row).split(" \\| ")[0].trim()) - 1;
            selectRow(row);
            De.applyText("");
            c.note("remove variant " + (removed + 1) + ": " + De.status() + "; rows " + De.rows());
            c.eq(rule().getText().size(), 3, "emptying a variant removes it");
            c.expect(De.rows().get(textRow()).contains("/3"), "the text's kind reads /3 again");
            expected.remove(removed);
            int pending = PendingEdits.size();
            selectRow(variantRows().get(0));
            De.applyText("a\nOR\nb");
            c.note("OR line: " + De.status());
            c.expect(De.status().contains("A line with only OR"), "a line with only OR is refused");
            c.eq(PendingEdits.size(), pending, "nothing is staged for it");
        });
        steps.add(c -> {
            De.save();
            c.note("save: " + De.status());
            c.expect(De.status().startsWith("Saved"), "save writes the variants");
            try {
                RulesCsv csv = De.fixtureCsv();
                String text = De.cell(csv, "de_var", "text").replace("\r", "");
                String notes = De.cell(csv, "de_var", "notes");
                c.note("cell: " + text.replace('\n', '|') + "; notes: " + notes);
                c.eq(text, String.join("\nOR\n", expected), "the cell holds the variants in order");
                c.expect(notes.contains("text variant " + (edited + 1)) && notes.contains("text variant 4 added") && notes.contains("text variant " + (removed + 1) + " removed"),
                        "the review note names the edit, the added and the removed variant");
            } catch (Exception e) {
                c.expect(false, "fixture file reads back: " + e);
            }
        });
        steps.add(c -> {
            De.lock(De.CHECK_MOD, true);
            De.refresh();
            int t = textRow();
            if (t >= 0 && variantRows().isEmpty()) fold(t);
            c.note("locked rows: " + De.rows());
            boolean grey = !variantRows().isEmpty();
            for (int i : variantRows()) grey &= !De.rows().get(i).endsWith(" | null");
            c.expect(grey, "variant rows of a locked mod are read only");
            c.eq(addRow(), -1, "no Add variant row on a locked mod");
            if (t >= 0) De.select(textRow());
            c.expect(De.button("Copy") != null, "the strip offers Copy to my mod");
            c.frames(3);
        });
        steps.add(c -> c.shot("variants-locked"));
        steps.add(c -> {
            De.lock(De.CHECK_MOD, false);
            De.refresh();
            int t = textRow();
            if (t >= 0 && variantRows().isEmpty()) fold(t);
            int pick = textRow();
            De.select(pick);
            int before = variantRows().size();
            De.applyText("Shown variant edited.");
            c.note("edit shown variant: " + De.status() + "; rows " + De.rows());
            c.expect(De.shownText().contains("Shown variant edited."), "editing the shown variant changes the paragraph");
            c.eq(variantRows().size(), before, "the variant rows stay");
            PendingEdits.clear();
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after back: " + De.status() + "; rows " + De.rows());
            c.expect(variantRows().isEmpty(), "back folds every text shut");
            De.click("Variants", "de_var");
            c.frames(5);
        });
        steps.add(c -> {
            PositionAPIHolder.narrow();
            De.view(false);
            int t = textRow();
            if (t >= 0) fold(t);
            c.frames(3);
        });
        steps.add(c -> {
            c.note("360 px rows: " + De.rows());
            c.shot("variants-360");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            try {
                if (file != null) RuleFiles.write(De.fixtureFile(), file);
            } catch (Exception e) {
                c.expect(false, "fixture file restored: " + e);
            }
            if (rule() != null) {
                rule().getText().clear();
                rule().getText().addAll(List.of(ORIGINAL));
            }
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
