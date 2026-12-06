package dialogueeditor.rules;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// $names as written anywhere in a rules file: memory keys with or without their memory, and text tokens
public final class RuleNames {

    private static final Pattern NAME = Pattern.compile("\\$[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*");

    private RuleNames() {
    }

    public static Set<String> scan(byte[] bytes) {
        Set<String> names = new TreeSet<>();
        Matcher matcher = NAME.matcher(new String(bytes, StandardCharsets.UTF_8));
        while (matcher.find()) names.add(matcher.group());
        return names;
    }

    // where the name that starts at the $ at index from ends; from + 1 when no name follows
    public static int end(CharSequence text, int from) {
        int i = from + 1;
        while (true) {
            if (i >= text.length() || !start(text.charAt(i))) return i == from + 1 ? i : i - 1;
            while (i < text.length() && part(text.charAt(i))) i++;
            if (i >= text.length() || text.charAt(i) != '.') return i;
            i++;
        }
    }

    public static boolean part(char c) {
        return start(c) || c >= '0' && c <= '9';
    }

    private static boolean start(char c) {
        return c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z' || c == '_';
    }
}
