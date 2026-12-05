package dialogueeditor.editor;

import dialogueeditor.rules.RowChecks;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

// staged cell changes, written to the files on save; kept until saved so closing the editor loses nothing
public final class PendingEdits {

    // live: the running game already has the change, so Save need not load the file again. before and after are the cell around this edit, kept for EditJournal
    public record Edit(RuleFiles.RuleFile file, String rowId, String column, UnaryOperator<String> change, String note, boolean text, boolean live,
                       String before, String after, boolean restored) {

    }

    // a whole row for another file; cells are the origin's when the copy was made, edits come on top
    public record Copy(RuleFiles.Source origin, RuleFiles.RuleFile target, Map<String, String> cells) {

    }

    // a row no file holds yet; behind is the id of the row it goes after, null for the end of the file. the cells change until Save
    public static final class Added {

        private final RuleFiles.RuleFile file;
        private final String behind;
        private final List<String> header;
        private final Map<String, String> cells;

        public Added(RuleFiles.RuleFile file, String behind, List<String> header, Map<String, String> cells) {
            this.file = file;
            this.behind = behind;
            this.header = header;
            this.cells = cells;
        }

        public RuleFiles.RuleFile file() {
            return file;
        }

        public String behind() {
            return behind;
        }

        public List<String> header() {
            return header;
        }

        public Map<String, String> cells() {
            return cells;
        }

        public String cell(String column) {
            return cells.getOrDefault(column, "");
        }
    }

    // a file the last save wrote that the running game has to load again; problem names the row that would stop it loading, null when none does
    public record Written(RuleFiles.RuleFile file, String problem) {

    }

    private static final List<Edit> edits = new ArrayList<>();
    private static final List<Copy> copies = new ArrayList<>();
    private static final List<Added> added = new ArrayList<>();
    private static final List<Written> written = new ArrayList<>();
    // target path and row id of every copy made since the game started, with the mod the row came from and the rules path
    private static final Map<String, String[]> copied = new HashMap<>();
    // files with a staged change that no longer applies, until Reload file or a save of that file
    private static final Set<Path> stuck = new HashSet<>();

    private PendingEdits() {
    }

    public static void add(Edit edit) {
        edits.add(edit);
        EditJournal.store();
    }

    public static List<Edit> edits() {
        return new ArrayList<>(edits);
    }

    public static List<Copy> copies() {
        return new ArrayList<>(copies);
    }

    // a row with an edit from the last session; the game shows it once Save loads the file
    public static boolean restored(RuleFiles.Source source) {
        for (Edit edit : edits) {
            if (edit.restored() && edit.file().path().equals(source.file().path()) && edit.rowId().equals(source.rowId())) return true;
        }
        return false;
    }

    // the cells of a new row changed in place
    public static void changed() {
        EditJournal.store();
    }

    // a reopened editor reads the files again, so unsaved edits are played onto the fresh cells
    public static void replay(RuleFiles.Source source) {
        for (Edit edit : edits) {
            if (!edit.file().path().equals(source.file().path()) || !edit.rowId().equals(source.rowId())) continue;
            try {
                source.cell(edit.column(), edit.change().apply(source.cell(edit.column())));
            } catch (RowEdits.EditException ex) {
                stuck.add(source.file().path());
                throw ex;
            }
        }
    }

    public static boolean stuck(RuleFiles.RuleFile file) {
        if (!stuck.contains(file.path())) return false;
        for (Edit edit : edits) {
            if (edit.file().path().equals(file.path())) return true;
        }
        for (Copy copy : copies) {
            if (copy.target().path().equals(file.path())) return true;
        }
        for (Added row : added) {
            if (row.file().path().equals(file.path())) return true;
        }
        return false;
    }

