package dialogueeditor.rules;

import java.util.Set;

// where a cell of a row takes a command, a trigger or an option id, so the editor can list them there
public final class RowWords {

    public enum Cell {
        TRIGGER, CONDITIONS, SCRIPT
    }

    public enum Kind {
        COMMAND, TRIGGER, OPTION
    }

    // the commands whose first argument is an option id
    private static final Set<String> OPTION_COMMANDS = Set.of("SetEnabled", "SetTooltip", "SetTooltipHighlights", "SetTooltipHighlightColors",
            "SetShortcut", "SetStoryOption", "SetOptionText", "SetOptionColor", "RemoveOption", "MakeOptionOpenCore");
    private static final Set<String> FIRE = Set.of("FireBest", "FireAll");

    // from is where the word the caret stands in or behind starts
    public record Place(int from, Kind kind) {

    }

    private RowWords() {
    }

    // null inside a quote, a comment line or a $name, and where the line takes a value the editor has no list for
    public static Place at(Cell cell, CharSequence text, int cursor) {
        int lineStart = cursor;
        while (lineStart > 0 && text.charAt(lineStart - 1) != '\n') lineStart--;
        int from = cursor;
        while (from > lineStart && !Character.isWhitespace(text.charAt(from - 1))) from--;
        boolean quoted = false;
        for (int i = lineStart; i < cursor; i++) {
            char c = text.charAt(i);
            if (c == '\\') i++;
            else if (c == '"') quoted = !quoted;
        }
        String before = text.subSequence(lineStart, from).toString().trim();
        if (quoted || before.startsWith("#")) return null;
        if (cell == Cell.CONDITIONS && before.isEmpty() && from < cursor && text.charAt(from) == '!') from++;
        if (from < cursor && (text.charAt(from) == '$' || text.charAt(from) == '#')) return null;

        String[] words = before.isEmpty() ? new String[0] : before.split("\\s+");
        if (words.length == 0) return new Place(from, cell == Cell.TRIGGER ? Kind.TRIGGER : Kind.COMMAND);
        if (cell == Cell.CONDITIONS) {
            if (words.length == 1 && words[0].equals("!")) return new Place(from, Kind.COMMAND);
            boolean compares = words.length == 2 && (words[1].equals("==") || words[1].equals("!="));
            return compares && words[0].equals("$option") ? new Place(from, Kind.OPTION) : null;
        }
        if (cell == Cell.SCRIPT) {
            if (words.length == 1 && FIRE.contains(words[0])) return new Place(from, Kind.TRIGGER);
            if (words.length == 1 && OPTION_COMMANDS.contains(words[0])) return new Place(from, Kind.OPTION);
            if (words.length == 2 && words[0].equals("$option") && words[1].equals("=")) return new Place(from, Kind.OPTION);
        }
        return null;
    }
}
