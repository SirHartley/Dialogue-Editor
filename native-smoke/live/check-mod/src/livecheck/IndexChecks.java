package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.rules.RuleFiles;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

// where each entry comes from: vanilla rows with file and line, a mod row over a vanilla id, a second rules path, a file changed on disk
public final class IndexChecks {

    private static final String SEP = " · ";

    private static byte[] original;

    private IndexChecks() {
    }

    private static int text(String part) {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Text") && rows.get(i).contains(part)) return i;
        }
        return -1;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            MarketAPI market = null;
            for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
                if (!m.isHidden() && m.getSize() >= 4 && m.getPrimaryEntity() != null) {
                    market = m;
                    break;
                }
            }
            c.note("vanilla market: " + (market == null ? "none" : market.getId()));
            c.keepDialog(true);
            c.expect(market != null && Global.getSector().getCampaignUI().showInteractionDialog(market.getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            List<String> rows = De.rows();
            c.note("market rows: " + rows);
            int vanilla = -1;
            for (int i = 0; i < rows.size(); i++) {
                c.note("market row " + De.ruleId(i) + ": " + De.state(i));
                if (vanilla < 0 && rows.get(i).startsWith("Text")) vanilla = i;
            }
            c.expect(vanilla >= 0, "market opening lists a vanilla text row");
            if (vanilla < 0) return;
            String state = De.state(vanilla);
            c.expect(state.contains(SEP + "rules.csv" + SEP + "line "), "vanilla row names its file and line (" + state + ")");
            c.expect(state.endsWith("read only") || state.contains(SEP + "read only"), "vanilla row says read only");
            c.expect(!state.startsWith("Not found"), "the game's rules.csv is found at the relative path");
            c.eq(rows.get(vanilla).substring(rows.get(vanilla).lastIndexOf(" | ") + 3), "Vanilla rows are read only", "vanilla row is read only");
            De.select(vanilla);
            c.frames(3);
        });
        steps.add(c -> {
            ButtonAPI apply = De.button("App");
            c.expect(apply != null && !apply.isEnabled(), "Apply is grey on a vanilla row");
            c.shot("index-vanilla");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Override", "de_over");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.shownText().contains("Fixture override text."), "the mod's row over a vanilla id is the one loaded");
            int row = text("Fixture override text.");
            c.expect(row >= 0, "override text is listed");
            if (row < 0) return;
            String state = De.state(row);
            c.note("override state: " + state);
            c.expect(state.startsWith("ZZ Live Checks" + SEP + "rules.csv" + SEP + "line "), "override names the mod file and line");
            c.expect(state.contains("also in ") && state.contains(", not loaded"), "override says the vanilla copy is not loaded");
            c.expect(De.rows().get(row).endsWith(" | null"), "override row is editable");
            De.select(row);
            c.frames(3);
        });
        steps.add(c -> c.shot("index-override"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Second path", "de_second");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.shownText().contains("Fixture second path text."), "row from the second rules path loads");
            int row = text("Fixture second path text.");
            c.expect(row >= 0, "second path text is listed");
            if (row < 0) return;
            String state = De.state(row);
            c.note("second path state: " + state);
            c.expect(state.startsWith("ZZ Live Checks" + SEP + "de_second.csv" + SEP + "line 2"), "second path row names its own file and line 2");
            c.expect(De.rows().get(row).endsWith(" | null"), "second path row is editable");
            De.select(row);
            c.frames(3);
        });
        steps.add(c -> c.shot("index-second-path"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            try {
                RuleFiles.RuleFile file = De.fixtureFile();
                original = RuleFiles.read(file.path());
                String changed = new String(original, StandardCharsets.UTF_8).replace("Fixture text B.", "Fixture text B changed on disk.");
                RuleFiles.write(file, changed.getBytes(StandardCharsets.UTF_8));
                c.note("changed de_b text in " + file.path());
            } catch (Exception e) {
                c.expect(false, "fixture file can be changed on disk: " + e);
            }
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            De.click("Go to B", "de_b");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            int row = text("Fixture text B.");
            c.expect(row >= 0, "step B text is listed");
            if (row < 0) return;
            String state = De.state(row);
            c.note("changed file state: " + state);
            c.expect(state.contains("file changed since the game loaded it"), "entry says the file changed since the game loaded it");
            De.select(row);
            c.frames(3);
        });
        steps.add(c -> c.shot("index-file-changed"));
        steps.add(c -> {
            try {
                if (original != null) RuleFiles.write(De.fixtureFile(), original);
            } catch (Exception e) {
                c.expect(false, "fixture file restored: " + e);
            }
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