    // reads the file again and keeps the staged changes that still apply to it, in order; returns the ones dropped
    public static List<String> reload(RuleFiles.RuleFile file) throws IOException {
        stuck.remove(file.path());
        RulesCsv csv = RuleFiles.exists(file) ? RulesCsv.parse(RuleFiles.read(file.path())) : null;
        List<String> dropped = new ArrayList<>();
        Map<String, Map<String, String>> rows = new HashMap<>();
        for (Copy copy : new ArrayList<>(copies)) {
            if (!copy.target().path().equals(file.path())) continue;
            if (csv != null && csv.row(copy.origin().rowId()) != null) {
                copies.remove(copy);
                dropped.add("copy of " + copy.origin().rowId() + " (the file has that row now)");
            } else {
                rows.put(copy.origin().rowId(), new HashMap<>(copy.cells()));
            }
        }
        for (Added row : new ArrayList<>(added)) {
            String id = row.cell("id").trim();
            if (!row.file().path().equals(file.path()) || csv == null || csv.row(id) == null) continue;
            added.remove(row);
            dropped.add("new row " + id + " (the file has that id now)");
        }
        for (Edit edit : new ArrayList<>(edits)) {
            if (!edit.file().path().equals(file.path())) continue;
            Map<String, String> cells = rows.computeIfAbsent(edit.rowId(), id -> cellsOf(csv, id));
            String problem = cells == null ? "the row is gone" : null;
            if (problem == null) {
                try {
                    cells.put(edit.column(), edit.change().apply(cells.getOrDefault(edit.column(), "")));
                } catch (RowEdits.EditException ex) {
                    problem = ex.getMessage();
                }
            }
            if (problem == null) continue;
            edits.remove(edit);
            String line = edit.rowId() + " " + edit.note() + " (" + problem + ")";
            if (!dropped.contains(line)) dropped.add(line);
        }
        EditJournal.store();
        return dropped;
    }

    private static Map<String, String> cellsOf(RulesCsv csv, String id) {
        RulesCsv.Row row = csv == null ? null : csv.row(id);
        if (row == null) return null;
        Map<String, String> cells = new HashMap<>();
        for (String column : csv.header()) cells.put(column, value(row, Map.of(), csv.column(column)));
        return cells;
    }

    // what in the file as it is now would stop the game loading it, null when nothing does
    public static String loadProblem(RuleFiles.RuleFile file) throws IOException {
        if (!RuleFiles.exists(file)) return null;
        return loadProblem(RulesCsv.parse(RuleFiles.read(file.path())), Map.of(), Set.of());
    }

    public static void add(Copy copy) {
        copies.add(copy);
        copied.put(key(copy.target(), copy.origin().rowId()), new String[]{copy.origin().file().modName(), copy.target().relative()});
        EditJournal.store();
    }

    public static void add(Added row) {
        added.add(row);
        EditJournal.store();
    }

    public static void remove(Added row) {
        added.remove(row);
        EditJournal.store();
    }

    public static List<Added> added() {
        return new ArrayList<>(added);
    }

    public static List<Written> written() {
        return new ArrayList<>(written);
    }

    // the game read the path again, so the copies in it are loaded now, and edits not saved yet are no longer in the game
    public static void loaded(String relative) {
        copied.values().removeIf(copy -> copy[1].equals(relative));
        edits.replaceAll(edit -> !edit.live() || !edit.file().relative().equals(relative) ? edit
                : new Edit(edit.file(), edit.rowId(), edit.column(), edit.change(), edit.note(), edit.text(), false, edit.before(), edit.after(), edit.restored()));
    }

    // the row in its new file while a copy of the looked up row waits for Save
    public static RuleFiles.Source copyOf(RuleFiles.Source source) {
        for (Copy copy : copies) {
            RuleFiles.Source origin = copy.origin();
            if (origin.file().path().equals(source.file().path()) && origin.rowId().equals(source.rowId())) return origin.copyTo(copy.target(), copy.cells());
        }
        return null;
    }

    // the mod a row was copied from this session, null for any other row
    public static String copiedFrom(RuleFiles.Source source) {
        String[] copy = copied.get(key(source.file(), source.rowId()));
        return copy == null ? null : copy[0];
    }

    private static String key(RuleFiles.RuleFile file, String rowId) {
        return file.path() + "\n" + rowId;
    }

    public static int size() {
        return edits.size() + copies.size() + added.size();
    }

