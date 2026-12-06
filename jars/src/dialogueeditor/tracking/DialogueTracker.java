package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddText;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddTextSmall;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireAll;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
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
    private static final int CALLERS = 3;
    private static final String GAME_CODE = "game code";
    // their paragraphs are claimed as rule text by the redirects
    private static final Set<String> RULE_TEXT = Set.of(FireBest.class.getName(), FireAll.class.getName(), AddText.class.getName(), AddTextSmall.class.getName());

    private static final ArrayDeque<RuleAPI> rules = new ArrayDeque<>();
    private static final ArrayDeque<Shown> shown = new ArrayDeque<>();
    private static final List<RuleAPI> fired = new ArrayList<>();
    private static final Set<RuleAPI> stale = Collections.newSetFromMap(new IdentityHashMap<>());
    private static RuleAPI lastRule;
    private static String lastText;

    // command is null for the rule's own text, raw is what the rule holds before token replacement; callers is set for text code added, nearest first
    public static final class Shown {

        private final TextPanelAPI panel;
        private final String ruleId;
        private final RuleAPI rule;
        private final String command;
        private final LabelAPI label;
        private final List<String> callers;
        private String raw;

        private Shown(TextPanelAPI panel, String ruleId, RuleAPI rule, String command, String raw, LabelAPI label, List<String> callers) {
            this.panel = panel;
            this.ruleId = ruleId;
            this.rule = rule;
            this.command = command;
            this.raw = raw;
            this.label = label;
            this.callers = callers;
        }

        // null for rules text
        public List<String> callers() {
            return callers;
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
        add(new Shown(textPanel, lastRule.getId(), lastRule, null, lastText, paragraph, null));
    }

    public static void commandText(Object panel, Object ruleId, String command, Object params, Object label) {
        if (!(panel instanceof TextPanelAPI textPanel) || !(label instanceof LabelAPI paragraph) || !(ruleId instanceof String id)) return;
        if (!(params instanceof List<?> tokens) || tokens.isEmpty() || !(tokens.get(0) instanceof Misc.Token token)) return;
        add(new Shown(textPanel, id, rule(id), command, token.string, paragraph, null));
    }

    // the nearest frames outside the panel, PatchLib, this mod and the jdk name the code; false when the paragraph is not recorded as code
    public static boolean codeText(Object panel, Object label) {
        if (!(panel instanceof TextPanelAPI textPanel) || !(label instanceof LabelAPI paragraph)) return false;
        String own = panel.getClass().getName();
        List<StackWalker.StackFrame> frames = StackWalker.getInstance().walk(stream -> stream.filter(frame -> !skipped(frame.getClassName(), own)).limit(CALLERS).toList());
        if (frames.isEmpty() || RULE_TEXT.contains(frames.get(0).getClassName())) return false;
        List<String> callers = new ArrayList<>();
        for (StackWalker.StackFrame frame : frames) {
            String name = frame.getClassName();
            if (engine(name)) {
                // the game's own paragraph, such as the echo of a clicked option, names no code anyone can change
                if (callers.isEmpty()) return false;
                if (!callers.get(callers.size() - 1).equals(GAME_CODE)) callers.add(GAME_CODE);
                continue;
            }
            String where = name.substring(name.lastIndexOf('.') + 1) + "." + frame.getMethodName();
            callers.add(frame.getLineNumber() > 0 ? where + " line " + frame.getLineNumber() : where);
        }
        add(new Shown(textPanel, null, null, null, paragraph.getText(), paragraph, callers));
        return true;
    }

    // engine classes outside the api have obfuscated names that change with every build
    private static boolean engine(String name) {
        return name.startsWith("com.fs.") && !name.startsWith("com.fs.starfarer.api.");
    }

    private static boolean skipped(String name, String panel) {
        return name.equals(panel) || name.startsWith("dialogueeditor.") || name.startsWith("patchlib.") || name.startsWith("java.") || name.startsWith("jdk.")
                || name.startsWith("sun.");
    }

    // a rule's paragraph takes the place of the code entry made for the same label a moment before
    private static void add(Shown entry) {
        shown.removeIf(other -> other.label == entry.label);
        shown.addLast(entry);
        while (shown.size() > SHOWN_LIMIT) shown.removeFirst();
    }

    // an option click or a dialog opening starts a step; the paragraphs before it are no longer listed
    public static void newStep(TextPanelAPI panel) {
        shown.removeIf(entry -> entry.panel == panel);
        fired.clear();
    }

    // the panel dropped its paragraphs
    public static void cleared(Object panel) {
        shown.removeIf(entry -> entry.panel == panel);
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
