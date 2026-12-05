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
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

// java.nio.file.Files and java.io.File are blocked by the script class loader, FileChannel is not
public final class RuleFiles {

    private static final String RULES_FOLDER = "data/campaign/";

    // the game's own files change only through write while the game runs
    private static final Map<Path, byte[]> vanillaBytes = new HashMap<>();
    private static final Map<Path, Set<String>> names = new HashMap<>();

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
            names.remove(file.path());
        } catch (NoSuchFileException ex) {
            throw new IOException("the mod has no folder for " + file.relative() + ", create it first");
        }
    }
}
