package dialogueeditor.rules;

import java.util.ArrayList;
import java.util.List;

public final class ScriptTokens {

    public record Token(String string, boolean variable, boolean operator, int start, int end) {

    }

    private ScriptTokens() {
    }

    // same splitting as Misc.tokenize, plus where each token sits in the line; quoted tokens include their quotes
    public static List<Token> tokenize(String line) {
        List<Token> result = new ArrayList<>();
        boolean inQuote = false;
        boolean inOperator = false;
        StringBuilder current = new StringBuilder();
        int start = -1;

        for (int i = 0; i < line.length(); i++) {
            int at = i;
            char c = line.charAt(i);
            char next = i + 1 < line.length() ? line.charAt(i + 1) : 0;
            boolean escaped = false;
            if (c == '\\') {
                i++;
                if (i >= line.length()) throw new IllegalArgumentException("Escape character at end of line: " + line);
                c = line.charAt(i);
                next = i + 1 < line.length() ? line.charAt(i + 1) : 0;
                escaped = true;
            }

            if (c == '"' && !escaped) {
                inQuote = !inQuote;
                if (!inQuote && current.length() == 0) {
                    result.add(new Token("", false, false, start < 0 ? at : start, i + 1));
                } else if (current.length() > 0) {
                    String text = current.toString();
                    int end = inQuote ? at : i + 1;
                    boolean variable = inQuote && text.startsWith("$");
                    result.add(new Token(text, variable, inQuote && inOperator && !variable, start, end));
                }
                inOperator = false;
                current.setLength(0);
                start = inQuote ? at : -1;
                continue;
            }

            if (!inQuote && (c == ' ' || c == '\t')) {
                if (current.length() > 0) {
                    String text = current.toString();
                    result.add(new Token(text, text.startsWith("$"), inOperator && !text.startsWith("$"), start, at));
                }
                inOperator = false;
                current.setLength(0);
                start = -1;
                continue;
            }

            if (!inQuote && !inOperator && isOperator(c) && (c != '-' || !isDigit(next))) {
                if (current.length() > 0) {
                    String text = current.toString();
                    result.add(new Token(text, text.startsWith("$"), false, start, at));
                }
                current.setLength(0);
                inOperator = true;
                start = at;
                current.append(escaped && c == 'n' ? '\n' : c);
                continue;
            }

            if (!inQuote && inOperator && !isOperator(c)) {
                if (current.length() > 0) result.add(new Token(current.toString(), false, true, start, at));
                current.setLength(0);
                inOperator = false;
                start = at;
                current.append(escaped && c == 'n' ? '\n' : c);
                continue;
            }

            if (start < 0) start = at;
            current.append(escaped && c == 'n' ? '\n' : c);
        }

        if (inQuote) throw new IllegalArgumentException("Unmatched quotes in line: " + line);
        if (current.length() > 0) {
            String text = current.toString();
            result.add(new Token(text, text.startsWith("$"), inOperator && !text.startsWith("$"), start, line.length()));
        }
        return result;
    }

    public static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '\\' || c == '"') out.append('\\').append(c);
            else if (c == '\n') out.append("\\n");
            else out.append(c);
        }
        return out.append('"').toString();
    }

    // colour tokens are plain words or r,g,b,a; anything else gets quoted
    public static String plainOrQuoted(String text) {
        return text.matches("[A-Za-z0-9_,.$]+") ? text : quote(text);
    }

    private static boolean isOperator(char c) {
        return "=<>!+-".indexOf(c) >= 0;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
