package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// the Trigger tab: related triggers, the outcome line, Best and All, Fire, and Back after a fire
public final class TriggerChecks {

    private TriggerChecks() {
    }

    private static Object tab() {
        return Tools.toolTab(Tools.TRIGGER);
    }

    private static void typed(String s) {
        Tools.type(Tools.field(tab(), "field"), s);
        Tools.rebuild();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> related() {
        return (Map<String, String>) De.call(tab(), "related", MethodType.methodType(Map.class, String.class), "");
    }

    private static double firstBuild() {
        De.set(tab(), "index", Map.class, null);
        return Tools.rebuildMs();
    }

    private static List<String> fired() {
        List<String> out = new ArrayList<>();
        for (Object f : (List<?>) De.get(De.panel(), "fired", List.class)) out.add(((RuleAPI) De.call(f, "rule", MethodType.methodType(RuleAPI.class))).getId());
        return out;
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            De.quiet();
            PendingEdits.clear();
            Global.getSector().getMemoryWithoutUpdate().set("$de_tr_on", true, 30f);
            c.keepDialog(true);
            c.expect(De.openFixture(), "fixture dialog opens");
            c.frames(10);
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            De.view(true);
            De.set(De.panel(), "tab", int.class, Tools.TRIGGER);
            double ms = firstBuild();
            Map<String, String> rows = related();
            c.note("first build at the opening: " + String.format("%.1f", ms) + " ms; related " + rows);
            c.eq(rows.get("DETestOpen"), "fired this step", "the opening trigger is listed as fired this step");
            c.eq(rows.get("DETraceAll"), "fired by de_tr_win", "a trigger an option's row fires is listed with that row");
            String all = Tools.text();
            c.note("trigger view: " + all.replace('\n', '|'));
            c.expect(all.contains("Related triggers") && all.contains("fired by de_tr_win"), "the table shows the related triggers");
            c.shot("trigger-600");
        });
        steps.add(c -> {
            typed("DETrace");
            String all = Tools.text();
            c.expect(all.contains("Triggers with this text") && all.contains("DETraceAll"), "typing narrows the list");
            typed("DETraceAll");
            all = Tools.text();
            c.note("DETraceAll strip: " + all.replace('\n', '|'));
            c.expect(all.contains("FireAll · 3 rows · 2 would fire"), "outcome line for FireAll");
            De.call(tab(), "mode", MethodType.methodType(void.class, String.class, boolean.class), "DETraceAll", false);
            Tools.rebuild();
            all = Tools.text();
            c.note("Best: " + all.replace('\n', '|'));
            c.expect(all.contains("FireBest · 3 rows · would pick"), "outcome line for FireBest");
            De.call(tab(), "mode", MethodType.methodType(void.class, String.class, boolean.class), "DETraceAll", true);
            Tools.rebuild();
            c.shot("trigger-strip");
        });
        steps.add(c -> {
            De.click("Go to A", "de_a");
            c.frames(5);
        });
        steps.add(c -> {
            Tools.tab(Tools.TRIGGER);
            double ms = firstBuild();
            c.note("first build at step A: " + String.format("%.1f", ms) + " ms; related " + related());
            typed("DETraceAll");
            c.eq(De.press("Fire"), null, "Fire can be pressed");
            c.note("status after fire: " + De.status());
            c.eq(De.status(), "Fired DETraceAll.", "status names the fired trigger");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.shownText().contains("Trace all text.") && !De.shownText().contains("Trace all missing text."), "the passing rows' text appears");
            c.expect(De.local().contains("$de_tr_all1"), "the fired row's script ran");
            c.note("trace after fire: " + fired());
            c.expect(fired().contains("de_tr_all1") && fired().contains("de_tr_all2"), "Trace shows the fired rows");
            c.expect(De.find("Trace all text.") >= 0, "the Edit list shows the fired text");
            c.shot("trigger-fired");
        });
        steps.add(c -> {
            De.back();
            c.note("status after back: " + De.status());
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.shownText().contains("Fixture opening text.") && !De.shownText().contains("Trace all text."), "back after a fire returns to the opening");
            c.expect(!De.local().contains("$de_tr_all1"), "back undoes the memory the fire changed");
            c.expect(!De.local().contains("$de_a"), "back undoes the step's own memory");
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            Global.getSector().getMemoryWithoutUpdate().unset("$de_tr_on");
            c.frames(10);
        });
        steps.add(c -> {
            c.note("dialog still open before the market: " + (De.dialog() != null));
            if (De.dialog() != null) De.dialog().dismiss();
            c.frames(10);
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
            De.view(true);
            De.set(De.panel(), "tab", int.class, Tools.TRIGGER);
            double ms = firstBuild();
            c.note("first build at the market opening: " + String.format("%.1f", ms) + " ms; related " + related());
            typed("PopulateOptions");
            c.note("600 px PopulateOptions strip: " + Tools.text().replace('\n', '|'));
            typed("");
            c.expect(ms < 500.0, "first build of the Trigger tab stays under 500 ms (" + String.format("%.1f", ms) + " ms)");
            c.frames(2);
        });
        steps.add(c -> c.shot("trigger-market"));
        steps.add(c -> {
            PositionAPIHolder.narrow();
            Tools.tab(Tools.TRIGGER);
            typed("PopulateOptions");
            c.frames(3);
        });
        steps.add(c -> {
            c.note("360 px trigger: " + Tools.text().replace('\n', '|'));
            boolean cut = false;
            for (String part : Tools.text().split("\n")) cut |= part.startsWith("Fire") && part.endsWith("...");
            c.expect(!cut, "360 px: the outcome line reads whole");
            c.shot("trigger-360");
        });
        steps.add(c -> {
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            c.keepDialog(false);
            c.frames(5);
        });
        return steps;
    }
}
