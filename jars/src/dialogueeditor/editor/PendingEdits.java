package dialogueeditor.editor;

import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RulesCsv;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

// staged cell changes, written to the files on save; kept until saved so closing the editor loses nothing
public final class PendingEdits {

    public record Edit(RuleFiles.RuleFile file, String rowId, String column, UnaryOperator<String> change, String note, boolean text) {

    }

    private static final List<Edit> edits = new ArrayList<>();

    private PendingEdits() {
    }

    public static void add(Edit edit) {
        edits.add(edit);
    }

    // a reopened editor reads the files again, so unsaved edits are played onto the fresh cells
    public static void replay(RuleFiles.Source source) {
        for (Edit edit : edits) {
            if (edit.file().path().equals(source.file().path()) && edit.rowId().equals(source.rowId())) {
                source.cell(edit.column(), edit.change().apply(source.cell(edit.column())));
            }
        }
    }

    public static int size() {
        return edits.size();
    }

    public static void clear() {
        edits.clear();
    }

    // one line per file; a file that fails keeps its edits and the others still save
    public static List<String> save() {
        Map<Path, List<Edit>> byFile = new LinkedHashMap<>();
        for (Edit edit : edits) byFile.computeIfAbsent(edit.file().path(), key -> new ArrayList<>()).add(edit);
        List<String> report = new ArrayList<>();
        for (List<Edit> group : byFile.values()) {
            RuleFiles.RuleFile file = group.get(0).file();
            try {
                int rows = save(file, group);
                edits.removeAll(group);
                report.add("Saved " + rows + (rows == 1 ? " row to " : " rows to ") + file.label());
            } catch (IOException | RuntimeException ex) {
                report.add("Not saved, " + file.label() + ": " + ex.getMessage());
            }
        }
        return report;
    }

    private static int save(RuleFiles.RuleFile file, List<Edit> group) throws IOException {
        RulesCsv csv = RulesCsv.parse(RuleFiles.read(file.path()));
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
            if (textChanged.containsKey(row) && RowEdits.hasHighlights(value(row, changed, scriptColumn))) items.add("check highlights");
            if (notesColumn >= 0) changed.put(notesColumn, RowEdits.addReview(value(row, changed, notesColumn), items, ""));
            else changed.put(scriptColumn, RowEdits.addReview(value(row, changed, scriptColumn), items, "# "));
        }
        RuleFiles.write(file.path(), csv.write(cells));
        return cells.size();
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
