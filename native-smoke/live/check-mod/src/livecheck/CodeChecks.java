package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.EngagementResultAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.tracking.DialogueTracker;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// PR 22: paragraphs java code adds are listed as read only Code entries naming the code
public final class CodeChecks {

    private static final String LONG = "Java paragraph two  with double spaces.";

    private static CampaignFleetAPI fleet;
    private static String initError;
    private static float wide;

    private CodeChecks() {
    }

    // a java dialog: two paragraphs, a commodity gain line, an option that clears the panel
    private static final class Plugin implements InteractionDialogPlugin {

        private InteractionDialogAPI dialog;

        public void init(InteractionDialogAPI dialog) {
            this.dialog = dialog;
            TextPanelAPI text = dialog.getTextPanel();
            text.addPara("Java paragraph one.");
            text.addPara(LONG);
            try {
                AddRemoveCommodity.addCommodityGainText(Commodities.SUPPLIES, 5, text);
            } catch (RuntimeException e) {
                initError = String.valueOf(e);
            }
            dialog.getOptionPanel().addOption("Clear", "clear");
            dialog.getOptionPanel().addOption("Many", "many");
            dialog.getOptionPanel().addOption("Leave", "leave");
        }

        public void optionSelected(String label, Object data) {
            if ("clear".equals(data)) {
                dialog.getTextPanel().clear();
                dialog.getTextPanel().addPara("After the clear.");
            } else if ("many".equals(data)) {
                for (int i = 0; i < 200; i++) dialog.getTextPanel().addPara("Many " + i + ".");
            } else {
                dialog.dismiss();
            }
        }

        public void optionMousedOver(String label, Object data) {
        }

        public void advance(float amount) {
        }

        public void backFromEngagement(EngagementResultAPI result) {
        }

        public Object getContext() {
            return null;
        }

        public Map<String, MemoryAPI> getMemoryMap() {
            return null;
        }
    }