    // one line per file with what Save writes there, in the order Save writes them
    public static List<String> summary() {
        Map<Path, RuleFiles.RuleFile> files = new LinkedHashMap<>();
        Map<Path, Set<String>> rows = new HashMap<>();
        Map<Path, int[]> counts = new HashMap<>();
        Map<Path, Boolean> load = new HashMap<>();
        for (Copy copy : copies) {
            files.putIfAbsent(copy.target().path(), copy.target());
            counts.computeIfAbsent(copy.target().path(), key -> new int[2])[0]++;
            load.put(copy.target().path(), true);
        }
        for (Added row : added) {
            files.putIfAbsent(row.file().path(), row.file());
            counts.computeIfAbsent(row.file().path(), key -> new int[2])[1]++;
            load.put(row.file().path(), true);
        }
        for (Edit edit : edits) {
            files.putIfAbsent(edit.file().path(), edit.file());
            rows.computeIfAbsent(edit.file().path(), key -> new HashSet<>()).add(edit.rowId());
            load.merge(edit.file().path(), !edit.live(), Boolean::logicalOr);
        }
        List<String> lines = new ArrayList<>();
        for (RuleFiles.RuleFile file : files.values()) {
            List<String> parts = new ArrayList<>();
            int edited = rows.getOrDefault(file.path(), Set.of()).size();
            int[] count = counts.getOrDefault(file.path(), new int[2]);
            if (edited > 0) parts.add(edited + (edited == 1 ? " row edited" : " rows edited"));
            if (count[1] > 0) parts.add(count[1] + (count[1] == 1 ? " new row" : " new rows"));
            if (count[0] > 0) parts.add(count[0] + (count[0] == 1 ? " row copy" : " row copies"));
            String line = file.label() + ", " + String.join(", ", parts);
            if (ModLocks.locked(file.modId())) line += ". Locked in the Mods tab, not saved";
            else if (load.getOrDefault(file.path(), false)) line += ". Loads the file again";
            lines.add(line);
        }
        return lines;
    }

    public static void clear() {
        edits.clear();
        copies.clear();
        added.clear();
        EditJournal.store();
    }

    // one line per file; a file that fails keeps its edits and the others still save
    public static List<String> save() {
        written.clear();
        Map<Path, RuleFiles.RuleFile> files = new LinkedHashMap<>();
        for (Copy copy : copies) files.putIfAbsent(copy.target().path(), copy.target());
        for (Added row : added) files.putIfAbsent(row.file().path(), row.file());
        for (Edit edit : edits) files.putIfAbsent(edit.file().path(), edit.file());
        List<String> report = new ArrayList<>();
        for (RuleFiles.RuleFile file : files.values()) {
            List<Copy> rows = new ArrayList<>();
            for (Copy copy : copies) {
                if (copy.target().path().equals(file.path())) rows.add(copy);
            }
            List<Added> news = new ArrayList<>();
            for (Added row : added) {
                if (row.file().path().equals(file.path())) news.add(row);
            }
            List<Edit> group = new ArrayList<>();
            boolean reload = !news.isEmpty() || !rows.isEmpty();
            for (Edit edit : edits) {
                if (!edit.file().path().equals(file.path())) continue;
                group.add(edit);
                reload |= !edit.live();
            }
            try {
                if (ModLocks.locked(file.modId())) throw new RowEdits.EditException("locked in the Mods tab");
                String[] problem = new String[1];
                int count = save(file, rows, news, group, reload ? problem : null);
                copies.removeAll(rows);
                added.removeAll(news);
                edits.removeAll(group);
                stuck.remove(file.path());
                report.add("Saved " + count + (count == 1 ? " row to " : " rows to ") + file.label());
                if (reload) written.add(new Written(file, problem[0]));
            } catch (IOException | RuntimeException ex) {
                if (!ModLocks.locked(file.modId())) stuck.add(file.path());
                report.add("Not saved, " + file.label() + ": " + ex.getMessage());
            }
        }
        EditJournal.store();
        return report;
    }

