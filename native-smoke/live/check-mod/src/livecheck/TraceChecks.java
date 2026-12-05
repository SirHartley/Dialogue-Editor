package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import dialogueeditor.editor.EditorPanel;
import dialogueeditor.editor.PendingEdits;
import dialogueeditor.tracking.ConversationHistory;
import dialogueeditor.tracking.DialogueTracker;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// the Trace tab: fired rows in order with scores, the rows that lost or did not fire, Open, and the cost of the first hover per row
public final class TraceChecks {

    private static final float POPUP_W = 380f;

    private static CustomPanelAPI popup;

    private TraceChecks() {
    }

    private static List<?> fired() {
        return (List<?>) De.get(De.panel(), "fired", List.class);
    }

    private static String id(int i) {
        return ((RuleAPI) De.call(fired().get(i), "rule", MethodType.methodType(RuleAPI.class))).getId();
    }

    private static String score(int i) {
        return (String) De.call(fired().get(i), "score", MethodType.methodType(String.class));
    }

    private static int index(String id) {
        for (int i = 0; i < fired().size(); i++) {
            if (id(i).equals(id)) return i;
        }
        return -1;
    }

    private static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < fired().size(); i++) out.add(id(i) + " " + score(i));
        return out;
    }

    private static void tools() {
        De.view(true);
        De.set(De.panel(), "tab", int.class, 0);
        rebuild();
    }

    private static void rebuild() {
        De.call(De.panel(), "rebuild", MethodType.methodType(void.class));
    }

    private static void pick(int i) {
        De.set(De.panel(), "firedSelected", int.class, i);
        rebuild();
    }

    // memory slots the current step's journal holds; a hover must not add any
    private static int journal() {
        List<?> steps = (List<?>) De.staticGet(ConversationHistory.class, "steps", List.class);
        if (steps.isEmpty()) return 0;
        Map<?, ?> before = (Map<?, ?>) De.call(steps.get(steps.size() - 1), "before", MethodType.methodType(Map.class));
        int n = 0;
        for (Object slots : before.values()) n += ((Map<?, ?>) slots).size();
        return n;
    }

    // what the hover popup holds, built into a panel on the editor so the capture shows it; the first build per row reads the rules files
    private static String showPopup(int i, double[] ms) {
        ((Map<?, ?>) De.get(De.panel(), "rivals", Map.class)).remove(i);
        hidePopup();
        CustomPanelAPI root = (CustomPanelAPI) De.root();
        popup = root.createCustomPanel(POPUP_W + 10f, 260f, null);
        TooltipMakerAPI t = popup.createUIElement(POPUP_W, 260f, false);
        long start = System.nanoTime();
        De.call(De.panel(), "rivals", MethodType.methodType(void.class, TooltipMakerAPI.class, int.class, float.class), t, i, POPUP_W);
        if (ms != null) ms[0] = (System.nanoTime() - start) / 1e6;
        popup.addUIElement(t).inTL(5f, 5f);
        root.addComponent(popup).inTL(0f, 70f);
        return Ui.text(t);
    }

    private static void hidePopup() {
        if (popup != null) ((CustomPanelAPI) De.root()).removeComponent(popup);
        popup = null;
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
            De.click("Trace test", "de_trace");
            c.frames(5);
        });
        steps.add(c -> {
            c.expect(De.shownText().contains("Trace winner text.") && De.shownText().contains("Trace all text."), "trace step shows the winner and the FireAll text");
            EditorPanel.toggle(De.dialog());
            c.frames(5);
        });
        steps.add(c -> {
            tools();
            c.frames(3);
        });
        steps.add(c -> {
            c.note("fired: " + ids());
            c.eq(De.get(De.panel(), "tab", int.class), 0, "tools opens on Trace");
            c.expect(index("de_tr_win") == 0, "the winning click row is listed first");
            c.expect(index("de_tr_all1") > 0 && index("de_tr_all2") > 0, "both FireAll rows are listed, the one without text too");
            c.expect(index("de_tr_all3") < 0 && index("de_tr_lose") < 0 && index("de_tr_fail") < 0, "rows that did not fire are not listed");
            c.eq(fired().size(), 3, "one row per fired rule");
            c.eq(score(Math.max(0, index("de_tr_win"))), "11", "winner score is 1 plus score:10");
            c.eq(score(Math.max(0, index("de_tr_all1"))), "0", "a row without conditions scores 0");
            String all = Ui.text(De.root());
            c.note("trace view: " + all.replace('\n', '|'));
            c.expect(all.contains("de_tr_all1") && all.contains("DETraceAll"), "the table shows the rule and trigger");
            c.shot("trace-600");
        });
        steps.add(c -> {
            int before = journal();
            String text = showPopup(index("de_tr_win"), null);
            c.note("win popup: " + text.replace('\n', '|'));
            c.expect(text.contains("Won DialogOptionSelected with score 11. Rows that lost:"), "win popup head");
            c.expect(text.contains("de_tr_lose") && text.contains("score 2"), "the row that lost on score is listed with its score");
            c.expect(text.contains("de_tr_fail") && text.contains("$global.de_tr_missing"), "the row that failed is listed with its failed line");
            c.expect(!text.contains("de_a") && !text.contains("de_b") && !text.contains("de_leave"), "only rows for the clicked option are listed");
            c.eq(journal(), before, "building the popup changes no memory");
            c.frames(2);
        });
        steps.add(c -> c.shot("trace-popup-win"));
        steps.add(c -> {
            String text = showPopup(index("de_tr_all1"), null);
            c.note("all popup: " + text.replace('\n', '|'));
            c.expect(text.contains("Fired on DETraceAll with 1 other row. Rows that did not fire:"), "FireAll popup head");
            c.expect(text.contains("de_tr_all3") && text.contains("$global.de_tr_missing"), "the FireAll row that did not fire is listed with its failed line");
            c.frames(2);
        });
        steps.add(c -> c.shot("trace-popup-all"));
        steps.add(c -> {
            hidePopup();
            pick(index("de_tr_all1"));
            c.eq(De.press("Open"), null, "Open can be pressed on a row without text");
            c.note("open on de_tr_all1: " + De.status());
            c.eq(De.status(), "de_tr_all1 has no text and no option on screen.", "a row with no text and no option gives a status line");
            c.eq(De.get(De.panel(), "tools", boolean.class), true, "the view stays on Tools");
        });
        steps.add(c -> {
            pick(index("de_tr_win"));
            c.eq(De.press("Open"), null, "Open can be pressed on the winner");
            c.eq(De.get(De.panel(), "tools", boolean.class), false, "Open switches to Edit");
            int selected = (Integer) De.get(De.panel(), "selected", int.class);
            c.eq(selected >= 0 ? De.ruleId(selected) : null, "de_tr_win", "Open selects the row's entry");
            c.note("entry after open: " + (selected >= 0 ? De.rows().get(selected) : "none"));
            c.shot("trace-open-win");
        });
        steps.add(c -> {
            int before = ConversationHistory.count(De.dialog());
            De.back();
            c.frames(5);
            c.note("history steps before back: " + before + ", status after back: " + De.status());
        });
        steps.add(c -> {
            c.expect(De.shownText().contains("Fixture opening text.") && !De.shownText().contains("Trace winner text."), "back after the hovers returns to the opening");
            c.expect(!Global.getSector().getMemoryWithoutUpdate().contains("$de_tr_all1") && !De.local().contains("$de_tr_all1"), "back undoes the FireAll row's memory");
            De.click("Trace test", "de_trace");
            c.frames(5);
        });
        steps.add(c -> {
            // the paragraph tracker forgets the step's text, as for a row whose text was not mapped; fired rows stay
            ((java.util.Collection<?>) De.staticGet(DialogueTracker.class, "shown", java.util.ArrayDeque.class)).clear();
            De.call(De.panel(), "reload", MethodType.methodType(void.class));
            tools();
            c.note("fired after forgetting the text: " + ids() + ", entries " + De.rows());
            pick(index("de_tr_all2"));
            c.eq(De.press("Open"), null, "Open can be pressed on a row whose text is not listed");
            int selected = (Integer) De.get(De.panel(), "selected", int.class);
            c.note("added entry: " + (selected >= 0 ? De.rows().get(selected) + " / " + De.state(selected) : "none"));
            c.eq(selected >= 0 ? De.ruleId(selected) : null, "de_tr_all2", "Open adds and selects an entry for the row");
            if (selected >= 0 && "de_tr_all2".equals(De.ruleId(selected))) {
                De.applyText("Trace all text edited.");
                c.note("apply on the added entry: " + De.status());
                c.eq(PendingEdits.size(), 1, "apply on the added entry stages one edit");
                De.resetText("de_tr_all2", "Trace all text.");
            }
            PendingEdits.clear();
            c.frames(3);
        });
        steps.add(c -> {
            PositionAPI root = De.root().getPosition();
            root.setSize(360f, root.getHeight());
            tools();
            pick(0);
            c.frames(5);
        });
        steps.add(c -> {
            String all = Ui.text(De.root());
            c.note("360 px trace view: " + all.replace('\n', '|'));
            boolean cut = false;
            for (String part : all.split("\n")) cut |= part.contains("rules.csv") && part.endsWith("...");
            c.expect(all.contains("rules.csv · line") && !cut, "360 px: the strip's second line reads whole");
            c.expect(!all.contains("No rule fired"), "360 px: rows are listed");
            c.expect(all.contains("DialogOptionSelected") || all.contains("DialogOptionSel"), "360 px: the trigger shows, cut with its full name in the tooltip");
            boolean dots = false;
            for (String part : all.split("\n")) dots |= part.equals("...");
            c.expect(!dots, "360 px: no ... column head");
            c.note("360 px tabs not whole: " + Tools.cutTabs());
            c.expect(Tools.cutTabs().isEmpty(), "360 px: all 5 tab labels read whole");
            showPopup(0, null);
            c.frames(2);
        });
        steps.add(c -> c.shot("trace-360"));
        steps.add(c -> {
            hidePopup();
            EditorPanel.toggle(De.dialog());
            De.dialog().dismiss();
            Global.getSector().getMemoryWithoutUpdate().unset("$de_tr_on");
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
            tools();
            c.note("market opening fired: " + ids());
            c.expect(!fired().isEmpty(), "the market opening lists fired rows");
            int before = journal();
            double worst = 0;
            StringBuilder times = new StringBuilder();
            for (int i = 0; i < fired().size(); i++) {
                double[] ms = new double[1];
                String text = showPopup(i, ms);
                worst = Math.max(worst, ms[0]);
                times.append(id(i)).append(' ').append(String.format("%.1f", ms[0])).append(" ms (").append(text.split("\n").length).append(" lines); ");
            }
            hidePopup();
            c.note("first hover per row on vanilla rules: " + times);
            c.expect(worst < 500.0, "first hover per row stays under 500 ms (worst " + String.format("%.1f", worst) + " ms)");
            c.eq(journal(), before, "hovers on the market rows change no memory");
            c.shot("trace-market");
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
