package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

// unsaved edits as data in saves/common, written on every change, so a crash or a quit loses none; the next run offers them once
final class EditJournal {

    private static final Logger log = Global.getLogger(EditJournal.class);
    private static final String FILE = "dialogueeditor_pending.json";

    private static boolean asked;
    // false until the last run's file was offered, so nothing overwrites it before the user picked
    private static boolean resolved;

    private EditJournal() {
    }

    static void store() {
        if (!resolved) return;
        try {
            if (PendingEdits.size() > 0) Global.getSettings().writeTextFileToCommon(FILE, json().toString());
            else if (Global.getSettings().fileExistsInCommon(FILE)) Global.getSettings().deleteTextFileFromCommon(FILE);
        } catch (IOException | JSONException | RuntimeException ex) {
            log.warn("Dialogue editor could not store its unsaved edits", ex);
        }
    }

    // once per run, when an editor opens; restored gets the status line
    static void offer(InteractionDialogAPI dialog, Consumer<String> restored) {
        if (asked) return;
        asked = true;
        JSONObject json = read();
        int count = json == null ? 0 : json.optJSONArray("edits").length() + json.optJSONArray("copies").length() + json.optJSONArray("added").length();
        if (count == 0) {
            resolved = true;
            store();
            return;
        }
        String changes = count + (count == 1 ? " applied change that was" : " applied changes that were");
        Popup.show(dialog, new String[]{"The last session ended with " + changes + " not saved.", "Restore stages them again for Save. Discard drops them."},
                "Restore", "Discard", () -> restored.accept(restore(json)), () -> {
                    resolved = true;
                    store();
                });
    }

    private static JSONObject read() {
        try {
            if (!Global.getSettings().fileExistsInCommon(FILE)) return null;
            JSONObject json = new JSONObject(Global.getSettings().readTextFileFromCommon(FILE));
            for (String list : new String[]{"edits", "copies", "added"}) {
                if (json.optJSONArray(list) == null) json.put(list, new JSONArray());
            }
            return json;
        } catch (IOException | JSONException | RuntimeException ex) {
            log.warn("Dialogue editor could not read the unsaved edits of the last session", ex);
            return null;
        }
    }

    // restored edits replace whole cells and only where the file still holds the cell they started from; the game has none of them yet
    private static String restore(JSONObject json) {
        int restored = 0;
        int lost = 0;
        try {
            JSONArray edits = json.getJSONArray("edits");
            for (int i = 0; i < edits.length(); i++) {
                JSONObject entry = edits.getJSONObject(i);
                RuleFiles.RuleFile file = file(entry);
                if (file == null) {
                    lost++;
                    continue;
                }
                String column = entry.getString("column");
                String before = entry.optString("before", "");
                String after = entry.optString("after", "");
                PendingEdits.add(new PendingEdits.Edit(file, entry.getString("row"), column, cell -> RowEdits.replaceCell(cell, before, after, column),
                        entry.optString("note", column), entry.optBoolean("text", false), false, before, after, true));
                restored++;
            }
            JSONArray copies = json.getJSONArray("copies");
            for (int i = 0; i < copies.length(); i++) {
                JSONObject entry = copies.getJSONObject(i);
                JSONObject from = entry.getJSONObject("origin");
                RuleFiles.RuleFile target = file(entry);
                RuleFiles.RuleFile origin = file(from);
                String row = from.getString("row");
                String trigger = from.optString("trigger", "");
                RuleFiles.Source source = origin == null ? null : RuleFiles.find(List.of(new RuleFiles.Wanted(row, trigger, null))).source(row, trigger);
                if (target == null || source == null || !source.file().path().equals(origin.path())) {
                    lost++;
                    continue;
                }
                PendingEdits.add(new PendingEdits.Copy(source, target, cells(entry.getJSONObject("cells"))));
                restored++;
            }
            JSONArray added = json.getJSONArray("added");
            for (int i = 0; i < added.length(); i++) {
                JSONObject entry = added.getJSONObject(i);
                RuleFiles.RuleFile file = file(entry);
                if (file == null) {
                    lost++;
                    continue;
                }
                List<String> header = new ArrayList<>();
                JSONArray columns = entry.getJSONArray("header");
                for (int c = 0; c < columns.length(); c++) header.add(columns.getString(c));
                PendingEdits.add(new PendingEdits.Added(file, entry.optString("behind", null), header, cells(entry.getJSONObject("cells"))));
                restored++;
            }
        } catch (JSONException | RuntimeException ex) {
            log.warn("Dialogue editor could not restore all unsaved edits of the last session", ex);
            lost++;
        }
        resolved = true;
        store();
        String message = "Restored " + restored + (restored == 1 ? " change" : " changes") + ". Save writes them and loads their files.";
        if (lost > 0) message += " " + lost + " could not be restored: the mod is not enabled or the row is gone.";
        return message;
    }

    private static JSONObject json() throws JSONException {
        JSONObject json = new JSONObject();
        JSONArray edits = new JSONArray();
        for (PendingEdits.Edit edit : PendingEdits.edits()) {
            JSONObject entry = file(edit.file());
            entry.put("row", edit.rowId());
            entry.put("column", edit.column());
            entry.put("before", edit.before());
            entry.put("after", edit.after());
            entry.put("note", edit.note());
            entry.put("text", edit.text());
            edits.put(entry);
        }
        JSONArray copies = new JSONArray();
        for (PendingEdits.Copy copy : PendingEdits.copies()) {
            JSONObject origin = file(copy.origin().file());
            origin.put("row", copy.origin().rowId());
            origin.put("trigger", copy.origin().cell("trigger"));
            JSONObject entry = file(copy.target());
            entry.put("origin", origin);
            entry.put("cells", cells(copy.cells()));
            copies.put(entry);
        }
        JSONArray added = new JSONArray();
        for (PendingEdits.Added row : PendingEdits.added()) {
            JSONObject entry = file(row.file());
            entry.put("behind", row.behind());
            entry.put("header", new JSONArray(row.header()));
            entry.put("cells", cells(row.cells()));
            added.put(entry);
        }
        json.put("edits", edits);
        json.put("copies", copies);
        json.put("added", added);
        return json;
    }

    private static JSONObject file(RuleFiles.RuleFile file) throws JSONException {
        JSONObject json = new JSONObject();
        json.put("mod", file.modId());
        json.put("path", file.relative());
        return json;
    }

    // the file of an enabled mod, or the game's when mod is missing; null when that mod is not enabled now
    private static RuleFiles.RuleFile file(JSONObject json) throws JSONException {
        String mod = json.optString("mod", null);
        String path = json.getString("path");
        for (RuleFiles.RuleFile file : RuleFiles.files()) {
            if (Objects.equals(file.modId(), mod) && file.relative().equals(path)) return file;
        }
        return null;
    }

    private static JSONObject cells(Map<String, String> cells) throws JSONException {
        JSONObject json = new JSONObject();
        for (var cell : cells.entrySet()) json.put(cell.getKey(), cell.getValue());
        return json;
    }

    private static Map<String, String> cells(JSONObject json) throws JSONException {
        Map<String, String> cells = new HashMap<>();
        Iterator<?> keys = json.keys();
        while (keys.hasNext()) {
            String key = (String) keys.next();
            cells.put(key, json.getString(key));
        }
        return cells;
    }
}
