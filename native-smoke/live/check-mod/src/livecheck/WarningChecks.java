package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;

import java.util.ArrayList;
import java.util.List;

// the vanilla warning popup: once per install, the first time an open editor lists a vanilla row
public final class WarningChecks {

    private static final String POPUP = "You are trying to edit a vanilla dialogue rule";

    private WarningChecks() {
    }

    static MarketAPI market() {
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (!m.isHidden() && m.getSize() >= 4 && m.getPrimaryEntity() != null) return m;
        }
        return null;
    }

    private static int vanillaText() {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text") && De.state(i).startsWith("Vanilla")) return i;
        }
        return -1;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.resetLocks();
            c.expect(!De.warned(), "fresh locks file: warning not shown yet");
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(!De.warned(), "no warning while the editor lists only mod rows");
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            MarketAPI market = market();
            c.expect(market != null && Global.getSector().getCampaignUI().showInteractionDialog(market.getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(15);
        });
        steps.add(c -> {
            c.expect(De.warned(), "listing a vanilla row marks the warning as shown");
            c.note("warning text under the dialog: " + De.dialogText().contains(POPUP));
            c.expect(De.warningShowing(), "vanilla warning popup is showing");
            c.expect(!De.onTop(), "the editor stays under the popup");
            c.expect(Global.getSettings().fileExistsInCommon("dialogueeditor_locks.json"), "locks file is written to saves/common");
            c.shot("vanilla-warning");
        });
        steps.add(c -> c.key("ENTER"));
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.expect(!De.warningShowing(), "enter closes the vanilla warning");
            c.expect(De.panel() != null, "editor is still open after the warning");
            c.expect(De.onTop(), "editor is back on top after enter");
            int row = vanillaText();
            c.expect(row >= 0, "vanilla text row is listed");
            if (row >= 0) {
                c.note("vanilla row: " + De.rows().get(row) + " / " + De.state(row));
                c.expect(De.rows().get(row).endsWith(" | null"), "vanilla rows are editable by default");
                De.select(row);
            }
            c.frames(3);
        });
        steps.add(c -> {
            c.expect(De.button("App") != null && De.button("App").isEnabled(), "Apply is live on a vanilla row");
            c.shot("vanilla-warning-closed");
        });
        steps.add(c -> {
            De.showWarning();
            c.frames(10);
        });
        steps.add(c -> {
            c.expect(De.warningShowing(), "the popup shows again when asked");
            c.expect(!De.onTop(), "the editor stays under the popup again");
            c.shot("vanilla-warning-again");
        });
        steps.add(c -> c.key("ESCAPE"));
        steps.add(c -> c.frames(15));
        steps.add(c -> {
            c.expect(!De.warningShowing(), "esc closes the vanilla warning");
            c.expect(De.dialog() != null, "esc on the popup leaves the dialog open");
            c.expect(De.panel() != null, "esc on the popup leaves the editor open");
            if (De.dialog() == null || De.panel() == null) return;
            c.expect(De.onTop(), "editor is back on top after esc");
            int row = vanillaText();
            if (row >= 0) De.select(row);
            c.expect(De.button("App") != null && De.button("App").isEnabled(), "Apply is live after esc");
            c.shot("vanilla-warning-esc");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(market().getPrimaryEntity()), "market dialog opens again");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(15);
        });
        steps.add(c -> {
            c.expect(!De.dialogText().contains(POPUP), "the warning shows only once");
            c.shot("vanilla-warning-once");
        });
        steps.add(c -> {
            // nothing of the install is written by this run unless a group asks for it
            PendingEdits.clear();
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
