package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.ButtonAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;

import java.util.ArrayList;
import java.util.List;

// the Mods tab, locked rows and Copy to my mod; the game itself stays locked so nothing in the install is written
public final class LocksChecks {

    private static final String CHECKS = "live_checks";
    private static final String GUARD = "smoke_fleet_guard";

    private static String copiedId;

    private LocksChecks() {
    }

    private static int text(String part) {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text") && rows.get(i).contains(part)) return i;
        }
        return -1;
    }

    private static int vanillaText() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text") && De.state(i).startsWith("Vanilla")) return i;
        }
        return -1;
    }

    private static int copies() {
        try {
            RulesCsv csv = De.fixtureCsv();
            int id = csv.column("id");
            int count = 0;
            for (RulesCsv.Row row : csv.rows()) {
                if (!row.comment() && copiedId.equals(row.value(id))) count++;
            }
            return count;
        } catch (Exception e) {
            return -1;
        }
    }

    // the copied row's state no longer starts with Vanilla, so find it by id
    private static int copiedRow() {
        for (int i = 0; i < De.rows().size(); i++) {
            if (De.rows().get(i).startsWith("Text") && copiedId != null && copiedId.equals(De.ruleId(i))) return i;
        }
        return -1;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.resetLocks();
            // marked shown so the popup stays out of this group
            De.locks("setWarned", java.lang.invoke.MethodType.methodType(void.class));
            De.lock(null, true);
            c.expect(De.locked(null), "the game's own files are locked for this group");
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            De.view(true);
            // tools opens on Trace; Mods is the fifth tab
            De.set(De.panel(), "tab", int.class, Tools.MODS);
            De.call(De.panel(), "rebuild", java.lang.invoke.MethodType.methodType(void.class));
            c.frames(3);
        });
        steps.add(c -> {
            String all = De.dialogText();
            c.note("tools view: " + all.replace('\n', '|'));
            // tab and mod names sit in area toggles without text; the order is read off locks-tools.png
            c.expect(all.contains("Edits allowed") && all.contains("Rules files"), "Tools shows the Mods tab");
            ButtonAPI box = De.button("ZZ Live Checks");
            c.note("check mod box: " + (box == null ? "not found" : "checked " + box.isChecked()));
            c.expect(!De.locked(CHECKS), "check mod allows edits by default");
            c.shot("locks-tools");
        });
        steps.add(c -> {
            String pressed = De.press("ZZ Live Checks");
            c.note("untick the check mod by its box: " + (pressed == null ? "pressed" : pressed));
            if (pressed != null) {
                De.lock(CHECKS, true);
                De.refresh();
            }
            c.frames(3);
        });
        steps.add(c -> {
            c.expect(De.locked(CHECKS), "check mod is locked");
            c.note("status after lock: " + De.status());
            c.shot("locks-locked");
            De.view(false);
            c.frames(3);
        });
        steps.add(c -> {
            int row = text("Fixture text A");
            c.expect(row >= 0, "step A text is listed");
            if (row < 0) return;
            String reason = De.rows().get(row);
            c.note("locked row: " + reason + " / " + De.state(row));
            c.expect(reason.contains("is locked in the Mods tab"), "a locked mod's row is read only with the reason");
            De.select(row);
            c.frames(3);
        });
        steps.add(c -> {
            ButtonAPI copy = De.button("Copy");
            c.expect(copy != null, "a locked row shows Copy to my mod");
            if (copy != null) c.note("copy button label: '" + copy.getText() + "', width " + copy.getPosition().getWidth());
            c.expect(copy != null && "Copy to my mod".equals(copy.getText()), "Copy to my mod label is not cut off");
            c.expect(De.button("App") == null, "a locked row has no Apply");
            c.shot("locks-copy-button");
            c.eq(De.press("Copy"), null, "Copy to my mod without a target can be pressed");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("no target: " + De.status());
            c.expect(De.status().contains("Go here"), "without a target Copy opens Tools with a hint");
            c.expect(De.dialogText().contains("Edits allowed"), "Tools view is open");
            c.shot("locks-no-target");
            De.target(GUARD);
            De.view(false);
            De.refresh();
            c.frames(3);
        });
        steps.add(c -> {
            int row = text("Fixture text A");
            if (row >= 0) De.select(row);
            c.frames(3);
        });
        steps.add(c -> {
            ButtonAPI copy = De.button("Copy");
            String all = De.dialogText();
            c.expect(copy != null && !copy.isEnabled(), "copy to a mod that loads later is grey");
            c.expect(all.contains("loads before") && all.contains("a copy would not load"), "the strip says why the copy would not load");
            c.shot("locks-copy-blocked");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int row = vanillaText();
            c.expect(row >= 0, "vanilla text row is listed");
            if (row < 0) return;
            copiedId = De.ruleId(row);
            c.note("locked vanilla row " + copiedId + ": " + De.rows().get(row));
            De.select(row);
            c.frames(3);
        });
        steps.add(c -> {
            // the fleet guard mod has no data/campaign folder
            c.eq(De.press("Copy"), null, "copy of a game row to the fleet guard mod can be staged");
            c.note("copy to guard: " + De.status());
            De.save();
            c.note("save into a mod without the folder: " + De.status());
            c.expect(De.status().startsWith("Not saved"), "save refuses a copy into a mod without a rules folder");
            PendingEdits.clear();
            De.lock(CHECKS, false);
            De.target(CHECKS);
            De.refresh();
            c.frames(3);
        });
        steps.add(c -> {
            int row = vanillaText();
            if (row >= 0) De.select(row);
            c.frames(3);
        });
        steps.add(c -> {
            c.eq(De.press("Copy"), null, "copy of a game row to the check mod can be staged");
            c.note("copy to check mod: " + De.status());
            c.shot("locks-copy-staged");
        });
        steps.add(c -> {
            De.save();
            c.note("save copy: " + De.status());
            c.expect(De.status().startsWith("Saved"), "save appends the copy");
            c.eq(PendingEdits.size(), 0, "nothing staged after the copy is saved");
            try {
                RulesCsv csv = De.fixtureCsv();
                String notes = De.cell(csv, copiedId, "notes");
                c.note("copied row notes: " + notes);
                c.expect(csv.row(copiedId) != null, "check mod's rules file holds the copied row");
                c.expect(notes != null && notes.contains("override of Vanilla row, copied "), "copied row notes say where it came from");
            } catch (Exception e) {
                c.expect(false, "check mod rules file reads back: " + e);
            }
            c.shot("locks-copy-saved");
            c.frames(3);
        });
        steps.add(c -> {
            int row = copiedRow();
            String state = row >= 0 ? De.state(row) : "no row";
            c.note("after the copy: " + (row >= 0 ? De.ruleId(row) + ": " : "") + state);
            // since PR 16 Save loads the copy, so the copy runs and the vanilla row is the one not loaded
            c.expect(state.contains("loads after a restart") || state.contains("also in Vanilla, not loaded"), "entry says where the copy stands");
            if (row >= 0) De.select(row);
            String strip = Ui.text(De.root());
            c.expect(strip.contains("loads after a restart") || strip.contains("also in Vanilla, not loaded"), "600 px: the strip shows the whole line");
            c.eq(De.button("Copy"), null, "the saved copy is edited in place, no Copy button");
            c.eq(copies(), 1, "the check mod's rules file holds the copied id once");
            // the index now shows the check mod's row, so no button can stage this; a copy made by hand stands for a target edited outside the game
            if (row >= 0) {
                RuleFiles.Source source = (RuleFiles.Source) De.get(De.entries().get(row), "source", RuleFiles.Source.class);
                PendingEdits.add(new PendingEdits.Copy(source, De.fixtureFile(), java.util.Map.of("id", copiedId)));
            }
            De.save();
            c.note("second copy: " + De.status());
            c.expect(De.status().contains("row " + copiedId + " is already in the file"), "save refuses a row id the target already has");
            c.eq(copies(), 1, "the check mod's rules file still holds the copied id once");
            PendingEdits.clear();
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            De.resetLocks();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
