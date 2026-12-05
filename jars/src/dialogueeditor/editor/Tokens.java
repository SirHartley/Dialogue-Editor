package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RuleNames;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

// the $names text can use in the open dialog: generator tokens and printing memory keys with their values, then names written in rules files
final class Tokens {

    private static final Logger log = Global.getLogger(Tokens.class);

    private static final int LIMIT = 200;
    private static final int PREFIX = 0;
    private static final int INSIDE = 1;
    private static final int SCATTERED = 2;

    private final List<Token> live;
    private final Set<String> known;
    private final Supplier<List<Token>> written;
    private List<Token> all;
    private Set<String> writtenNames;

    // value is null for a name no memory of the dialog holds
    record Token(String name, String value, String source, int rank) {
    }

    record Match(Token token, boolean[] hit) {
    }

    record Span(int start, int end, boolean known) {
    }

    private record Scored(Token token, int kind, int at, int exact) {
    }

    // known also takes the names that are set but do not print, and the short form of keys outside local memory
    Tokens(List<Token> live, Set<String> known, Supplier<List<Token>> written) {
        this.live = live;
        this.known = known;
        this.written = written;
        for (Token token : live) known.add(token.name());
    }

    static Tokens of(String ruleId, InteractionDialogAPI dialog) {
        List<Token> live = new ArrayList<>();
        Set<String> known = new HashSet<>();
        Map<String, MemoryAPI> memory = LiveRules.memory(dialog);
        if (memory == null) return new Tokens(live, known, Tokens::written);
        try {
            Map<String, String> generated = Global.getSector().getRules().getTokenReplacements(ruleId, dialog.getInteractionTarget(), memory);
            for (Map.Entry<String, String> token : generated.entrySet()) {
                if (token.getKey().startsWith("$")) live.add(new Token(token.getKey(), String.valueOf(token.getValue()), "token", 0));
            }
        } catch (RuntimeException ex) {
            log.warn("Dialogue editor could not read the token generators", ex);
        }
        // Misc.replaceTokensFromMemory prints String, Boolean, Float and Integer values, as $key and as $memory.key
        for (Map.Entry<String, MemoryAPI> entry : memory.entrySet()) {
            boolean local = MemKeys.LOCAL.equals(entry.getKey());
            for (String key : entry.getValue().getKeys()) {
                if (!key.startsWith("$")) continue;
                String name = local ? key : "$" + entry.getKey() + "." + key.substring(1);
                known.add(key);
                known.add(name);
                Object value = entry.getValue().get(key);
                if (value == null) value = "null";
                if (value instanceof String || value instanceof Boolean || value instanceof Float || value instanceof Integer) {
                    live.add(new Token(name, value.toString(), entry.getKey(), local ? 1 : 2));
                }
            }
        }
        return new Tokens(live, known, Tokens::written);
    }

    private static List<Token> written() {
        List<Token> result = new ArrayList<>();
        for (RuleFiles.Names file : RuleFiles.names()) {
            boolean vanilla = file.file().vanilla();
            for (String name : file.names()) result.add(new Token(name, null, vanilla ? "vanilla" : "rules", vanilla ? 4 : 3));
        }
        return result;
    }

    // rules files are read on the first list or the first name no memory knows
    private List<Token> all() {
        if (all != null) return all;
        all = new ArrayList<>(live);
        Set<String> seen = new HashSet<>();
        for (Token token : live) seen.add(token.name());
        writtenNames = new HashSet<>();
        for (Token token : written.get()) {
            writtenNames.add(token.name());
            if (seen.add(token.name())) all.add(token);
        }
        return all;
    }

    // typed is what stands between the $ and the caret; names that start with it, then names that hold it, then names with its letters in order
    List<Match> match(String typed) {
        return match(all(), typed, 1, true);
    }

