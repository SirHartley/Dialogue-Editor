package livecheck;

import com.fs.starfarer.api.Global;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;

import java.lang.invoke.MethodType;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

// an Advanced edit on a vanilla row writes the install's own rules.csv and loads it; the group keeps the file's bytes and writes them back itself at the end
public final class AdvancedVanillaChecks {

    private static final String MARK = " Advanced smoke edit.";

    private static String rowId;
    private static byte[] original;

    private AdvancedVanillaChecks() {
    }

    private static RulesCsv game() throws java.io.IOException {
        return RulesCsv.parse(RuleFiles.read(Paths.get("data/campaign/rules.csv")));
    }

    private static RuleFiles.RuleFile vanillaFile() {
        for (RuleFiles.RuleFile f : RuleFiles.files()) {
            if (f.vanilla() && f.relative().equals("data/campaign/rules.csv")) return f;
        }
        return null;
    }

    private static boolean vanilla(Object row) {
        RuleFiles.Source s = (RuleFiles.Source) De.get(row, "source", RuleFiles.Source.class);
        return s != null && s.file().vanilla();
    }

    private static String cell(Object row, String column) {
        return (String) De.call(row, "cell", MethodType.methodType(String.class, String.class), column);
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            try {
                original = RuleFiles.read(Paths.get("data/campaign/rules.csv"));
                c.note("kept the game's rules.csv: " + original.length + " bytes");
            } catch (Exception e) {
                original = null;
                c.expect(false, "the game's rules.csv reads before the edit: " + e);
            }
            c.expect(vanillaFile() != null, "the game's rules.csv is a known rules file");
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
            AdvancedChecks.advanced(true);
            Object pick = null;
            for (Object row : AdvancedChecks.rows()) {
                String text = cell(row, "text");
                // the shown text has its tokens filled in, so the cell is not compared with it
                if (pick == null && vanilla(row) && text != null && !text.trim().isEmpty() && !text.contains("\nOR\n")) pick = row;
            }
            c.expect(pick != null, "a vanilla row with shown text is listed in Advanced");
            if (pick == null || original == null) return;
            rowId = cell(pick, "id").trim();
            c.expect(AdvancedChecks.pick(rowId), "the vanilla row can be picked");
            String text = AdvancedChecks.field("text").getText();
            c.note("vanilla row " + rowId + ", text: " + text.replace('\n', '|'));
            Tools.type(AdvancedChecks.field("text"), text + MARK);
            De.call(AdvancedChecks.adv(), "apply", MethodType.methodType(void.class));
            Tools.rebuild();
            c.note("apply: " + De.status());
            c.eq(PendingEdits.size(), 1, "one vanilla edit is staged");
            long start = System.nanoTime();
            De.save();
            double ms = (System.nanoTime() - start) / 1e6;
            c.note("save: " + String.format("%.1f", ms) + " ms; " + De.status());
            c.expect(De.status().startsWith("Saved 1 row and loaded it."), "save writes and loads the game's rules.csv");
            try {
                RulesCsv csv = game();
                String saved = De.cell(csv, rowId, "text");
                String notes = De.cell(csv, rowId, "notes");
                c.note("saved text: " + (saved == null ? null : saved.replace('\n', '|')));
                c.note("saved notes: " + notes);
                c.expect(saved != null && saved.contains(MARK.trim()), "the game's file holds the edit");
                c.expect(notes != null && notes.contains("edited ingame - for review - changes: "), "the vanilla row gets the review note");
            } catch (Exception e) {
                c.expect(false, "the game's rules.csv reads back: " + e);
            }
            c.frames(2);
        });
        steps.add(c -> c.shot("adv-vanilla-saved"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens again");
            c.frames(20);
        });
        steps.add(c -> {
            c.note("market text after the load: " + De.shownText().replace('\n', '|'));
            c.expect(De.shownText().contains(MARK.trim()), "the loaded vanilla edit shows in the next dialog");
            De.dialog().dismiss();
            PendingEdits.clear();
            c.keepDialog(false);
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(original != null, "the kept bytes are there to restore");
            if (original == null) return;
            try {
                RuleFiles.write(vanillaFile(), original);
                byte[] now = RuleFiles.read(Paths.get("data/campaign/rules.csv"));
                c.eq(now.length, original.length, "restored size");
                c.expect(java.util.Arrays.equals(now, original), "the game's rules.csv is byte for byte the original again");
            } catch (Exception e) {
                c.expect(false, "RESTORE FAILED, put the game's rules.csv back by hand: " + e);
            }
            try {
                dialogueeditor.tracking.RulesReloadPatch.reload("data/campaign/rules.csv", null, null);
                c.note("game rules loaded again from the restored file");
            } catch (RuntimeException e) {
                c.note("reload after restore: " + e.getMessage());
            }
        });
        return steps;
    }
}
