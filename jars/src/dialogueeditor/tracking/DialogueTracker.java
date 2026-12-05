package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

public final class DialogueTracker {

    private static final int RULE_LIMIT = 200;
    private static final int SHOWN_LIMIT = 80;

    private static final ArrayDeque<RuleAPI> rules = new ArrayDeque<>();
    private static final ArrayDeque<Shown> shown = new ArrayDeque<>();
    private static final List<RuleAPI> fired = new ArrayList<>();
    private static final Set<RuleAPI> stale = Collections.newSetFromMap(new IdentityHashMap<>());
    private static RuleAPI lastRule;
    private static String lastText;

    // command is null for the rule's own text, raw is what the rule holds before token replacement
    public static final class Shown {

        private final TextPanelAPI panel;
        private final String ruleId;
        private final RuleAPI rule;
        private final String command;
        private final LabelAPI label;
        private String raw;

        private Shown(TextPanelAPI panel, String ruleId, RuleAPI rule, String command, String raw, LabelAPI label) {
            this.panel = panel;
            this.ruleId = ruleId;
            this.rule = rule;
            this.command = command;
            this.raw = raw;
            this.label = label;
        }

        public TextPanelAPI panel() {
            return panel;
        }

        public String ruleId() {
            return ruleId;
        }

        // null when the rule dropped out of the recent picks before its command ran
        public RuleAPI rule() {
            return rule;
        }

        public String command() {
            return command;
        }

        public String raw() {
            return raw;
        }

        public void raw(String raw) {
            this.raw = raw;
        }

        public LabelAPI label() {
            return label;
        }
    }

    private DialogueTracker() {
    }

    public static void clear() {
        rules.clear();
        shown.clear();
        fired.clear();
        stale.clear();
        lastRule = null;
        lastText = null;
    }

    // FireBest and FireAll add a rule's text right after pickText
    public static void picked(RuleAPI rule, String text) {
        lastRule = rule;
        lastText = text;
        rules.remove(rule);
        rules.addLast(rule);
        while (rules.size() > RULE_LIMIT) rules.removeFirst();
        if (fired.size() < RULE_LIMIT) fired.add(rule);
    }

    public static void ruleText(Object panel, Object ruleId, Object label) {
        if (!(panel instanceof TextPanelAPI textPanel) || !(label instanceof LabelAPI paragraph)) return;
        if (lastRule == null || lastText == null || !lastRule.getId().equals(ruleId)) return;
        add(new Shown(textPanel, lastRule.getId(), lastRule, null, lastText, paragraph));
    }

    public static void commandText(Object panel, Object ruleId, String command, Object params, Object label) {
        if (!(panel instanceof TextPanelAPI textPanel) || !(label instanceof LabelAPI paragraph) || !(ruleId instanceof String id)) return;
        if (!(params instanceof List<?> tokens) || tokens.isEmpty() || !(tokens.get(0) instanceof Misc.Token token)) return;
        add(new Shown(textPanel, id, rule(id), command, token.string, paragraph));
    }

    private static void add(Shown entry) {
        shown.addLast(entry);
        while (shown.size() > SHOWN_LIMIT) shown.removeFirst();
    }

    // an option click or a dialog opening starts a step; the paragraphs before it are no longer listed
    public static void newStep(TextPanelAPI panel) {
        shown.removeIf(entry -> entry.panel == panel);
        fired.clear();
    }

    // every rule FireBest and FireAll applied in the current step, in that order, a rule once per time it fired
    public static List<RuleAPI> fired() {
        return new ArrayList<>(fired);
    }

    // the current step's paragraphs in the order the dialog shows them
    public static List<Shown> shown(TextPanelAPI panel) {
        List<Shown> result = new ArrayList<>();
        for (Shown entry : shown) {
            if (entry.panel == panel) result.add(entry);
        }
        return result;
    }

    // the game read its rules again: the rules held here are no longer the ones it fires
    public static void reloaded() {
        stale.clear();
        stale.addAll(rules);
        stale.addAll(fired);
        for (Shown entry : shown) {
            if (entry.rule != null) stale.add(entry.rule);
        }
    }

    public static boolean stale(RuleAPI rule) {
        return stale.contains(rule);
    }

    // oldest first
    public static List<RuleAPI> rules() {
        return new ArrayList<>(rules);
    }

    public static RuleAPI rule(String id) {
        for (Iterator<RuleAPI> it = rules.descendingIterator(); it.hasNext(); ) {
            RuleAPI rule = it.next();
            if (rule.getId().equals(id)) return rule;
        }
        return null;
    }
}
