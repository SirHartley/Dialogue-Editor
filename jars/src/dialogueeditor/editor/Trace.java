package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.ExpressionAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.DialogueTracker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// the rules that fired in the current step and, for one of them, the rows on its trigger that did not
final class Trace {

    private static final int SHOWN = 8;
    // the click trigger holds most rows of the game; only the rows for the clicked option are read
    private static final String CLICK = RuleFiles.CLICK;
    private static final Pattern OPTION = RuleFiles.OPTION;

    // score is empty when the row or its conditions can't be read
    record Fired(RuleAPI rule, RuleFiles.Source source, String score) {
    }

    record Lost(String id, String reason, boolean failed) {
    }

    record Rivals(String head, String score, List<Lost> rows, String foot) {
    }

    private record Checked(Lost lost, int passed, int score) {
    }

    // best holds the rows FireBest picks from, passing counts the rows FireAll would run; unchecked rows have a condition that is not run
    record Pick(int rows, List<String> best, int passing, int unchecked) {
    }

    private Trace() {
    }

    static List<Fired> fired(RuleFiles.Lookup lookup) {
        List<Fired> fired = new ArrayList<>();
        for (RuleAPI rule : DialogueTracker.fired()) {
            RuleFiles.Source source = lookup.source(rule.getId(), rule.getTrigger());
            int score = source == null ? -1 : score(source.cell("conditions"));
            fired.add(new Fired(rule, source, score < 0 ? "" : String.valueOf(score)));
        }
        return fired;
    }

    // Rules.getBestMatching adds up the scores of a row's condition lines
    private static int score(String conditions) {
        int score = 0;
        for (String line : lines(conditions)) {
            ExpressionAPI condition = LiveRules.condition(line);
            int value = condition == null ? -1 : LiveRules.score(condition);
            if (value < 0) return -1;
            score += value;
        }
        return score;
    }

    // the loader's split of a conditions cell
    private static List<String> lines(String conditions) {
        List<String> lines = new ArrayList<>();
        for (String line : conditions.replace("\r", "").trim().split("\n")) {
            if (!line.isEmpty() && !line.trim().startsWith("#")) lines.add(line.trim());
        }
        return lines;
    }

    // conditions are checked against the memory as it is now, after the step's scripts ran; command lines are not run
    static Rivals rivals(Fired fired, List<Fired> all, InteractionDialogAPI dialog) {
        String trigger = fired.rule().getTrigger();
        Set<String> together = new HashSet<>();
        for (Fired other : all) {
            if (other.rule().getTrigger().equals(trigger)) together.add(other.rule().getId());
        }
        String head = together.size() > 1 ? "Fired on " + trigger + " with " + (together.size() - 1) + (together.size() == 2 ? " other row." : " other rows.")
                : "Won " + trigger + (fired.score().isEmpty() ? "." : " with score " + fired.score() + ".");
        String asked = together.size() > 1 ? " Rows that did not fire:" : " Rows that lost:";

        Map<String, MemoryAPI> memory = LiveRules.memory(dialog);
        String option = null;
        if (trigger.equals(CLICK)) {
            Matcher matcher = fired.source() == null ? null : OPTION.matcher(fired.source().cell("conditions"));
            if (matcher != null && matcher.find()) option = matcher.group(1);
        }
        if (memory == null || trigger.equals(CLICK) && option == null) return new Rivals(head, fired.score(), List.of(), "Other rows on this trigger are not listed");

        List<Checked> checked = new ArrayList<>();
        for (RuleFiles.Source row : RuleFiles.onTrigger(trigger, option)) {
            if (together.contains(row.rowId())) continue;
            if (option != null && !forOption(row.cell("conditions"), option)) continue;
            checked.add(check(row, dialog, memory));
        }
        if (checked.isEmpty()) return new Rivals(head + " No other row on this trigger.", fired.score(), List.of(), null);
        checked.sort(Comparator.comparingInt((Checked row) -> row.lost().failed() || row.score() < 0 ? 1 : 0)
                .thenComparingInt(row -> -row.score()).thenComparingInt(row -> -row.passed()));
        List<Lost> rows = new ArrayList<>();
        for (Checked row : checked.subList(0, Math.min(SHOWN, checked.size()))) rows.add(row.lost());
        int more = checked.size() - rows.size();
        return new Rivals(head + asked, fired.score(), rows, more == 0 ? null : "and " + more + " more");
    }

    // the loaded rows on a trigger; for the click trigger only the rows that answer the option, null when the option is not known
    static List<RuleFiles.Source> rows(String trigger, String option) {
        boolean click = trigger.equals(CLICK);
        if (click && option == null) return null;
        List<RuleFiles.Source> rows = new ArrayList<>();
        for (RuleFiles.Source row : RuleFiles.onTrigger(trigger, click ? option : null)) {
            if (!click || forOption(row.cell("conditions"), option)) rows.add(row);
        }
        return rows;
    }

    // what firing the trigger would run with the memory as it is now, as Rules.getBestMatching and getAllMatching choose; null without a rules memory
    static Pick pick(List<RuleFiles.Source> rows, InteractionDialogAPI dialog) {
        Map<String, MemoryAPI> memory = LiveRules.memory(dialog);
        if (memory == null || rows == null) return null;
        List<String> best = new ArrayList<>();
        int top = 0;
        int passing = 0;
        int unchecked = 0;
        for (RuleFiles.Source row : rows) {
            Checked checked = check(row, dialog, memory);
            if (checked.score() < 0) {
                unchecked++;
            } else if (!checked.lost().failed()) {
                passing++;
                if (checked.score() > top) {
                    best.clear();
                    top = checked.score();
                }
                if (checked.score() == top) best.add(row.rowId());
            }
        }
        return new Pick(rows.size(), best, passing, unchecked);
    }

    private static boolean forOption(String conditions, String option) {
        Matcher matcher = OPTION.matcher(conditions);
        while (matcher.find()) {
            if (matcher.group(1).equals(option)) return true;
        }
        return false;
    }

    // score is -1 for a row that was not checked to its end
    private static Checked check(RuleFiles.Source row, InteractionDialogAPI dialog, Map<String, MemoryAPI> memory) {
        int passed = 0;
        int score = 0;
        for (String line : lines(row.cell("conditions"))) {
            ExpressionAPI condition = LiveRules.condition(line);
            // ++ and -- write memory
            if (condition == null || LiveRules.command(condition) || line.contains("++") || line.contains("--")) {
                return new Checked(new Lost(row.rowId(), condition == null ? "not checked" : "command, not checked", false), passed, -1);
            }
            boolean passes;
            try {
                passes = LiveRules.passes(condition, row.rowId(), dialog, memory);
            } catch (RuntimeException ex) {
                return new Checked(new Lost(row.rowId(), "not checked", false), passed, -1);
            }
            if (!passes) return new Checked(new Lost(row.rowId(), line, true), passed, 0);
            passed++;
            score += Math.max(0, LiveRules.score(condition));
        }
        return new Checked(new Lost(row.rowId(), "score " + score, false), passed, score);
    }
}
