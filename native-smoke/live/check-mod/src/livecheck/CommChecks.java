package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.tracking.ConversationHistory;

import java.util.ArrayList;
import java.util.List;

// back inside a fleet comm link, where the fleet dialog drives an embedded rules plugin, and after cutting the link
public final class CommChecks {

    private static CampaignFleetAPI fleet;
    private static PersonAPI commander;

    private CommChecks() {
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            CampaignFleetAPI player = Global.getSector().getPlayerFleet();
            fleet = Global.getFactory().createEmptyFleet(Factions.INDEPENDENT, "Fixture fleet", true);
            fleet.getFleetData().addFleetMember(Global.getFactory().createFleetMember(FleetMemberType.SHIP, "lasher_CS"));
            commander = Global.getSector().getFaction(Factions.INDEPENDENT).createRandomPerson();
            fleet.setCommander(commander);
            fleet.getFlagship().setCaptain(commander);
            fleet.getMemoryWithoutUpdate().set("$de_fixture", true);
            player.getContainingLocation().spawnFleet(player, 60f, 60f, fleet);
            c.keepDialog(true);
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(fleet), "fleet dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            InteractionDialogAPI dialog = De.dialog();
            c.expect(dialog != null && dialog.getPlugin() instanceof FleetInteractionDialogPluginImpl, "fleet dialog runs the fleet interaction plugin");
            if (dialog == null) return;
            dialog.getPlugin().optionSelected("Open a comm link", FleetInteractionDialogPluginImpl.OptionId.OPEN_COMM);
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(FleetInteractionDialogPluginImpl.inConversation, "comm link is open");
            c.expect(De.shownText().contains("Fixture comm hello."), "fixture comm greeting is shown");
            EditorPanel.toggle(De.dialog());
            De.click("Comm one", "de_c1");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.local().getBoolean("$de_c1"), "comm step one set its key");
            c.note("back after the first comm click offers " + ConversationHistory.previous(De.dialog()));
            De.click("Comm two", "de_c2");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.local().getBoolean("$de_c2"), "comm step two set its key");
            c.eq(ConversationHistory.previous(De.dialog()), "\"Comm one\"", "back offers comm step one");
            c.note("editor rows in comm step two: " + De.rows());
            c.expect(De.find("Fixture comm two.") >= 0, "editor lists the comm step text");
            c.shot("comm-step-two");
        });
        steps.add(c -> {
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.eq(De.status(), "Back to \"Comm one\"", "back works inside a fleet comm link");
            c.expect(!De.local().contains("$de_c2"), "back unsets the comm step two key");
            c.expect(De.local().getBoolean("$de_c1"), "back keeps the comm step one key");
            c.expect(De.dialog().getOptionPanel().hasOption("de_c2"), "comm step one options are back");
            c.expect(De.dialog().getInteractionTarget().getActivePerson() == commander, "active person is the fleet commander after back");
            c.expect(FleetInteractionDialogPluginImpl.inConversation, "comm link stays open after back");
            c.shot("comm-back");
        });
        steps.add(c -> {
            De.click("Cut the comm link", "cutCommLink");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(!FleetInteractionDialogPluginImpl.inConversation, "cutting the comm link ends the conversation");
            c.expect(De.onTop(), "editor stays above the fleet display after cutting the comm link");
            c.shot("comm-cut");
        });
        steps.add(c -> {
            c.note("after cut back offers " + ConversationHistory.previous(De.dialog()));
            c.expect(ConversationHistory.previous(De.dialog()) != null, "back is offered after cutting the comm link");
            De.back();
            c.frames(5);
        });
        steps.add(c -> {
            c.note("back after cut: " + De.status());
            c.expect(De.status().startsWith("Back to"), "back after cutting the comm link works");
            c.expect(FleetInteractionDialogPluginImpl.inConversation, "back after cut reopens the conversation");
            c.expect(De.dialog().getOptionPanel().hasOption("de_c2"), "conversation options are back after cut");
            De.click("Comm two", "de_c2");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.local().getBoolean("$de_c2"), "conversation options answer after back over a cut");
            c.expect(De.shownText().contains("Fixture comm two."), "comm step two shows again after back over a cut");
            c.shot("comm-after-cut");
        });
        steps.add(c -> {
            De.click("Cut the comm link", "cutCommLink");
            c.frames(3);
        });
        steps.add(c -> {
            InteractionDialogAPI dialog = De.dialog();
            if (dialog != null) dialog.dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        steps.add(c -> {
            if (fleet != null) fleet.despawn();
            c.expect(De.panel() == null, "closing the fleet dialog drops the editor");
        });
        return steps;
    }
}
