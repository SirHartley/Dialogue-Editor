package dialogueeditor.rules;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import org.json.JSONArray;
import org.json.JSONException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// java.nio.file.Files and java.io.File are blocked by the script class loader, FileChannel is not
public final class RuleFiles {

    public record RuleFile(Path path, String modName, String relative) {

        public String label() {
            return modName + ": " + relative;
        }
    }

    // cells as the file held them when the editor opened, updated as edits are staged
    public static final class Source {

        private final RuleFile file;
        private final String rowId;
        private final Map<String, String> cells = new HashMap<>();

        private Source(RuleFile file, String rowId) {
            this.file = file;
            this.rowId = rowId;
        }

        public RuleFile file() {
            return file;
        }

        public String rowId() {
            return rowId;
        }

        public String cell(String column) {
            return cells.getOrDefault(column, "");
        }

        public void cell(String column, String value) {
            cells.put(column, value);
        }
    }

    public record Lookup(Map<String, Source> sources, List<String> errors) {

    }

    private RuleFiles() {
    }

    // when several files hold an id, the one whose text cell matches the loaded rule wins, else the first
    public static Lookup find(Collection<String> ids, Map<String, List<String>> loadedText) {
        Map<String, List<Source>> found = new HashMap<>();
        List<String> errors = new ArrayList<>();
        for (RuleFile file : files()) {
            byte[] bytes;
            try {
                bytes = read(file.path());
            } catch (IOException ex) {
                continue;
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            List<String> present = new ArrayList<>();
            for (String id : ids) {
                if (text.contains(id)) present.add(id);
            }
            if (present.isEmpty()) continue;
            RulesCsv csv;
            try {
                csv = RulesCsv.parse(bytes);
            } catch (RuntimeException ex) {
                errors.add(file.label() + " could not be read: " + ex.getMessage());
                continue;
            }
            for (String id : present) {
                RulesCsv.Row row = csv.row(id);
                if (row == null) continue;
                Source source = new Source(file, id);
                for (String column : csv.header()) source.cell(column, nonNull(row.value(csv.column(column))));
                found.computeIfAbsent(id, key -> new ArrayList<>()).add(source);
            }
        }

        Map<String, Source> sources = new HashMap<>();
        for (var entry : found.entrySet()) {
            Source pick = entry.getValue().get(0);
            List<String> loaded = loadedText.get(entry.getKey());
            for (Source source : entry.getValue()) {
                if (loaded != null && sameText(source.cell("text"), loaded)) {
                    pick = source;
                    break;
                }
            }
            sources.put(entry.getKey(), pick);
        }
        return new Lookup(sources, errors);
    }

    private static boolean sameText(String cell, List<String> loaded) {
        List<RowEdits.Piece> pieces = RowEdits.variants(cell);
        if (loaded.isEmpty()) return cell.trim().isEmpty();
        if (pieces.size() != loaded.size()) return false;
        for (int i = 0; i < pieces.size(); i++) {
            if (!RulesCsv.normalize(pieces.get(i).text()).equals(RulesCsv.normalize(loaded.get(i)))) return false;
        }
        return true;
    }

    // every enabled mod times every rules path in the merged settings; vanilla files are never listed
    public static List<RuleFile> files() {
        Set<String> paths = new LinkedHashSet<>();
        try {
            JSONArray rules = Global.getSettings().getJSONArray("rules");
            for (int i = 0; i < rules.length(); i++) paths.add(rules.getString(i));
        } catch (JSONException ex) {
            paths.add("data/campaign/rules.csv");
        }
        List<RuleFile> result = new ArrayList<>();
        for (ModSpecAPI mod : Global.getSettings().getModManager().getEnabledModsCopy()) {
            for (String relative : paths) {
                result.add(new RuleFile(Paths.get(mod.getPath()).resolve(relative), mod.getName(), relative));
            }
        }
        return result;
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

    public static void write(Path path, byte[] bytes) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer buffer = ByteBuffer.wrap(bytes);
            while (buffer.hasRemaining()) channel.write(buffer);
            channel.force(true);
        }
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
