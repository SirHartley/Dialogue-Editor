package dialogueeditor.rules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// SetTextHighlights (and Highlight) and SetTextHighlightColors work on the last paragraph when they run: a rule's text shows before its script,
// AddText and AddTextSmall add one paragraph, and a line of any other command may add more
public final class RowHighlights {

    public static final String WORDS = "SetTextHighlights";
    public static final String COLOURS = "SetTextHighlightColors";
    // the default highlight colour, Misc.Token reads it as buttonShortcut
    public static final String DEFAULT = "h";

    private static final Set<String> TEXT = Set.of("AddText", "AddTextSmall");
    private static final Set<String> HIGHLIGHT = Set.of(WORDS, "Highlight");
    // commands that add no paragraph, checked in the 0.98.5a sources
    private static final Set<String> QUIET = Set.of("unset", WORDS, "Highlight", COLOURS, "HighlightComms", "SetOptionText", "SetOptionColor", "SetEnabled",
            "SetShortcut", "SetTooltip", "SetTooltipHighlights", "SetTooltipHighlightColors", "RemoveOption", "ShowDefaultVisual", "ShowPersonVisual", "ShowImageVisual");

    // words and colours in the order the game applies them; locked names why they can't be edited here
    public record Highlights(List<String> words, List<String> colours, String locked) {

    }

    private record Group(RowEdits.ScriptLine owner, List<RowEdits.ScriptLine> words, List<RowEdits.ScriptLine> colours) {

    }

    private RowHighlights() {
    }

    // command and raw name the AddText line of the paragraph; command null for the rule's own text
    public static Highlights of(String cell, String command, String raw) {
        Group group = group(cell, command, raw);
        if (group == null) return new Highlights(List.of(), List.of(), "Its " + command + " line is not in the script");
        if (group.words().size() > 1 || group.colours().size() > 1) return new Highlights(List.of(), List.of(), "Two highlight lines for this text, use the Advanced view");
        RowEdits.ScriptLine words = group.words().isEmpty() ? null : group.words().get(0);
        RowEdits.ScriptLine colours = group.colours().isEmpty() ? null : group.colours().get(0);
        if (words != null && colours != null && colours.start() > words.start()) {
            return new Highlights(List.of(), List.of(), "The colour line after the highlights clears them, use the Advanced view");
        }
        return new Highlights(args(words), args(colours), null);
    }

    // the cell with the paragraph's highlight lines written for words and colours (null for the default); throws when the lines changed since they were read
    public static String set(String cell, String command, String raw, Highlights expected, List<String> words, List<String> colours) {
        String text = cell == null ? "" : cell;
        Highlights now = of(text, command, raw);
        if (now.locked() != null || !now.words().equals(expected.words()) || !now.colours().equals(expected.colours())) {
            throw new RowEdits.EditException("highlights no longer match the file");
        }
        Group group = group(text, command, raw);
        RowEdits.ScriptLine wordsLine = group.words().isEmpty() ? null : group.words().get(0);
        RowEdits.ScriptLine coloursLine = group.colours().isEmpty() ? null : group.colours().get(0);
        boolean coloured = false;
        for (String colour : colours) coloured |= colour != null;
        String wordsText = words.isEmpty() ? null : (wordsLine == null ? WORDS : wordsLine.command()) + " " + tokens(words, written(wordsLine), true);
        if (wordsLine != null && words.equals(expected.words())) wordsText = wordsLine.text();
        List<String> colourTokens = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) colourTokens.add(i < colours.size() && colours.get(i) != null ? colours.get(i) : DEFAULT);
        String coloursText = coloured && !words.isEmpty() ? COLOURS + " " + tokens(colourTokens, written(coloursLine), false) : null;
        if (coloursText != null && coloursLine != null && colourTokens.equals(padded(expected.colours(), words.size()))) coloursText = coloursLine.text();

