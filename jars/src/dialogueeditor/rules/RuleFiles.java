package dialogueeditor.rules;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// java.nio.file.Files and java.io.File are blocked by the script class loader, FileChannel is not
public final class RuleFiles {

    private static final String RULES_FOLDER = "data/campaign/";

    // the game's own files change only through write while the game runs
    private static final Map<Path, byte[]> vanillaBytes = new HashMap<>();
    private static final Map<Path, Set<String>> names = new HashMap<>();
    private static final Map<Path, List<String[]>> heads = new HashMap<>();
    private static final Map<Path, Words> words = new HashMap<>();
    // hash of a file's bytes when the game last loaded its path, and when find last read it
    private static final Map<Path, Integer> loadedHash = new HashMap<>();
    private static final Map<Path, Integer> readHash = new HashMap<>();

    // the trigger of an option click; a row answers the option its conditions compare $option with
    public static final String CLICK = "DialogOptionSelected";
    public static final Pattern OPTION = Pattern.compile("\\$option\\s*==\\s*(\\S+)");
    private static final String[] SEARCHED = {"text", "options", "script", "conditions", "trigger", "id"};

    // order is the mod's place in the load order; modId is null and order is last for the game's own files
    public record RuleFile(Path path, String modName, String relative, boolean vanilla, boolean replaces, String modId, int order) {

        public String label() {
            return modName + ": " + relative;
        }

        public String shortName() {
            return relative.startsWith(RULES_FOLDER) ? relative.substring(RULES_FOLDER.length()) : relative;
        }
    }

    // cells as the file held them when the editor opened, updated as edits are staged
    public static final class Source {

        private final RuleFile file;
        private final String rowId;
        private final int line;
        private final List<RuleFile> dropped;
        private final List<String> header = new ArrayList<>();
        private final Map<String, String> cells = new HashMap<>();

        private Source(RuleFile file, String rowId, int line, List<RuleFile> dropped) {
            this.file = file;
            this.rowId = rowId;
            this.line = line;
            this.dropped = dropped;
        }

        // the row as it will sit in another file once a pending copy is saved; line 0 until then
        public Source copyTo(RuleFile target, Map<String, String> cells) {
            List<RuleFile> others = new ArrayList<>(dropped);
            others.add(0, file);
            Source copy = new Source(target, rowId, 0, others);
            copy.header.addAll(header);
            copy.cells.putAll(cells);
            return copy;
        }

        public Map<String, String> cells() {
            return new HashMap<>(cells);
        }

        public List<String> header() {
            return header;
        }

        public RuleFile file() {
            return file;
        }

        public String rowId() {
            return rowId;
        }

        public int line() {
            return line;
        }

        // files that hold a copy of the row the game did not load
        public List<RuleFile> dropped() {
            return dropped;
        }

        public String cell(String column) {
            return cells.getOrDefault(column, "");
        }

        public void cell(String column, String value) {
            cells.put(column, value);
        }

        public boolean matches(String trigger, List<String> text) {
            return RulesIndex.matches(cell("trigger"), cell("text"), trigger, text);
        }
    }

    public record ModFiles(String id, String name, List<String> files) {

    }

    public record ModList(List<ModFiles> withRules, int without) {

    }

    public record Names(RuleFile file, Set<String> names) {
    }

    // options map an option id to the label of the first row that adds it
    public record Words(Set<String> commands, Map<String, String> options) {

    }

    public record Candidates(List<String> ids, boolean more) {

    }

    // line is the line of the cell that holds the text, at the place of the text in it
    public record Found(Source source, String column, String line, int at) {

    }

    // trigger and text are null when the loaded rule is not known

    public record Wanted(String id, String trigger, List<String> text) {

    }

    public static final class Lookup {

        private final Map<String, Source> sources = new HashMap<>();
        private final List<String> errors = new ArrayList<>();

        public Source source(String id, String trigger) {
            return sources.get(key(id, trigger));
        }

        public Collection<Source> sources() {
            return sources.values();
        }

        public List<String> errors() {
            return errors;
        }

        // swaps a source for the one the function returns, when it returns one
        public void replace(UnaryOperator<Source> change) {
            for (var entry : sources.entrySet()) {
                Source changed = change.apply(entry.getValue());
                if (changed != null) entry.setValue(changed);
            }
        }
    }

    private RuleFiles() {
    }

