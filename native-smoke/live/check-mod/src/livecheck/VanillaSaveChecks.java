package livecheck;

import com.fs.starfarer.api.Global;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

// save on a vanilla row writes the install's own rules.csv; the runner backs the file up before and restores it after
public final class VanillaSaveChecks {

    private static final String MARK = " Smoke edit.";

    private static String rowId;
    private static String before;

    private VanillaSaveChecks() {
    }

    private static RulesCsv game() throws java.io.IOException {
        return RulesCsv.parse(RuleFiles.read(Paths.get("data/campaign/rules.csv")));
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            c.expect(!De.locked(null), "the game's files are not locked");
            c.keepDialog(true);
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            List<String> rows = De.rows();
            int row = -1;
            for (int i = 0; i < rows.size() && row < 0; i++) {
                if (rows.get(i).startsWith("Text") && De.state(i).startsWith("Vanilla")) row = i;
            }
            c.expect(row >= 0, "vanilla text row is listed");
            if (row < 0) return;
            rowId = De.ruleId(row);
            try {
                before = De.cell(game(), rowId, "text");
            } catch (Exception e) {
                c.expect(false, "the game's rules.csv reads: " + e);
                return;
            }
            c.note("vanilla row " + rowId + " at " + De.state(row) + ", text: " + before);
            De.select(row);
            De.applyText(((String) De.call(De.entries().get(row), "text", java.lang.invoke.MethodType.methodType(String.class))) + MARK);
            c.note("apply: " + De.status());
            c.eq(PendingEdits.size(), 1, "one vanilla edit is staged");
            c.frames(3);
        });
        steps.add(c -> {
            De.save();
            c.note("save: " + De.status());
            c.expect(De.status().startsWith("Saved"), "save writes the game's rules.csv");
            try {
                RulesCsv csv = game();
                String text = De.cell(csv, rowId, "text");
                String notes = De.cell(csv, rowId, "notes");
                c.note("saved text: " + text);
                c.note("saved notes: " + notes);
                c.expect(text != null && text.contains(MARK.trim()), "the game's file holds the edit");
                c.expect(notes != null && notes.contains("edited ingame - for review - changes: "), "the vanilla row gets the review note");
            } catch (Exception e) {
                c.expect(false, "the game's rules.csv reads back: " + e);
            }
            c.shot("vanilla-saved");
        });
        steps.add(c -> {
            int row = -1;
            List<String> rows = De.rows();
            for (int i = 0; i < rows.size() && row < 0; i++) if (rowId.equals(De.ruleId(i))) row = i;
            c.note("after save: " + (row >= 0 ? De.state(row) : "row not listed"));
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
