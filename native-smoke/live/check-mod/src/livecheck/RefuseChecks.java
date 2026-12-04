package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.RuleBasedInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.tracking.ConversationHistory;

import java.util.ArrayList;
import java.util.List;

// back where options change outside the rules: the bar's own plugin and options added from code
public final class RefuseChecks {

    private static final String OUTSIDE = "The options changed outside the rules since the last click";

    private static RuleBasedInteractionDialogPluginImpl rules;

    private RefuseChecks() {
    }

    private static MarketAPI barMarket() {
        MarketAPI fallback = null;
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (market.isHidden() || market.getSize() < 4 || market.getPrimaryEntity() == null || "jangala".equals(market.getId())) continue;
            if (Factions.INDEPENDENT.equals(market.getFactionId())) return market;
            if (fallback == null) fallback = market;
        }
        return fallback;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            EditorPanel.toggle(De.dialog());
            De.dialog().getOptionPanel().addOption("Added from code", "de_outside");
            c.frames(5);
        });
        steps.add(c -> {
            De.back();
            c.eq(De.status(), OUTSIDE, "back is refused after options were added from code");
            c.expect(De.dialog().getOptionPanel().hasOption("de_outside"), "a refused back leaves the dialog as it was");
            c.shot("refused-outside");
        });
        steps.add(c -> {
            De.dialog().dismiss();
            c.frames(5);
        });
        steps.add(c -> {
            MarketAPI market = barMarket();
            c.note("bar market: " + (market == null ? "none" : market.getId()));
            c.expect(market != null && Global.getSector().getCampaignUI().showInteractionDialog(market.getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            InteractionDialogAPI dialog = De.dialog();
            c.expect(dialog != null && dialog.getPlugin() instanceof RuleBasedInteractionDialogPluginImpl, "market dialog runs the rules plugin");
            if (dialog == null) return;
            rules = dialog.getPlugin() instanceof RuleBasedInteractionDialogPluginImpl r ? r : null;
            c.expect(dialog.getOptionPanel().hasOption("marketVisitBar"), "market offers the bar");
            EditorPanel.toggle(dialog);
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.onTop(), "editor stays above the market picture at the opening");
            c.shot("market-opening");
        });
        steps.add(c -> {
            De.click("Visit the bar", "marketVisitBar");
            c.frames(5);
        });
        steps.add(c -> {
            InteractionDialogAPI dialog = De.dialog();
            c.note("plugin in the bar: " + dialog.getPlugin().getClass().getName() + ", back offers " + ConversationHistory.previous(dialog));
            c.note("editor rows in the bar: " + De.rows());
            c.expect(De.onTop(), "editor stays above the market picture in the bar");
            c.shot("bar-open");
        });
        steps.add(c -> {
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            InteractionDialogAPI dialog = De.dialog();
            c.note("back from the bar: " + De.status());
            c.expect(De.status().startsWith("Back to"), "back from the bar right after entering works");
            c.expect(dialog.getPlugin() == rules, "back from the bar gives the dialog its rules plugin again");
            c.expect(dialog.getOptionPanel().hasOption("marketVisitBar"), "back from the bar shows the market options");
            c.shot("bar-back");
        });
        steps.add(c -> {
            De.click("Visit the bar", "marketVisitBar");
            c.frames(5);
        });
        steps.add(c -> {
            // the bar's own plugin takes this click, the rules never see it
            De.dialog().getPlugin().optionSelected("Leave the bar", "barLeave");
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after leaving the bar: plugin " + De.dialog().getPlugin().getClass().getName() + ", back offers " + ConversationHistory.previous(De.dialog()));
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            String status = De.status();
            c.note("back after leaving the bar: " + status);
            c.expect(status.equals(OUTSIDE) || status.startsWith("Back to"), "back after a click the rules did not see is refused or works, no error");
            c.expect(De.dialog().getOptionPanel().hasOptions(), "dialog still has options");
            c.shot("bar-left-back");
        });
        steps.add(c -> {
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