    public static Lookup find(Collection<Wanted> wanted) {
        Lookup lookup = new Lookup();
        Set<String> ids = new HashSet<>();
        for (Wanted rule : wanted) ids.add(rule.id());
        List<RuleFile> files = new ArrayList<>();
        List<RulesIndex.File> parsed = new ArrayList<>();
        for (RuleFile file : files()) {
            try {
                byte[] bytes = file.vanilla() ? vanilla(file.path()) : read(file.path());
                readHash.put(file.path(), Arrays.hashCode(bytes));
                parsed.add(new RulesIndex.File(file.relative(), file.replaces(), RulesCsv.rows(bytes, ids)));
                files.add(file);
            } catch (IOException ex) {
                // most mods have no rules file
            } catch (RuntimeException ex) {
                lookup.errors.add(file.label() + " could not be read: " + ex.getMessage());
            }
        }
        for (Wanted rule : wanted) {
            RulesIndex.Pick pick = RulesIndex.pick(parsed, rule.id(), rule.trigger(), rule.text());
            if (pick == null) continue;
            RulesIndex.Copy copy = pick.loaded();
            List<RuleFile> dropped = new ArrayList<>();
            for (RulesIndex.Copy other : pick.dropped()) dropped.add(files.get(other.file()));
            Source source = new Source(files.get(copy.file()), rule.id(), copy.csv().line(copy.row()), dropped);
            source.header.addAll(copy.csv().header());
            for (String column : copy.csv().header()) source.cell(column, copy.cell(column));
            lookup.sources.put(key(rule.id(), rule.trigger()), source);
        }
        return lookup;
    }

    // the rows the game loaded for a trigger, each as its merged copy; also narrows the read to rows that hold that text too
    public static List<Source> onTrigger(String trigger, String also) {
        List<String> needles = also == null ? List.of(trigger) : List.of(trigger, also);
        Set<String> ids = new LinkedHashSet<>();
        for (RuleFile file : files()) {
            try {
                RulesCsv csv = RulesCsv.rowsWith(file.vanilla() ? vanilla(file.path()) : read(file.path()), needles);
                int id = csv.column("id");
                int column = csv.column("trigger");
                for (RulesCsv.Row row : csv.rows()) {
                    String rowId = row.value(id);
                    String rowTrigger = row.value(column);
                    if (!row.comment() && rowId != null && !rowId.isEmpty() && rowTrigger != null && rowTrigger.trim().equals(trigger)) ids.add(rowId);
                }
            } catch (IOException | RuntimeException ex) {
                // a file that can't be read has no rows to show
            }
        }
        List<Wanted> wanted = new ArrayList<>();
        for (String id : ids) wanted.add(new Wanted(id, trigger, null));
        Lookup lookup = find(wanted);
        List<Source> rows = new ArrayList<>();
        for (String id : ids) {
            Source source = lookup.source(id, trigger);
            if (source != null && source.cell("trigger").trim().equals(trigger)) rows.add(source);
        }
        return rows;
    }

    // ids of the first rows whose bytes hold the text, files in merge order; the text may sit in a copy the game did not load, so the caller checks the loaded row with held
    public static Candidates candidates(String text, int limit) {
        List<String> needles = new ArrayList<>();
        // a quote is doubled in the file
        for (String part : text.split("\"")) {
            if (!part.isBlank()) needles.add(part);
        }
        Set<String> ids = new LinkedHashSet<>();
        boolean more = false;
        for (RuleFile file : needles.isEmpty() ? List.<RuleFile>of() : files()) {
            try {
                RulesCsv csv = RulesCsv.rowsWith(bytes(file), needles, List.of(), limit + 1);
                int id = csv.column("id");
                for (RulesCsv.Row row : csv.rows()) {
                    String rowId = row.value(id);
                    if (row.comment() || rowId == null || rowId.isEmpty()) continue;
                    if (ids.size() < limit) ids.add(rowId);
                    else more |= !ids.contains(rowId);
                }
            } catch (IOException | RuntimeException ex) {
                // a file that can't be read has no rows to show
            }
        }
        return new Candidates(new ArrayList<>(ids), more);
    }

    // the first cell of the row that holds the text, case ignored; null when none does
    public static Found held(Source source, String text) {
        String wanted = text.toLowerCase(Locale.ROOT);
        for (String column : SEARCHED) {
            String cell = column.equals("id") ? source.rowId() : source.cell(column);
            int at = cell.toLowerCase(Locale.ROOT).indexOf(wanted);
            if (at < 0 || at >= cell.length()) continue;
            int start = cell.lastIndexOf('\n', at) + 1;
            int end = cell.indexOf('\n', at);
            String line = cell.substring(start, end < 0 ? cell.length() : end);
            int lead = 0;
            while (lead < at - start && Character.isWhitespace(line.charAt(lead))) lead++;
            return new Found(source, column, line.substring(lead).stripTrailing(), at - start - lead);
        }
        return null;
    }

