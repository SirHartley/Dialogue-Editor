package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireAll;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.ConversationHistory;
import dialogueeditor.tracking.DialogueTracker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// a trigger by name or from the ones near the current step, what firing it would run, and Fire
final class TriggerTab extends ToolTab {

    private static final int SHOWN = 50;
    private static final float COUNT_W = 70f;
    private static final float MODE_W = 46f;
    private static final float TOGGLE_H = 22f;

    private final List<MultilineTextField> focus = new ArrayList<>();
    private final MultilineTextField field = new MultilineTextField("", focus);
    // read on the first build of a step
    private Map<String, Integer> index;
    private List<String> fired = List.of();
    private Map<String, String> firedBy = Map.of();
    private final Map<String, Boolean> fireAll = new HashMap<>();
    private final Map<String, Trace.Pick> picks = new HashMap<>();

    TriggerTab(EditorPanel editor) {
        super(editor);
        field.oneLine(null);
        field.hint("Trigger name");
        field.onEdit(() -> {
            toTop();
            editor.redraw();
        });
    }

    @Override
    void stepChanged() {
        index = null;
        picks.clear();
    }

    @Override
    void memoryChanged() {
        picks.clear();
    }

    @Override
    void build(CustomPanelAPI p, float x, float y, float w, float bottom) {
        if (index == null) read();
        p.addComponent(p.createCustomPanel(w, FIELD_H, field)).inTL(x, y);
        y += FIELD_H + 6f;

        String typed = field.getText().trim();
        boolean known = index.containsKey(typed);
        boolean related = known || typed.isEmpty();
        Map<String, String> rows = related ? related(typed) : matching(typed);
        float rowW = w - 10f;
        float countX = rowW - EditorPanel.PAD - COUNT_W;
        float nameW = (float) Math.floor((countX - 3f * EditorPanel.PAD) * 0.5f);
        float whyX = EditorPanel.PAD + nameW + EditorPanel.PAD;
        float whyW = countX - EditorPanel.PAD - whyX;
        Ui.head(p, x, y, rowW, new Object[]{related ? "Related triggers" : "Triggers with this text", EditorPanel.PAD, countX - 2f * EditorPanel.PAD, Alignment.LMID},
                new Object[]{String.valueOf(rows.size()), countX, COUNT_W, Alignment.RMID});
        y += Ui.HEADING_H + EditorPanel.ROW_GAP;

        float h = listHeight(bottom - y - (known ? EditorPanel.ENTRY_H + EditorPanel.GAP : 0f), EditorPanel.TABLE_ROW_H);
        CustomPanelAPI holder = Ui.painted(p, x, y, w, h, null);
        list(holder, w, h);
        int listed = 0;
        for (Map.Entry<String, String> entry : rows.entrySet()) {
            if (listed++ == SHOWN) break;
            String trigger = entry.getKey();
            int count = index.getOrDefault(trigger, 0);
            CustomPanelAPI row = row(holder, rowW, EditorPanel.TABLE_ROW_H, trigger.equals(typed), () -> {
                field.setText(trigger);
                editor.redraw();
            });
            Ui.text(row, EditorPanel.PAD, 0f, nameW, EditorPanel.TABLE_ROW_H, trigger, Ui.INS15, Ui.text(), Alignment.LMID);
            Ui.text(row, whyX, 0f, whyW, EditorPanel.TABLE_ROW_H, entry.getValue(), Ui.INS15, Ui.gray(), Alignment.LMID);
            Ui.text(row, countX, 0f, COUNT_W, EditorPanel.TABLE_ROW_H, count + (count == 1 ? " row" : " rows"), Ui.INS15, Ui.gray(), Alignment.RMID);
            add(row);
        }
        if (rows.size() > SHOWN) add(note(holder, rowW, "and " + (rows.size() - SHOWN) + " more, type more to narrow it"));
        else if (rows.isEmpty()) add(note(holder, rowW, related ? "No rule fired in this step, type a trigger name" : "No trigger holds this text"));
        show(holder);
        if (known) strip(p, x, bottom - EditorPanel.ENTRY_H, w, typed);
    }

    // trigger left, FireBest or FireAll and the green Fire right; the second line says what firing would run now
    private void strip(CustomPanelAPI p, float x, float y, float w, String trigger) {
        boolean all = fireAll.computeIfAbsent(trigger, name -> "FireAll".equals(RuleFiles.firedWith(name)) || together(name));
        if (!picks.containsKey(trigger)) picks.put(trigger, Trace.pick(Trace.rows(trigger, option()), editor.dialog()));
        Trace.Pick pick = picks.get(trigger);

        CustomPanelAPI strip = Ui.strip(p, x, y, w, EditorPanel.ENTRY_H);
        float fireX = w - EditorPanel.PAD - EditorPanel.SMALL_W;
        float allX = fireX - 6f - MODE_W;
        float bestX = allX - 4f - MODE_W;
        Ui.line(strip, EditorPanel.PAD, 6f, bestX - 2f * EditorPanel.PAD, EditorPanel.LINE_H, trigger, Ui.text());
        float lineW = w - 2f * EditorPanel.PAD;
        String outcome = outcome(trigger, all, pick, true);
        if (Ui.width(outcome, Ui.INS15) > lineW - 2f) outcome = outcome(trigger, all, pick, false);
        Ui.line(strip, EditorPanel.PAD, 30f, lineW, EditorPanel.LINE_H, outcome, Ui.gray());
        Ui.tooltip(strip, Ui.toggle(strip, bestX, 5f, MODE_W, TOGGLE_H, "Best", !all, () -> mode(trigger, false)), 300f, TooltipMakerAPI.TooltipLocation.ABOVE,
                "FireBest runs the one row with the highest score.");
        Ui.tooltip(strip, Ui.toggle(strip, allX, 5f, MODE_W, TOGGLE_H, "All", all, () -> mode(trigger, true)), 300f, TooltipMakerAPI.TooltipLocation.ABOVE,
                "FireAll runs every row whose conditions pass.");
        boolean ready = LiveRules.memory(editor.dialog()) != null;
        Ui.tooltip(strip, Ui.button(strip, fireX, 4f, EditorPanel.SMALL_W, "Fire", Ui.text(), Ui.fill(Ui.GREEN), ready ? () -> fire(trigger, all) : null), 340f,
                TooltipMakerAPI.TooltipLocation.ABOVE, "Fires the trigger now, as a script line would: text, options and script of the rows that pass.",
                "It counts to the current step, so Back undoes what it changed in memory.");
    }

