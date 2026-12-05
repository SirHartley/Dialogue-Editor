package dialogueeditor.rules;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class RowEdits {

    public static final String REVIEW = "edited ingame - for review - changes:";
    public static final String VARIANT_SEPARATOR = "\nOR\n";

    public record Piece(String text, int start, int end) {

    }

    public record OptionLine(String id, String text, int textStart, int textEnd) {

    }

    // raw holds a line the loader skips, kept as it is
    public record OptionRow(String order, String id, String text, String raw) {

    }

    public record ScriptLine(int lineStart, int lineEnd, int start, int end, String text, List<ScriptTokens.Token> tokens) {

        public String command() {
            return tokens.isEmpty() ? "" : tokens.get(0).string();
        }

        public String arg(int index) {
            return index + 1 < tokens.size() ? tokens.get(index + 1).string() : null;
        }
    }

    private RowEdits() {
    }

    // loader: trailing whitespace stripped, then split on a line holding only OR; split drops trailing empty pieces
    public static List<Piece> variants(String cell) {
        List<Piece> pieces = new ArrayList<>();
        if (cell == null) return pieces;
        String text = cell.replaceAll("\\s+$", "");
        int from = 0;
        while (true) {
            int at = text.indexOf(VARIANT_SEPARATOR, from);
            if (at < 0) break;
            pieces.add(new Piece(text.substring(from, at), from, at));
            from = at + VARIANT_SEPARATOR.length();
        }
        pieces.add(new Piece(text.substring(from), from, text.length()));
        while (pieces.size() > 1 && pieces.get(pieces.size() - 1).text().isEmpty()) pieces.remove(pieces.size() - 1);
        return pieces;
    }

    public static String replaceVariant(String cell, int index, String expected, String replacement) {
        List<Piece> pieces = variants(cell);
        if (index < 0 || index >= pieces.size() || !same(pieces.get(index).text(), expected)) {
            throw new EditException("text no longer matches the file");
        }
        replacement = replacement.replaceAll("\\s+$", "");
        Piece piece = pieces.get(index);
        String text = cell.replaceAll("\\s+$", "");
        String tail = cell.substring(text.length());
        if (replacement.isEmpty() && pieces.size() > 1) {
            int start = index == 0 ? piece.start() : piece.start() - VARIANT_SEPARATOR.length();
            int end = index == 0 ? pieces.get(1).start() : piece.end();
            return text.substring(0, start) + text.substring(end) + tail;
        }
        return text.substring(0, piece.start()) + replacement + text.substring(piece.end()) + tail;
    }

    // expected is the number of variants the cell had when the edit was made
    public static String addVariant(String cell, int expected, String added) {
        String text = cell.replaceAll("\\s+$", "");
        added = added.replaceAll("\\s+$", "");
        if (text.isEmpty() || added.isEmpty() || variants(cell).size() != expected) throw new EditException("text no longer matches the file");
        return text + VARIANT_SEPARATOR + added + cell.substring(text.length());
    }

    // loader: \r dropped, trimmed, one option per line as id:text or order:id:text, # lines skipped
    public static List<OptionLine> options(String cell) {
        List<OptionLine> result = new ArrayList<>();
        if (cell == null) return result;
        int base = trimStart(cell);
        String text = cell.trim();
        int lineStart = 0;
        for (String line : text.split("\n", -1)) {
            if (!line.isEmpty() && !line.trim().startsWith("#")) {
                String[] parts = line.split(":");
                if (parts.length >= 2) {
                    int colon = parts.length == 2 ? line.indexOf(':') : line.indexOf(':', line.indexOf(':') + 1);
                    String label = parts.length == 2 ? parts[1] : parts[2];
                    String id = parts.length == 2 ? parts[0] : parts[1];
                    int start = base + lineStart + colon + 1;
                    result.add(new OptionLine(id, label, start, start + label.length()));
                }
            }
            lineStart += line.length() + 1;
        }
        return result;
    }

    // every line of an options cell: order (may be empty), id and label, split as the loader splits them
    public static List<OptionRow> optionRows(String cell) {
        List<OptionRow> rows = new ArrayList<>();
        if (cell == null || cell.trim().isEmpty()) return rows;
        for (String line : cell.replace("\r", "").trim().split("\n", -1)) {
            if (line.isEmpty()) continue;
            String[] parts = line.split(":", -1);
            if (line.trim().startsWith("#")) rows.add(new OptionRow("", "", "", line));
            else if (parts.length == 1) rows.add(new OptionRow("", parts[0], "", null));
            else if (parts.length == 2) rows.add(new OptionRow("", parts[0], parts[1], null));
            else rows.add(new OptionRow(parts[0], parts[1], line.substring(parts[0].length() + parts[1].length() + 2), null));
        }
        return rows;
    }

    // rows without id and label are left out; kept lines go last
    public static String optionsCell(List<OptionRow> rows) {
        List<String> lines = new ArrayList<>();
        for (OptionRow row : rows) {
            if (row.raw() != null || row.id().isEmpty() && row.text().isEmpty()) continue;
            lines.add((row.order().isEmpty() ? "" : row.order() + ":") + row.id() + ":" + row.text());
        }
        for (OptionRow row : rows) {
            if (row.raw() != null) lines.add(row.raw());
        }
        return String.join("\n", lines);
    }

    // a whole cell swapped for a new value; expected is the cell as it was shown
    public static String replaceCell(String cell, String expected, String value, String name) {
        if (!same(cell == null ? "" : cell, expected)) throw new EditException(name + " no longer matches the file");
        return value;
    }

    public static String replaceOptionText(String cell, String id, String expected, String replacement) {
        if (replacement.isEmpty()) throw new EditException("an option label can't be empty");
        if (replacement.contains(":")) throw new EditException("an option label can't hold a colon");
        if (replacement.contains("\n")) throw new EditException("an option label is one line");
        for (OptionLine line : options(cell)) {
            if (line.id().equals(id) && same(line.text(), expected)) {
                return cell.substring(0, line.textStart()) + replacement + cell.substring(line.textEnd());
            }
        }
        throw new EditException("option " + id + " no longer matches the file");
    }

    // loader: \r dropped, trimmed, one expression per line, empty and # lines skipped, each line trimmed
    public static List<ScriptLine> script(String cell) {
        List<ScriptLine> result = new ArrayList<>();
        if (cell == null) return result;
        int base = trimStart(cell);
        String text = cell.trim();
        int lineStart = 0;
        for (String line : text.split("\n", -1)) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                try {
                    int start = base + lineStart + line.indexOf(trimmed);
                    result.add(new ScriptLine(base + lineStart, base + lineStart + line.length(), start,
                            start + trimmed.length(), trimmed, ScriptTokens.tokenize(trimmed)));
                } catch (IllegalArgumentException ignored) {
                    // the game rejects the same line on load, nothing to match
                }
            }
            lineStart += line.length() + 1;
        }
        return result;
    }

    public static ScriptLine find(String cell, String command, String firstArg) {
        for (ScriptLine line : script(cell)) {
            if (line.command().equals(command) && firstArg.equals(line.arg(0))) return line;
        }
        return null;
    }

    public static String replaceArg(String cell, String command, String firstArg, int arg, String expected, String token) {
        ScriptLine line = find(cell, command, firstArg);
        if (line == null || line.arg(arg) == null || !same(line.arg(arg), expected)) {
            throw new EditException(command + " line no longer matches the file");
        }
        ScriptTokens.Token old = line.tokens().get(arg + 1);
        return cell.substring(0, line.start() + old.start()) + token + cell.substring(line.start() + old.end());
    }

    public static String colorOf(String cell, String optionId) {
        ScriptLine line = find(cell, "SetOptionColor", optionId);
        return line == null ? null : line.arg(1);
    }

    public static String setOptionColor(String cell, String optionId, String color) {
        String text = cell == null ? "" : cell;
        ScriptLine line = find(text, "SetOptionColor", optionId);
        if (line == null) {
            if (color == null) return text;
            String added = "SetOptionColor " + optionId + " " + ScriptTokens.plainOrQuoted(color);
            String trimmed = text.replaceAll("\\s+$", "");
            return trimmed.isEmpty() ? added : trimmed + "\n" + added + text.substring(trimmed.length());
        }
        if (color == null) {
            int start = line.lineStart();
            int end = line.lineEnd();
            if (end < text.length() && text.charAt(end) == '\n') end++;
            else if (start > 0 && text.charAt(start - 1) == '\n') start--;
            return text.substring(0, start) + text.substring(end);
        }
        String token = ScriptTokens.plainOrQuoted(color);
        if (line.tokens().size() < 3) return text.substring(0, line.end()) + " " + token + text.substring(line.end());
        ScriptTokens.Token old = line.tokens().get(2);
        return text.substring(0, line.start() + old.start()) + token + text.substring(line.start() + old.end());
    }

    public static boolean hasHighlights(String scriptCell) {
        for (ScriptLine line : script(scriptCell)) {
            String command = line.command();
            if (command.equals("SetTextHighlights") || command.equals("Highlight") || command.equals("HighlightComms")
                    || command.equals("SetTextHighlightColors")) {
                return true;
            }
        }
        return false;
    }

    // prefix "" for the notes column, "# " for a script cell, where the loader skips # lines
    public static String addReview(String cell, List<String> changes, String prefix) {
        String text = cell == null ? "" : cell;
        String head = prefix + REVIEW;
        String[] lines = text.isEmpty() ? new String[0] : text.split("\n", -1);
        Set<String> items = new LinkedHashSet<>();
        int found = -1;
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].trim().startsWith(head)) continue;
            found = i;
            for (String item : lines[i].trim().substring(head.length()).split(",")) {
                if (!item.trim().isEmpty()) items.add(item.trim());
            }
            break;
        }
        items.addAll(changes);
        String line = head + " " + String.join(", ", items);
        if (found >= 0) {
            lines[found] = line;
            return String.join("\n", lines);
        }
        return text.trim().isEmpty() ? line : text.replaceAll("\\s+$", "") + "\n" + line;
    }

    private static int trimStart(String text) {
        int i = 0;
        while (i < text.length() && text.charAt(i) <= ' ') i++;
        return i;
    }

    private static boolean same(String fileText, String expected) {
        return RulesCsv.normalize(fileText).equals(RulesCsv.normalize(expected));
    }

    public static final class EditException extends RuntimeException {

        public EditException(String message) {
            super(message);
        }
    }
}
