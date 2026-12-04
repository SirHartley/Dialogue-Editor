package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.listeners.CampaignInputListener;
import dialogueeditor.editor.EditorHotkey;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.rules.RulesCsv;
import dialogueeditor.tracking.ConversationHistory;

import java.util.ArrayList;
import java.util.List;

// the fixture conversation in data/campaign/rules.csv: listing, back, reinit, apply and save with the review note
public final class EditorChecks {

    private EditorChecks() {
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            boolean hotkey = false;
            for (Object l : Global.getSector().getListenerManager().getListeners(CampaignInputListener.class)) hotkey |= l instanceof EditorHotkey;
            c.expect(hotkey, "ctrl+e listener is registered after load");
            c.expect(De.fixtureFile() != null, "fixture rules file of the check mod is among the editor's rules files");
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            InteractionDialogAPI dialog = De.dialog();
            c.expect(dialog != null, "fixture dialog is open");
            c.expect(De.shownText().contains("Fixture opening text."), "opening rule text is shown");
            c.eq(ConversationHistory.previous(dialog), null, "back has no earlier step at the opening");
            EditorPanel.toggle(dialog);
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.panel() != null, "editor opens");
            c.note("editor rows at opening: " + De.rows());
            c.expect(De.find("Fixture opening text.") >= 0, "editor lists the opening text");
            c.expect(De.find("Go to A") >= 0, "editor lists the opening options");
            int opening = De.find("Fixture opening text.");
            c.expect(opening >= 0 && De.rows().get(opening).endsWith(" | null"), "opening text is editable");
            c.shot("editor-opening");
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            c.frames(5);
        });
        steps.add(c -> {
            c.note("editor rows after Go to A: " + De.rows());
            c.expect(De.find("Fixture text A.") >= 0, "editor follows the click to step A by itself");
            c.expect(De.find("Fixture added line in A.") >= 0, "editor lists the AddText line");
            c.expect(De.find("Fixture opening text.") < 0, "editor drops the opening text after the click");
            c.expect(De.find("Go to B") >= 0, "editor lists the step A options");
            c.expect(De.local().getBoolean("$de_a"), "step A set its memory key");
            c.eq(ConversationHistory.previous(De.dialog()), "the opening", "back offers the opening");
            De.click("Go to B", "de_b");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.local().getBoolean("$de_b"), "step B set its memory key");
            c.eq(ConversationHistory.previous(De.dialog()), "\"Go to A\"", "back offers step A");
            c.shot("editor-step-b");
        });
        steps.add(c -> {
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.eq(De.status(), "Back to \"Go to A\"", "back to step A reports it");
            c.expect(!De.local().contains("$de_b"), "back to A unsets the step B key");
            c.expect(De.local().getBoolean("$de_a"), "back to A keeps the step A key");
            c.expect(De.shownText().contains("Fixture text A.") && !De.shownText().contains("Fixture text B."), "back to A shows step A text only");
            c.expect(De.dialog().getOptionPanel().hasOption("de_b"), "back to A shows the step A options");
            c.expect(De.find("Fixture text A.") >= 0, "editor lists step A after back");
            c.shot("editor-back-to-a");
        });
        steps.add(c -> {
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.eq(De.status(), "Back to the opening", "back to the opening reports it");
            c.expect(!De.local().contains("$de_a"), "back to the opening unsets the step A key");
            c.expect(De.shownText().contains("Fixture opening text."), "back to the opening shows the opening text");
            c.expect(De.dialog().getOptionPanel().hasOption("de_a"), "back to the opening shows the opening options");
            c.eq(ConversationHistory.previous(De.dialog()), null, "no back left at the opening");
            De.click("Go to A", "de_a");
            c.frames(3);
        });
        steps.add(c -> {
            De.click("Reinit", "de_reinit");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.local().getBoolean("$de_r"), "reinit click set its memory key");
            c.expect(De.dialog().getOptionPanel().hasOption("de_a"), "reinit shows the opening options again");
            c.note("after reinit back offers " + ConversationHistory.previous(De.dialog()) + ", rows " + De.rows());
            c.expect(ConversationHistory.previous(De.dialog()) != null, "back is offered after a reinit click");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            String status = De.status();
            c.note("back after reinit: " + status + ", previous now " + ConversationHistory.previous(De.dialog()));
            c.expect(status.startsWith("Back to"), "back after a reinit click works (" + status + ")");
            c.expect(De.dialog().getOptionPanel().hasOptions(), "dialog has options after back over a reinit");
            c.shot("editor-back-after-reinit");
        });
        steps.add(c -> {
            if (ConversationHistory.previous(De.dialog()) != null) De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("second back after reinit: " + De.status() + ", local $de_r " + De.local().get("$de_r") + ", $de_a " + De.local().get("$de_a"));
            c.expect(!De.status().startsWith("Error"), "second back after a reinit click does not error");
            // a known state for the edits: opening, then step A
            Global.getSector().getCampaignUI().getCurrentInteractionDialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.panel() == null, "closing the dialog drops the editor");
            c.expect(De.openFixture(), "fixture dialog opens again");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int text = De.find("Fixture text A.");
            c.expect(text >= 0, "step A text is listed for the edit");
            if (text < 0) return;
            De.select(text);
            De.applyText("Fixture text A edited.");
            c.note("apply text: " + De.status());
            c.expect(De.shownText().contains("Fixture text A edited."), "apply changes the shown paragraph");
            int option = De.find("Go to B");
            c.expect(option >= 0, "Go to B option is listed for the edit");
            if (option >= 0) {
                De.select(option);
                De.applyText("Go to B edited");
                c.note("apply option: " + De.status());
            }
            int added = De.find("Fixture added line in A.");
            c.expect(added >= 0, "AddText line is listed for the edit");
            if (added >= 0) {
                De.select(added);
                De.applyText("Fixture added line in A edited.");
                c.note("apply AddText: " + De.status());
            }
            c.eq(PendingEdits.size(), 3, "three edits are staged");
            c.shot("editor-applied");
        });
        steps.add(c -> {
            c.frames(3);
        });
        steps.add(c -> {
            De.save();
            c.note("save: " + De.status());
            c.eq(PendingEdits.size(), 0, "save leaves nothing staged");
            try {
                RulesCsv csv = De.fixtureCsv();
                c.eq(De.cell(csv, "de_a", "text"), "Fixture text A edited.", "saved text cell");
                c.expect(String.valueOf(De.cell(csv, "de_a", "options")).contains("de_b:Go to B edited"), "saved option label");
                c.expect(String.valueOf(De.cell(csv, "de_a", "script")).contains("AddText \"Fixture added line in A edited.\""), "saved AddText argument");
                String notes = De.cell(csv, "de_a", "notes");
                c.note("saved notes cell: " + notes);
                c.expect(notes != null && notes.contains("edited ingame - for review - changes: "), "saved row has the review note");
                c.eq(De.cell(csv, "de_b", "text"), "Fixture text B.", "rows not edited stay as they were");
                c.eq(De.cell(csv, "de_b", "notes"), "", "rows not edited get no note");
            } catch (Exception e) {
                c.expect(false, "fixture rules file reads back after save: " + e);
            }
            c.shot("editor-saved");
        });
        steps.add(c -> {
            c.frames(3);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.expect(De.panel() == null, "toggle closes the editor");
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