    private void read() {
        index = RuleFiles.triggers();
        fired = new ArrayList<>();
        for (RuleAPI rule : DialogueTracker.fired()) {
            if (!rule.getTrigger().equals(RuleFiles.CLICK) && !fired.contains(rule.getTrigger())) fired.add(rule.getTrigger());
        }
        try {
            firedBy = RuleFiles.firedBy(editor.optionIds());
        } catch (RuntimeException ex) {
            firedBy = Map.of();
            editor.failed("reading the option rows", ex);
        }
    }

    // the typed trigger, the triggers this step fired, the ones its options fire, then triggers that share the name's first words
    private Map<String, String> related(String typed) {
        Map<String, String> rows = new LinkedHashMap<>();
        if (!typed.isEmpty()) rows.put(typed, why(typed));
        for (String trigger : fired) rows.putIfAbsent(trigger, why(trigger));
        for (String trigger : firedBy.keySet()) rows.putIfAbsent(trigger, why(trigger));
        String stem = stem(!typed.isEmpty() ? typed : fired.isEmpty() ? "" : fired.get(0));
        if (stem != null) {
            for (String trigger : index.keySet()) {
                if (trigger.startsWith(stem)) rows.putIfAbsent(trigger, "same prefix");
            }
        }
        return rows;
    }

    // names that start with the typed text, then names that hold it
    private Map<String, String> matching(String typed) {
        String wanted = typed.toLowerCase(Locale.ROOT);
        Map<String, String> rows = new LinkedHashMap<>();
        for (String trigger : index.keySet()) {
            if (trigger.toLowerCase(Locale.ROOT).startsWith(wanted)) rows.put(trigger, why(trigger));
        }
        for (String trigger : index.keySet()) {
            if (trigger.toLowerCase(Locale.ROOT).contains(wanted)) rows.putIfAbsent(trigger, why(trigger));
        }
        return rows;
    }

    private String why(String trigger) {
        if (fired.contains(trigger)) return "fired this step";
        String row = firedBy.get(trigger);
        return row == null ? "" : "fired by " + row;
    }

    // the name without its last word: SGBrokerBerth gives SGBroker, sg_broker_berth gives sg_broker_
    private static String stem(String name) {
        for (int i = name.length() - 1; i >= 3; i--) {
            char before = name.charAt(i - 1);
            if (before == '_' || Character.isUpperCase(name.charAt(i)) && (Character.isLowerCase(before) || Character.isDigit(before))) return name.substring(0, i);
        }
        return null;
    }

    // two rules of one trigger in a step came from FireAll
    private static boolean together(String trigger) {
        int count = 0;
        for (RuleAPI rule : DialogueTracker.fired()) {
            if (rule.getTrigger().equals(trigger)) count++;
        }
        return count > 1;
    }

    // the click trigger is read for the option clicked last
    private String option() {
        Map<String, MemoryAPI> memory = LiveRules.memory(editor.dialog());
        MemoryAPI local = memory == null ? null : memory.get(MemKeys.LOCAL);
        return local == null ? null : local.getString("$option");
    }

    // roomy is the full wording; a narrow strip gets the short one
    private String outcome(String trigger, boolean all, Trace.Pick pick, boolean roomy) {
        int count = pick == null ? index.getOrDefault(trigger, 0) : pick.rows();
        String head = (all ? "FireAll" : "FireBest") + Entry.SEP + count + (count == 1 ? " row" : " rows");
        if (pick == null) return head;
        String open = pick.unchecked() == 0 ? "" : ", " + pick.unchecked() + (roomy ? " with a command not checked" : " not checked");
        if (all) return head + Entry.SEP + pick.passing() + " would fire" + open;
        String best = pick.best().isEmpty() ? "no row passes" : pick.best().size() == 1 ? "would pick " + pick.best().get(0)
                : "would pick one of " + pick.best().size() + (roomy ? " with the same score" : " tied");
        return head + Entry.SEP + best + open;
    }

    private void mode(String trigger, boolean all) {
        fireAll.put(trigger, all);
        editor.redraw();
    }

    // the engine's own commands, so the rows run as they would from a script; changes go into the current step's journal
    private void fire(String trigger, boolean all) {
        InteractionDialogAPI dialog = editor.dialog();
        Map<String, MemoryAPI> memory = LiveRules.memory(dialog);
        if (memory == null) return;
        try {
            boolean ran = all ? FireAll.fire(null, dialog, memory, trigger) : FireBest.fire(null, dialog, memory, trigger);
            ConversationHistory.firedByHand(dialog);
            editor.stepFired();
            editor.status(ran ? "Fired " + trigger + "." : "No row on " + trigger + " passed.", ran ? Misc.getPositiveHighlightColor() : Misc.getHighlightColor());
        } catch (RuntimeException ex) {
            editor.failed("firing " + trigger, ex);
        }
    }
}
