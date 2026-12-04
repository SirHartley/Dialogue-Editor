package dialogueeditor.rules;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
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

// java.nio.file.Files and java.io.File are blocked by the script class loader, FileChannel is not
public final class RuleFiles {

    private static final String RULES_FOLDER = "data/campaign/";

    // the game's own files do not change while it runs
    private static final Map<Path, byte[]> vanillaBytes = new HashMap<>();

    public record RuleFile(Path path, String modName, String relative, boolean vanilla, boolean replaces) {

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
        private final Map<String, String> cells = new HashMap<>();

        private Source(RuleFile file, String rowId, int line, List<RuleFile> dropped) {
            this.file = file;
            this.rowId = rowId;
            this.line = line;
            this.dropped = dropped;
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
            for (String column : copy.csv().header()) source.cell(column, copy.cell(column));
            lookup.sources.put(key(rule.id(), rule.trigger()), source);
        }
        return lookup;
    }

    private static String key(String id, String trigger) {
        return trigger == null ? id : id + "\n" + trigger;
    }

    // per rules path of the merged settings: enabled mods in load order, then the game's own copy, which is never written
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
                        mod.getFullOverrides().contains(relative)));
            }
            // the game runs in its core folder
            result.add(new RuleFile(Paths.get(relative), "Vanilla", relative, true, false));
        }
        return result;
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
        if (file.vanilla()) throw new IOException("the game's own files are never written");
        try (FileChannel channel = FileChannel.open(file.path(), StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
        }
    }
}