    // rows per trigger over all rules files, an id counted once; a file is scanned once until forgetNames or a write
    public static Map<String, Integer> triggers() {
        Map<String, Set<String>> ids = new TreeMap<>();
        for (RuleFile file : files()) {
            List<String[]> rows = heads.get(file.path());
            if (rows == null) {
                try {
                    rows = RulesCsv.heads(bytes(file));
                } catch (IOException ex) {
                    continue;
                } catch (RuntimeException ex) {
                    rows = List.of();
                }
                heads.put(file.path(), rows);
            }
            for (String[] row : rows) ids.computeIfAbsent(row[1], trigger -> new HashSet<>()).add(row[0]);
        }
        Map<String, Integer> counts = new TreeMap<>();
        for (var entry : ids.entrySet()) counts.put(entry.getKey(), entry.getValue().size());
        return counts;
    }

    // the commands the conditions and scripts of each rules file run and the options its rows add, files in merge order; a file is read once until forgetNames or a write
    public static List<Words> words() {
        List<Words> result = new ArrayList<>();
        for (RuleFile file : files()) {
            Words found = words.get(file.path());
            if (found == null) {
                try {
                    found = words(bytes(file));
                } catch (IOException ex) {
                    continue;
                } catch (RuntimeException ex) {
                    found = new Words(Set.of(), Map.of());
                }
                words.put(file.path(), found);
            }
            result.add(found);
        }
        return result;
    }

    public static Words words(byte[] bytes) {
        Set<String> commands = new HashSet<>();
        Map<String, String> options = new LinkedHashMap<>();
        for (String[] row : RulesCsv.cells(bytes, "conditions", "script", "options")) {
            for (int column = 0; column < 2; column++) {
                if (row[column].isEmpty()) continue;
                for (RowChecks.Call call : RowChecks.commands(row[column])) commands.add(call.name());
            }
            for (RowEdits.OptionRow option : RowEdits.optionRows(row[2])) {
                if (option.raw() == null && !option.id().isBlank()) options.putIfAbsent(option.id().trim(), option.text().trim());
            }
        }
        return new Words(commands, options);
    }

    // triggers that the rows answering these option clicks fire from their scripts, each with the first row that fires it
    public static Map<String, String> firedBy(Collection<String> options) {
        Map<String, String> result = new LinkedHashMap<>();
        if (options.isEmpty()) return result;
        Set<String> ids = new LinkedHashSet<>();
        for (RuleFile file : files()) {
            try {
                RulesCsv csv = RulesCsv.rowsWith(bytes(file), List.of(CLICK, "Fire"), options, Integer.MAX_VALUE);
                int id = csv.column("id");
                int trigger = csv.column("trigger");
                for (RulesCsv.Row row : csv.rows()) {
                    String rowId = row.value(id);
                    String rowTrigger = row.value(trigger);
                    if (!row.comment() && rowId != null && !rowId.isEmpty() && rowTrigger != null && rowTrigger.trim().equals(CLICK)) ids.add(rowId);
                }
            } catch (IOException | RuntimeException ex) {
                // a file that can't be read has no rows to show
            }
        }
        List<Wanted> wanted = new ArrayList<>();
        for (String id : ids) wanted.add(new Wanted(id, CLICK, null));
        Lookup lookup = find(wanted);
        for (String id : ids) {
            Source source = lookup.source(id, CLICK);
            if (source == null || !source.cell("trigger").trim().equals(CLICK)) continue;
            boolean answers = false;
            Matcher option = OPTION.matcher(source.cell("conditions"));
            while (option.find() && !answers) answers = options.contains(option.group(1));
            if (!answers) continue;
            for (RowEdits.ScriptLine line : RowEdits.script(source.cell("script"))) {
                if (fires(line) != null) result.putIfAbsent(line.arg(0), id);
            }
        }
        return result;
    }

