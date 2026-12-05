package dialogueeditor.rules;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// text the game loads but shows oddly; a warning that blocks nothing
public final class TextChecks {

    // the game's rules.csv paragraphs (0.98.5a): 119 characters at the median, 523 at 99.9%, 795 the longest
    public static final int LONG = 500;

    private static final Pattern SPACES = Pattern.compile("\\S( {2,})\\S");

    private TextChecks() {
    }

    // caret is where the user types, -1 for none; the quotes of the paragraph being typed are not counted yet
    public static String text(String text, int caret) {
        String problem = spaces(text);
        if (problem == null) problem = quotes(text, caret);
        if (problem == null) problem = length(text);
        return problem;
    }

    static String spaces(String text) {
        Matcher match = SPACES.matcher(text);
        if (!match.find()) return null;
        int end = match.start(1);
        int start = end;
        while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) start--;
        String word = text.substring(Math.max(start, end - 24), end);
        return "Two spaces after \"" + word + "\".";
    }

    // each OR variant shows on its own, so each needs its quotes closed
    static String quotes(String text, int caret) {
        List<int[]> variants = variants(text);
        for (int i = 0; i < variants.size(); i++) {
            int from = variants.get(i)[0];
            int to = variants.get(i)[1];
            int count = 0;
            int last = -1;
            for (int at = from; at < to; at++) {
                if (text.charAt(at) != '"') continue;
                count++;
                last = at;
            }
            if (count % 2 == 0) continue;
            if (caret > last && caret <= to && text.lastIndexOf('\n', caret - 1) < last) continue;
            return (variants.size() > 1 ? "Variant " + (i + 1) + ": odd" : "Odd") + " number of quotes, one may not be closed.";
        }
        return null;
    }

    static String length(String text) {
        int number = 0;
        for (String line : text.split("\n", -1)) {
            String paragraph = line.trim();
            if (paragraph.isEmpty() || paragraph.equals("OR")) continue;
            number++;
            if (paragraph.length() > LONG) return "Paragraph " + number + " has " + paragraph.length() + " characters, the game's rarely pass " + LONG + ".";
        }
        return null;
    }

    // start and end of each variant; a line of only OR splits them
    private static List<int[]> variants(String text) {
        List<int[]> variants = new ArrayList<>();
        int from = 0;
        int lineStart = 0;
        while (lineStart <= text.length()) {
            int lineEnd = text.indexOf('\n', lineStart);
            if (lineEnd < 0) lineEnd = text.length();
            if (text.substring(lineStart, lineEnd).equals("OR")) {
                variants.add(new int[]{from, lineStart});
                from = lineEnd;
            }
            lineStart = lineEnd + 1;
        }
        variants.add(new int[]{from, text.length()});
        return variants;
    }
}