    private static List<String> code() {
        List<String> out = new ArrayList<>();
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Code |")) out.add(De.ruleId(i) + " = " + rows.get(i));
        }
        return out;
    }

    private static int code(String part) {
        List<String> rows = De.rows();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).startsWith("Code |") && rows.get(i).contains(part)) return i;
        }
        return -1;
    }

    private static String source(int i) {
        return (String) De.call(De.entries().get(i), "source", MethodType.methodType(String.class));
    }

    private static ButtonAPI exact(String text) {
        for (ButtonAPI b : De.buttons(De.root())) {
            if (text.equals(b.getText())) return b;
        }
        return null;
    }

    private static boolean labelWith(String start) {
        return Tools.text().lines().anyMatch(l -> l.startsWith(start));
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
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("fixture rows: " + De.rows());
            c.eq(code(), List.of(), "rule text and option rows are not listed as Code");
            De.click("Go to A", "de_a");
            c.note("step A rows: " + De.rows());
            c.eq(code(), List.of(), "no Code entries in a rules step");
            EditorPanel.toggle(De.dialog());
            c.frames(3);
        });
        steps.add(c -> {
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.note("before the java dialog: dialog " + De.dialog() + ", showing " + Global.getSector().getCampaignUI().isShowingDialog());
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
        });
        steps.add(c -> {
            c.note("java dialog opens with dialog " + De.dialog() + ", showing " + Global.getSector().getCampaignUI().isShowingDialog());
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(new Plugin(), De.fixtureTarget()), "java dialog opens");
            c.note("init error: " + initError);
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            wide = De.root().getPosition().getWidth();
            List<String> rows = De.rows();
            c.note("java dialog rows: " + rows + "; code ids " + code());
            int one = code("Java paragraph one.");
            int two = code("Java paragraph two");
            int gain = code("upplies");
            c.expect(one >= 0 && two > one, "both java paragraphs are Code entries in shown order");
            c.expect(gain > two, "the gain line is a Code entry after them");
            if (one >= 0) {
                c.note("one: id " + De.ruleId(one) + ", source " + source(one) + ", state " + De.state(one));
                c.expect(De.ruleId(one).startsWith("CodeChecks$Plugin.init line "), "line 1 names class, method and line");
                c.eq(source(one), "CodeChecks$Plugin", "the source column is the class");
                c.expect(De.state(one).contains("Added by Java code, not by a rules row"), "line 2 says Java code added it");
                @SuppressWarnings("unchecked")
                List<String> callers = (List<String>) De.call(De.entries().get(one), "callers", MethodType.methodType(List.class));
                c.note("callers of one: " + callers);
                c.expect(callers.size() >= 1 && callers.size() <= 3, "1 to 3 callers for the tooltip");
                De.select(one);
            }
            if (gain >= 0) {
                c.note("gain: id " + De.ruleId(gain) + ", source " + source(gain));
                c.expect(De.ruleId(gain).startsWith("AddRemoveCommodity."), "the gain line names AddRemoveCommodity");
            }
            ButtonAPI apply = exact("Apply");
            c.note("Apply on a Code entry: " + (apply == null ? "none" : "enabled " + apply.isEnabled()));
            c.expect(apply == null || !apply.isEnabled() || !(apply.getCustomData() instanceof Runnable), "Apply does nothing on a Code entry");
            int pending = dialogueeditor.editor.PendingEdits.size();
            De.call(De.panel(), "apply", MethodType.methodType(void.class));
            c.note("apply on Code: " + De.status());
            c.eq(dialogueeditor.editor.PendingEdits.size(), pending, "nothing is staged from a Code entry");
            c.frames(2);
        });
        steps.add(c -> c.shot("code-600"));
        steps.add(c -> {
            int two = code("Java paragraph two");
            if (two >= 0) De.select(two);
            De.call(De.panel(), "status", MethodType.methodType(void.class, String.class, java.awt.Color.class), "", com.fs.starfarer.api.util.Misc.getGrayColor());
            De.call(De.panel(), "warnField", MethodType.methodType(void.class));
            c.note("Code entry with double spaces: status '" + De.status() + "', warning " + De.get(De.panel(), "fieldWarning", String.class));
            c.eq(De.get(De.panel(), "fieldWarning", String.class), null, "no text warning on a Code entry");
            int gain = code("upplies");
            if (gain >= 0) De.select(gain);
            PositionAPIHolder.narrow();
            Tools.rebuild();
            String all = Tools.text();
            c.note("360 px text: " + all.replace('\n', '|'));
            c.expect(!all.contains("CodeChecks$Plugin\n"), "360 px: no source column");
            if (gain >= 0) c.note("360 px: line 1 whole " + labelWith(De.ruleId(gain)) + " for " + De.ruleId(gain));
            c.frames(2);
        });
        steps.add(c -> c.shot("code-360"));
        steps.add(c -> {
            com.fs.starfarer.api.ui.PositionAPI r = De.root().getPosition();
            r.setSize(wide, r.getHeight());
            Tools.rebuild();
            long start = System.nanoTime();
            De.dialog().getPlugin().optionSelected("Clear", "clear");
            c.note("clear option: " + String.format("%.1f", (System.nanoTime() - start) / 1e6) + " ms");
            c.frames(5);
        });
        steps.add(c -> {
            c.note("after clear: " + code());
            c.eq(code("Java paragraph one."), -1, "clear drops the earlier Code entries");
            c.expect(code("After the clear.") >= 0, "text after the clear is listed");
            long start = System.nanoTime();
            De.dialog().getPlugin().optionSelected("Many", "many");
            double ms = (System.nanoTime() - start) / 1e6;
            c.note("200 java paragraphs with the patch: " + String.format("%.1f", ms) + " ms, " + String.format("%.3f", ms / 200) + " ms each");
            TextPanelAPI panel = De.dialog().getTextPanel();
            LabelAPI label = panel.addPara("Timing label.");
            start = System.nanoTime();
            for (int i = 0; i < 200; i++) DialogueTracker.codeText(panel, label);
            c.note("DialogueTracker.codeText alone: " + String.format("%.3f", (System.nanoTime() - start) / 1e6 / 200) + " ms each");
            c.frames(5);
        });
        steps.add(c -> {
            Tools.rebuild();
            c.note("rows after 200 paragraphs: " + De.rows().size());
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.frames(10);
        });

        // fleet encounter
        steps.add(c -> {
            CampaignFleetAPI player = Global.getSector().getPlayerFleet();
            fleet = Global.getFactory().createEmptyFleet(Factions.INDEPENDENT, "Code fleet", true);
            fleet.getFleetData().addFleetMember(Global.getFactory().createFleetMember(FleetMemberType.SHIP, "lasher_CS"));
            player.getContainingLocation().spawnFleet(player, 60f, 60f, fleet);
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(fleet), "fleet dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("fleet dialog rows: " + De.rows() + "; code " + code());
            c.expect(!code().isEmpty(), "the fleet encounter lists Code entries");
            c.expect(code().stream().anyMatch(s -> s.contains("FleetInteractionDialogPluginImpl") || s.contains("FleetEncounterContext")), "a Code entry names the fleet interaction code");
            c.frames(2);
        });
        steps.add(c -> c.shot("code-fleet"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            if (fleet != null) fleet.despawn();
            c.frames(10);
        });

        // market
        steps.add(c -> {
            c.expect(WarningChecks.market() != null && Global.getSector().getCampaignUI().showInteractionDialog(WarningChecks.market().getPrimaryEntity()), "market dialog opens");
            c.frames(20);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            c.note("market rows: " + De.rows() + "; code " + code());
            c.frames(2);
        });
        steps.add(c -> c.shot("code-market"));
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(10);
        });
        return steps;
    }
}