    // the option ids of these that a row on the click trigger compares $option with, in any rules file
    public static Set<String> answered(Collection<String> options) {
        Set<String> answered = new HashSet<>();
        if (options.isEmpty()) return answered;
        for (RuleFile file : files()) {
            try {
                RulesCsv csv = RulesCsv.rowsWith(bytes(file), List.of(CLICK), options, Integer.MAX_VALUE);
                int trigger = csv.column("trigger");
                int conditions = csv.column("conditions");
                for (RulesCsv.Row row : csv.rows()) {
                    String rowTrigger = row.value(trigger);
                    if (row.comment() || rowTrigger == null || !rowTrigger.trim().equals(CLICK) || row.value(conditions) == null) continue;
                    Matcher option = OPTION.matcher(row.value(conditions));
                    while (option.find()) {
                        if (options.contains(option.group(1))) answered.add(option.group(1));
                    }
                }
            } catch (IOException | RuntimeException ex) {
                // a file that can't be read answers nothing
            }
        }
        return answered;
    }

    // line of the row with this id in the file, 0 when the file has none or can't be read
    public static int line(RuleFile file, String id) {
        try {
            RulesCsv csv = RulesCsv.rows(bytes(file), Set.of(id));
            RulesCsv.Row row = csv.row(id);
            return row == null ? 0 : csv.line(row);
        } catch (IOException | RuntimeException ex) {
            return 0;
        }
    }

    // true when a rules file of the game or an enabled mod has a row with this id
    public static boolean taken(String id) {
        for (RuleFile file : files()) {
            if (line(file, id) > 0) return true;
        }
        return false;
    }