        // bottom up, so earlier offsets stay right
        if (wordsLine != null) {
            text = wordsText == null ? remove(text, wordsLine) : text.substring(0, wordsLine.start()) + wordsText + text.substring(wordsLine.end());
            if (coloursLine != null) text = coloursText == null ? remove(text, coloursLine) : text.substring(0, coloursLine.start()) + coloursText + text.substring(coloursLine.end());
            else if (coloursText != null) text = text.substring(0, wordsLine.lineStart()) + text.substring(wordsLine.lineStart(), wordsLine.start()) + coloursText + "\n" + text.substring(wordsLine.lineStart());
            return text;
        }
        if (coloursLine != null) text = remove(text, coloursLine);
        if (wordsText == null) return text;
        String lines = (coloursText == null ? "" : coloursText + "\n") + wordsText;
        if (group.owner() != null) {
            int at = group.owner().lineEnd();
            return text.substring(0, at) + "\n" + lines + text.substring(at);
        }
        return text.isEmpty() ? lines : lines + "\n" + text;
    }

    // where each word sits in text as the game finds it: the first whole word match after the word before; -1 from the first word it can't find
    public static int[] place(String text, List<String> words) {
        int[] at = new int[words.size()];
        String flat = text.replace('\n', ' ');
        int from = 0;
        boolean lost = false;
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i) == null ? "" : words.get(i).replace('\n', ' ');
            at[i] = -1;
            if (lost || word.isEmpty()) continue;
            int search = from;
            while (search < flat.length()) {
                int start = flat.indexOf(word, search);
                if (start < 0) break;
                int end = start + word.length();
                if (start > 0 && !before(text.charAt(start - 1)) || end < text.length() && !after(text, end)) {
                    search = end;
                    continue;
                }
                at[i] = start;
                from = end;
                break;
            }
            lost = at[i] < 0;
        }
        return at;
    }

    // the label renderer's word test, 0.98.5a
    private static boolean before(char c) {
        return Character.isWhitespace(c) || "/.,;:\"']\\[+-=!@$%^&*(){}|\\?<>`~".indexOf(c) >= 0;
    }

    private static boolean after(String text, int end) {
        char c = text.charAt(end);
        if (!Character.isWhitespace(c) && "-_.,;:\"']\\[+=!@$%^&*(){}|\\?/<>`~".indexOf(c) < 0) return false;
        if ((c == ',' || c == '.') && end + 1 < text.length() && Character.isDigit(text.charAt(end + 1))) return false;
        return c != '¢';
    }

    private static Group group(String cell, String command, String raw) {
        List<RowEdits.ScriptLine> lines = RowEdits.script(cell);
        int from = 0;
        RowEdits.ScriptLine owner = null;
        if (command != null) {
            owner = RowEdits.find(cell, command, raw);
            if (owner == null) return null;
            from = lines.indexOf(owner) + 1;
        }
        List<RowEdits.ScriptLine> words = new ArrayList<>();
        List<RowEdits.ScriptLine> colours = new ArrayList<>();
        for (int i = from; i < lines.size(); i++) {
            RowEdits.ScriptLine line = lines.get(i);
            String name = line.command();
            if (TEXT.contains(name) || !name.startsWith("$") && !QUIET.contains(name)) break;
            if (HIGHLIGHT.contains(name)) words.add(line);
            if (name.equals(COLOURS)) colours.add(line);
        }
        return new Group(owner, words, colours);
    }

    private static List<String> args(RowEdits.ScriptLine line) {
        List<String> args = new ArrayList<>();
        if (line == null) return args;
        for (int i = 1; i < line.tokens().size(); i++) args.add(line.tokens().get(i).string());
        return args;
    }

    // a value keeps the token it was written as; a new word with a $ is quoted, so the game replaces tokens in it as in the text, where a bare $name reads memory only
    private static String tokens(List<String> values, Map<String, String> written, boolean words) {
        List<String> tokens = new ArrayList<>();
        for (String value : values) {
            String token = written.get(Objects.requireNonNull(value));
            if (token == null) token = words && value.contains("$") ? ScriptTokens.quote(value) : ScriptTokens.plainOrQuoted(value);
            tokens.add(token);
        }
        return String.join(" ", tokens);
    }

    private static List<String> padded(List<String> colours, int size) {
        List<String> padded = new ArrayList<>(colours);
        while (padded.size() < size) padded.add(DEFAULT);
        return padded;
    }

    private static Map<String, String> written(RowEdits.ScriptLine line) {
        Map<String, String> written = new HashMap<>();
        if (line == null) return written;
        for (int i = 1; i < line.tokens().size(); i++) {
            ScriptTokens.Token token = line.tokens().get(i);
            written.putIfAbsent(token.string(), line.text().substring(token.start(), token.end()));
        }
        return written;
    }

    private static String remove(String text, RowEdits.ScriptLine line) {
        int start = line.lineStart();
        int end = line.lineEnd();
        if (end < text.length() && text.charAt(end) == '\n') end++;
        else if (start > 0 && text.charAt(start - 1) == '\n') start--;
        return text.substring(0, start) + text.substring(end);
    }
}
