package dialogueeditor.rules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// the game's merge of rules files, rebuilt for single rows: which copy of a row the game loaded and which copies it dropped
public final class RulesIndex {

    // one file of a rules path; files come in the game's merge order: mods in load order, then the game's own
    public record File(String relative, boolean replaces, RulesCsv csv) {

    }

    public record Copy(int file, RulesCsv csv, RulesCsv.Row row) {

        public String cell(String column) {
            String value = row.value(csv.column(column));
            return value == null ? "" : value;
        }
    }

    public record Pick(Copy loaded, List<Copy> dropped) {

    }

    private RulesIndex() {
    }

    // per path the first file with the id wins as a whole row; a mod that replaces the path is read alone.
    // an id can load from two paths under different triggers, so the trigger picks the path; trigger and text are null when the loaded rule is not known
    public static Pick pick(List<File> files, String id, String trigger, List<String> text) {
        if (id.isEmpty() || id.startsWith("#")) return null;
        Map<String, List<Integer>> byPath = new LinkedHashMap<>();
        for (int i = 0; i < files.size(); i++) byPath.computeIfAbsent(files.get(i).relative(), key -> new ArrayList<>()).add(i);

        List<Pick> picks = new ArrayList<>();
        for (List<Integer> path : byPath.values()) {
            int alone = -1;
            for (int index : path) {
                if (files.get(index).replaces()) {
                    alone = index;
                    break;
                }
            }
            Copy loaded = null;
            List<Copy> dropped = new ArrayList<>();
            for (int index : path) {
                RulesCsv csv = files.get(index).csv();
                RulesCsv.Row row = csv.row(id);
                if (row == null) continue;
                Copy copy = new Copy(index, csv, row);
                if (loaded == null && (alone < 0 || alone == index)) loaded = copy;
                else dropped.add(copy);
            }
            if (loaded != null) picks.add(new Pick(loaded, dropped));
        }
        if (picks.isEmpty()) return null;
        if (trigger != null) {
            for (Pick pick : picks) {
                if (pick.loaded().cell("trigger").trim().equals(trigger.trim())) return pick;
            }
        }
        if (text != null) {
            for (Pick pick : picks) {
                if (sameText(pick.loaded().cell("text"), text)) return pick;
            }
        }
        return picks.get(0);
    }

    // false when the file no longer holds what the game loaded from it
    public static boolean matches(String triggerCell, String textCell, String trigger, List<String> text) {
        return triggerCell.trim().equals(trigger.trim()) && sameText(textCell, text);
    }

    public static boolean sameText(String cell, List<String> loaded) {
        List<RowEdits.Piece> pieces = RowEdits.variants(cell);
        if (loaded.isEmpty()) return cell.trim().isEmpty();
        if (pieces.size() != loaded.size()) return false;
        for (int i = 0; i < pieces.size(); i++) {
            if (!RulesCsv.normalize(pieces.get(i).text()).equals(RulesCsv.normalize(loaded.get(i)))) return false;
        }
        return true;
    }
}