    // the columns of the file, null when it does not exist or can't be read
    public static List<String> header(RuleFile file) {
        try {
            List<String> header = RulesCsv.rows(bytes(file), Set.<String>of()).header();
            return header.isEmpty() ? null : new ArrayList<>(header);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }

    // FireAll when a script in a rules file fires the trigger that way, else FireBest when one fires it; null when no script does
    public static String firedWith(String trigger) {
        String found = null;
        for (RuleFile file : files()) {
            try {
                RulesCsv csv = RulesCsv.rowsWith(bytes(file), List.of("Fire", trigger));
                int script = csv.column("script");
                for (RulesCsv.Row row : csv.rows()) {
                    if (row.comment()) continue;
                    for (RowEdits.ScriptLine line : RowEdits.script(row.value(script))) {
                        if (fires(line) == null || !line.arg(0).equals(trigger)) continue;
                        if (line.command().equals("FireAll")) return "FireAll";
                        found = "FireBest";
                    }
                }
            } catch (IOException | RuntimeException ex) {
                // a file that can't be read fires nothing
            }
        }
        return found;
    }

    // the trigger a script line fires by name, null for any other line
    private static String fires(RowEdits.ScriptLine line) {
        boolean fire = line.command().equals("FireBest") || line.command().equals("FireAll");
        return fire && line.arg(0) != null && !line.arg(0).startsWith("$") ? line.arg(0) : null;
    }

    private static byte[] bytes(RuleFile file) throws IOException {
        return file.vanilla() ? vanilla(file.path()) : read(file.path());
    }

    private static String key(String id, String trigger) {
        return trigger == null ? id : id + "\n" + trigger;
    }

    // per rules path of the merged settings: enabled mods in load order, then the game's own copy
    public static List<RuleFile> files() {
        Set<String> paths = new LinkedHashSet<>();
        try {
            JSONArray rules = Global.getSettings().getJSONArray("rules");
            for (int i = 0; i < rules.length(); i++) paths.add(rules.getString(i));
        } catch (JSONException ex) {
            paths.add("data/campaign/rules.csv");
        }
        // the launcher sorts enabled mods by sortString, else name, with String.compareTo; getEnabledModsCopy is in name order
        List<ModSpecAPI> mods = new ArrayList<>(Global.getSettings().getModManager().getEnabledModsCopy());
        mods.sort(Comparator.comparing(RuleFiles::sortKey));
        List<RuleFile> result = new ArrayList<>();
        for (String relative : paths) {
            for (ModSpecAPI mod : mods) {
                result.add(new RuleFile(Paths.get(mod.getPath()).resolve(relative), mod.getName(), relative, false,
                        mod.getFullOverrides().contains(relative), mod.getId(), mods.indexOf(mod)));
            }
            // the game runs in its core folder
            result.add(new RuleFile(Paths.get(relative), "Vanilla", relative, true, false, null, Integer.MAX_VALUE));
        }
        return result;
    }

    // a mod's file for a rules path, whether it exists or not; null when the mod is not enabled
    public static RuleFile fileOf(String modId, String relative) {
        for (RuleFile file : files()) {
            if (modId.equals(file.modId()) && file.relative().equals(relative)) return file;
        }
        return null;
    }

    // enabled mods that have a rules file, in load order, then the game itself (id null), and how many mods have none
    public static ModList mods() {
        Map<Integer, ModFiles> found = new TreeMap<>();
        Set<String> all = new HashSet<>();
        for (RuleFile file : files()) {
            if (!file.vanilla()) all.add(file.modId());
            if (exists(file)) found.computeIfAbsent(file.order(), key -> new ModFiles(file.modId(), file.modName(), new ArrayList<>())).files().add(file.shortName());
        }
        int mods = 0;
        for (ModFiles mod : found.values()) {
            if (mod.id() != null) mods++;
        }
        return new ModList(new ArrayList<>(found.values()), all.size() - mods);
    }

    // $names written in each rules file that exists, files in merge order; a file is scanned once until forgetNames or a write
    public static List<Names> names() {
        List<Names> result = new ArrayList<>();
        for (RuleFile file : files()) {
            Set<String> found = names.get(file.path());
            if (found == null) {
                try {
                    found = RuleNames.scan(file.vanilla() ? vanilla(file.path()) : read(file.path()));
                } catch (IOException ex) {
                    continue;
                }
                names.put(file.path(), found);
            }
            result.add(new Names(file, found));
        }
        return result;
    }

    // mods' files change outside the game; the game's own copy only through write
    public static void forgetNames() {
        names.keySet().removeIf(path -> !vanillaBytes.containsKey(path));
        heads.keySet().removeIf(path -> !vanillaBytes.containsKey(path));
        words.keySet().removeIf(path -> !vanillaBytes.containsKey(path));
    }

    public static boolean exists(RuleFile file) {
        try (FileChannel channel = FileChannel.open(file.path(), StandardOpenOption.READ)) {
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    // why a copy of the loaded row in the target file would not load, null when it would
    public static String copyBlock(RuleFile loaded, RuleFile target) {
        if (loaded.vanilla()) return null;
        if (loaded.replaces() && !target.replaces()) return loaded.modName() + " replaces " + loaded.shortName() + ", a copy would not load";
        return loaded.order() < target.order() ? loaded.modName() + " loads before " + target.modName() + ", a copy would not load" : null;
    }

    private static String sortKey(ModSpecAPI mod) {
        String sort = mod.getSortString();
        return sort == null || sort.isEmpty() ? mod.getName() : sort;
    }

    // the file changed outside the editor; the next read takes it from disk
    // the game loaded the path again, so it runs each of its files as they are now
    public static void loaded(String relative) {
        for (RuleFile file : files()) {
            if (!file.relative().equals(relative)) continue;
            try {
                loadedHash.put(file.path(), Arrays.hashCode(bytes(file)));
            } catch (IOException ex) {
                loadedHash.remove(file.path());
            }
        }
    }

    // the file changed after the game last loaded its path, as of the last find; rules loaded before can't be compared with the file
    public static boolean changedSinceLoad(RuleFile file) {
        Integer loaded = loadedHash.get(file.path());
        Integer read = readHash.get(file.path());
        return loaded != null && read != null && !loaded.equals(read);
    }

    public static void forget(RuleFile file) {
        vanillaBytes.remove(file.path());
        names.remove(file.path());
        heads.remove(file.path());
        words.remove(file.path());
    }

    private static byte[] vanilla(Path path) throws IOException {
        byte[] bytes = vanillaBytes.get(path);
        if (bytes == null) {
            bytes = read(path);
            vanillaBytes.put(path, bytes);
        }
        return bytes;
    }

    public static byte[] read(Path path) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            ByteBuffer buffer = ByteBuffer.allocate((int) channel.size());
            while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
            }
            if (buffer.hasRemaining()) throw new IOException("File shrank while reading " + path);
            return buffer.array();
        }
    }

    public static void write(RuleFile file, byte[] bytes) throws IOException {
        // creates a missing file but not a missing folder: Files and File are blocked
        try (FileChannel channel = FileChannel.open(file.path(), StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
            if (file.vanilla()) vanillaBytes.put(file.path(), bytes);
            loadedHash.remove(file.path());
            names.remove(file.path());
            heads.remove(file.path());
            words.remove(file.path());
        } catch (NoSuchFileException ex) {
            throw new IOException("the mod has no folder for " + file.relative() + ", create it first");
        }
    }
}