    // problem, when given, takes the first row of the written file the game's loader would stop on
    private static int save(RuleFiles.RuleFile file, List<Copy> rows, List<Added> news, List<Edit> group, String[] problem) throws IOException {
        byte[] bytes;
        if (RuleFiles.exists(file)) bytes = RuleFiles.read(file.path());
        else if (!rows.isEmpty()) bytes = RulesCsv.blank(rows.get(0).origin().header());
        else if (!news.isEmpty()) bytes = RulesCsv.blank(news.get(0).header());
        else throw new RowEdits.EditException("the file is gone");
        RulesCsv csv = RulesCsv.parse(bytes);
        Set<String> fresh = new HashSet<>();
        for (Copy copy : rows) {
            if (csv.row(copy.origin().rowId()) != null) throw new RowEdits.EditException("row " + copy.origin().rowId() + " is already in the file");
            csv = RulesCsv.parse(csv.append(copy.cells()));
            fresh.add(copy.origin().rowId());
        }
        // rows added behind the same row keep the order they were made in
        Map<String, String> last = new HashMap<>();
        for (Added row : news) {
            String id = row.cell("id").trim();
            if (id.isEmpty()) throw new RowEdits.EditException("a new row has no id");
            if (csv.row(id) != null) throw new RowEdits.EditException("row " + id + " is already in the file");
            Map<String, String> cells = new HashMap<>(row.cells());
            if (csv.column("notes") >= 0) cells.put("notes", RowEdits.addReview(cells.getOrDefault("notes", ""), List.of("new row"), ""));
            else cells.put("script", RowEdits.addReview(cells.getOrDefault("script", ""), List.of("new row"), "# "));
            RulesCsv.Row behind = row.behind() == null ? null : csv.row(last.getOrDefault(row.behind(), row.behind()));
            csv = RulesCsv.parse(csv.insert(behind, cells));
            if (row.behind() != null) last.put(row.behind(), id);
            fresh.add(id);
        }
        Map<RulesCsv.Row, Map<Integer, String>> cells = new LinkedHashMap<>();
        Map<RulesCsv.Row, List<String>> notes = new LinkedHashMap<>();
        Map<RulesCsv.Row, Boolean> textChanged = new HashMap<>();
        for (Edit edit : group) {
            RulesCsv.Row row = csv.row(edit.rowId());
            if (row == null) throw new RowEdits.EditException("row " + edit.rowId() + " is no longer in the file");
            int column = column(csv, edit.column());
            Map<Integer, String> changed = cells.computeIfAbsent(row, key -> new HashMap<>());
            changed.put(column, edit.change().apply(value(row, changed, column)));
            notes.computeIfAbsent(row, key -> new ArrayList<>()).add(edit.note());
            if (edit.text()) textChanged.put(row, true);
        }

        int notesColumn = csv.column("notes");
        int scriptColumn = column(csv, "script");
        for (var entry : notes.entrySet()) {
            RulesCsv.Row row = entry.getKey();
            Map<Integer, String> changed = cells.get(row);
            List<String> items = new ArrayList<>(entry.getValue());
            if (textChanged.containsKey(row) && !items.contains("highlights") && RowEdits.hasHighlights(value(row, changed, scriptColumn))) items.add("check highlights");
            if (notesColumn >= 0) changed.put(notesColumn, RowEdits.addReview(value(row, changed, notesColumn), items, ""));
            else changed.put(scriptColumn, RowEdits.addReview(value(row, changed, scriptColumn), items, "# "));
        }
        if (problem != null) problem[0] = loadProblem(csv, cells, fresh);
        RuleFiles.write(file, cells.isEmpty() ? csv.bytes() : csv.write(cells));
        Set<RulesCsv.Row> touched = new HashSet<>(cells.keySet());
        for (String id : fresh) touched.add(csv.row(id));
        return touched.size();
    }

    // the first row the game's loader would stop on, with the reason. a row this save changed or added stops the save; any other row only stops the file being loaded again
    private static String loadProblem(RulesCsv csv, Map<RulesCsv.Row, Map<Integer, String>> cells, Set<String> fresh) {
        int id = column(csv, "id");
        int conditions = column(csv, "conditions");
        int script = column(csv, "script");
        int options = column(csv, "options");
        Map<String, RulesCsv.Row> seen = new HashMap<>();
        for (RulesCsv.Row row : csv.rows()) {
            if (row.comment()) continue;
            Map<Integer, String> changed = cells.getOrDefault(row, Map.of());
            String rowId = value(row, changed, id);
            if (rowId.isEmpty()) continue;
            RulesCsv.Row first = seen.putIfAbsent(rowId, row);
            boolean ours = cells.containsKey(row) || fresh.contains(rowId) || first != null && cells.containsKey(first);
            String problem = first != null ? "is in the file twice." : RowChecks.row(value(row, changed, conditions), value(row, changed, script), value(row, changed, options));
            if (problem == null) problem = LiveRules.unknownCommand("Conditions", value(row, changed, conditions));
            if (problem == null) problem = LiveRules.unknownCommand("Script", value(row, changed, script));
            if (problem == null) continue;
            problem = "row " + rowId + (first != null ? " " : ": ") + problem;
            if (ours) throw new RowEdits.EditException(problem);
            return problem;
        }
        return null;
    }

    private static int column(RulesCsv csv, String name) {
        int column = csv.column(name);
        if (column < 0) throw new RowEdits.EditException("the file has no " + name + " column");
        return column;
    }

    private static String value(RulesCsv.Row row, Map<Integer, String> changed, int column) {
        if (changed.containsKey(column)) return changed.get(column);
        String value = row.value(column);
        return value == null ? "" : value;
    }
}