    // skip is the length of the sign in front of the names, 1 for the $; loose also takes names with the typed letters in order
    static List<Match> match(List<Token> pool, String typed, int skip, boolean loose) {
        String query = typed.toLowerCase(Locale.ROOT);
        List<Scored> scored = new ArrayList<>();
        for (Token token : pool) {
            String name = token.name().substring(skip);
            String low = name.toLowerCase(Locale.ROOT);
            int key = name.indexOf('.') + 1;
            int at;
            int kind;
            if (low.startsWith(query)) {
                at = 0;
                kind = PREFIX;
            } else if (key > 0 && low.startsWith(query, key)) {
                at = key;
                kind = PREFIX;
            } else if ((at = low.indexOf(query)) >= 0) {
                kind = INSIDE;
            } else if (loose && scattered(low, query, 0, null)) {
                kind = SCATTERED;
            } else continue;
            scored.add(new Scored(token, kind, at, kind != SCATTERED && name.startsWith(typed, at) ? 0 : 1));
        }
        scored.sort(Comparator.comparingInt(Scored::kind).thenComparingInt(s -> s.token().rank()).thenComparingInt(Scored::exact)
                .thenComparingInt(s -> query.isEmpty() ? 0 : s.token().name().length())
                .thenComparing(s -> s.token().name(), String.CASE_INSENSITIVE_ORDER).thenComparing(s -> s.token().name()));

        List<Match> result = new ArrayList<>();
        for (Scored pick : scored.subList(0, Math.min(LIMIT, scored.size()))) {
            boolean[] hit = new boolean[pick.token().name().length()];
            if (pick.kind() == SCATTERED) scattered(pick.token().name().substring(skip).toLowerCase(Locale.ROOT), query, skip, hit);
            else for (int i = 0; i < query.length(); i++) hit[skip + pick.at() + i] = true;
            result.add(new Match(pick.token(), hit));
        }
        return result;
    }

    // hit is indexed with the sign in front of the name at 0
    private static boolean scattered(String name, String query, int skip, boolean[] hit) {
        int at = 0;
        for (int i = 0; i < query.length(); i++) {
            at = name.indexOf(query.charAt(i), at);
            if (at < 0) return false;
            if (hit != null) hit[at + skip] = true;
            at++;
        }
        return true;
    }

    // the engine replaces the longest name the text starts with at a $, so a known span can end inside a word
    List<Span> spans(CharSequence text) {
        List<Span> spans = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != '$') continue;
            int end = RuleNames.end(text, i);
            if (end == i + 1) continue;
            int knownEnd = prefix(known, text, i, end);
            if (knownEnd < 0) {
                all();
                knownEnd = prefix(writtenNames, text, i, end);
            }
            spans.add(knownEnd < 0 ? new Span(i, end, false) : new Span(i, knownEnd, true));
            i = end - 1;
        }
        return spans;
    }

    private static int prefix(Set<String> names, CharSequence text, int start, int end) {
        String name = text.subSequence(start, end).toString();
        for (int length = name.length(); length > 1; length--) {
            if (names.contains(name.substring(0, length))) return start + length;
        }
        return -1;
    }

    // status line for the first name nothing knows, null when all are known; the name at typing is still being written
    String unknown(CharSequence text, int typing) {
        for (Span span : spans(text)) {
            if (span.known() || span.start() == typing) continue;
            String name = text.subSequence(span.start(), span.end()).toString();
            String closest = closest(name);
            return name + " is not a known token." + (closest == null ? "" : " Closest: " + closest);
        }
        return null;
    }

    private String closest(String name) {
        List<String> names = new ArrayList<>();
        for (Token token : all()) names.add(token.name());
        return closest(name, names);
    }

    // the name one or two edits away, the nearest in letters and then in case; null when none is that near
    static String closest(String name, Collection<String> names) {
        String low = name.toLowerCase(Locale.ROOT);
        int limit = name.length() <= 5 ? 1 : 2;
        String best = null;
        int bestDistance = limit + 1;
        int bestCased = Integer.MAX_VALUE;
        for (String other : names) {
            if (Math.abs(other.length() - name.length()) > limit) continue;
            int distance = distance(low, other.toLowerCase(Locale.ROOT), bestDistance + 1);
            if (distance > bestDistance || distance > limit) continue;
            int cased = distance(name, other, Integer.MAX_VALUE);
            if (distance < bestDistance || cased < bestCased) {
                best = other;
                bestDistance = distance;
                bestCased = cased;
            }
        }
        return best;
    }

    // edit distance, cut off once every cell of a row reaches the limit
    private static int distance(String a, String b, int limit) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previous[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            int low = current[0];
            for (int j = 1; j <= b.length(); j++) {
                int change = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(change, Math.min(previous[j], current[j - 1]) + 1);
                low = Math.min(low, current[j]);
            }
            if (low >= limit) return limit;
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }
}
