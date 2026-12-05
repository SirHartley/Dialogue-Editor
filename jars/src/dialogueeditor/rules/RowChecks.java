package dialogueeditor.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

// what the game's loader throws on while it reads a row, found before the game reads it; a command name it does not know is left to the game
public final class RowChecks {

    private static final Set<String> OPERATORS = Set.of("=", "!", "!=", "==", ">=", "<", "<=", ">", "++", "--");
    private static final String SCORE = "score:";

    public record Call(int line, String name) {

    }

    private RowChecks() {
    }

    // the command each line of a conditions or script cell runs, as the expression constructor picks it; lines it throws on are left out
    public static List<Call> commands(String cell) {
        List<Call> calls = new ArrayList<>();
        String[] lines = cell.replace("\r", "").trim().split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            List<ScriptTokens.Token> tokens;
            try {
                tokens = ScriptTokens.tokenize(line);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            if (tokens.isEmpty()) continue;
            ScriptTokens.Token last = tokens.get(tokens.size() - 1);
            if (!last.variable() && !last.operator() && last.string().startsWith(SCORE)) tokens = tokens.subList(0, tokens.size() - 1);
            if (tokens.isEmpty()) continue;
            String operator = null;
            for (ScriptTokens.Token token : tokens) {
                if (operator == null && token.operator() && OPERATORS.contains(token.string())) operator = token.string();
            }
            if ("!".equals(operator)) {
                if (tokens.size() > 1 && !tokens.get(1).variable() && !tokens.get(1).operator()) calls.add(new Call(i + 1, tokens.get(1).string()));
            } else if (operator == null && !tokens.get(0).variable()) {
                calls.add(new Call(i + 1, tokens.get(0).string()));
            }
        }
        return calls;
    }

    // the first problem of the row's cells in a sentence for the status line, or null
    public static String row(String conditions, String script, String options) {
        String problem = lines("Conditions", conditions, false);
        if (problem == null) problem = lines("Script", script, true);
        return problem != null ? problem : options(options);
    }

    // loader: \r dropped, cell trimmed, one expression per line, empty lines and # lines skipped; a line of only spaces is not empty
    public static String lines(String name, String cell, boolean script) {
        String[] lines = cell.replace("\r", "").trim().split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty() || line.trim().startsWith("#")) continue;
            String problem = line(line.trim(), script);
            if (problem != null) return name + " line " + (i + 1) + ": " + problem;
        }
        return null;
    }

    // the checks of the expression constructor in the order it makes them, then the loader's two operator rules
    private static String line(String line, boolean script) {
        if (line.isEmpty()) return "a line of only spaces stops the file loading.";
        List<ScriptTokens.Token> tokens;
        try {
            tokens = ScriptTokens.tokenize(line);
        } catch (IllegalArgumentException ex) {
            return line.endsWith("\\") ? "a \\ at the end escapes nothing." : "a quote is not closed.";
        }
        if (tokens.isEmpty()) return "nothing to read.";
        ScriptTokens.Token last = tokens.get(tokens.size() - 1);
        if (!last.variable() && !last.operator() && last.string().startsWith(SCORE)) {
            if (!last.string().substring(SCORE.length()).matches("[+-]?\\d{1,9}")) return "score: needs a whole number.";
            tokens = tokens.subList(0, tokens.size() - 1);
        }
        String operator = null;
        for (ScriptTokens.Token token : tokens) {
            if (!token.operator() || !OPERATORS.contains(token.string())) continue;
            if (operator != null) return "more than one operator.";
            operator = token.string();
        }
        if (tokens.isEmpty()) return "only a score, nothing to check.";
        if ("!".equals(operator)) {
            if (tokens.size() < 2) return "nothing after the !.";
            if (tokens.get(1).operator()) return "the ! goes in front of a $variable or a command.";
        } else if (!tokens.get(0).variable()) {
            if (operator != null) return "an operator needs a $variable in front of it.";
        } else if (operator != null && !operator.equals("++") && !operator.equals("--") && tokens.size() < 3) {
            return "nothing after the " + operator + ".";
        }
        if (!script && "=".equals(operator)) return "= sets a value and stops the file loading. Use == to compare.";
        if (script && "==".equals(operator)) return "== compares and stops the file loading. Use = to set a value.";
        return null;
    }

    // loader: \r dropped, cell trimmed, a line is id:text or order:id:text, empty lines and # lines skipped
    public static String options(String cell) {
        String[] lines = cell.replace("\r", "").trim().split("\n");
        int number = 0;
        for (String line : lines) {
            if (line.isEmpty() || line.trim().startsWith("#")) continue;
            number++;
            String problem = option(line);
            if (problem != null) return "Option " + number + ": " + problem;
        }
        return null;
    }

    private static String option(String line) {
        String[] parts = line.split(Pattern.quote(":"));
        if (parts.length < 2) return "needs an id and a label, as id:Label.";
        String id = parts[0];
        if (parts.length > 2) {
            try {
                Float.parseFloat(parts[0]);
            } catch (NumberFormatException ex) {
                return "a label can not hold a colon.";
            }
            if (parts.length > 3) return "a label can not hold a colon.";
            id = parts[1];
        }
        return id.startsWith("$") ? "an id can not start with $." : null;
    }
}
