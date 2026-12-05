package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowHighlights;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.DialogueTracker;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

abstract class Entry {

    protected static final String SEP = " \u00b7 ";

    protected final String ruleId;
    protected final RuleFiles.Source source;

    Entry(String ruleId, RuleFiles.Source source) {
        this.ruleId = ruleId;
        this.source = source;
    }

    abstract String kind();

    abstract String preview();

    abstract String text();

    // throws EditException with a reason the player can read; returns a warning when the running game was not updated
    abstract String apply(String text, InteractionDialogAPI dialog);

    // null when the rule dropped out of the recent picks
    abstract RuleAPI rule();

    String readOnly() {
        if (source == null) {
            RuleAPI rule = rule();
            // the game read its rules again and no file has this row under the id it was shown with
            if (rule != null && DialogueTracker.stale(rule)) return "The row got another id or is gone since this was shown. Back runs the step again";
            return "Not found in a rules file of the game or an enabled mod";
        }
        return copyable() ? source.file().modName() + " is locked in the Mods tab" : null;
    }

    // a row of a locked mod, or of the locked game, can be copied into another mod instead
    boolean copyable() {
        return source != null && ModLocks.locked(source.file().modId());
    }

    // second line of the entry strip: where the row sits, or the reason it can't be edited
    String state() {
        if (blocked()) return readOnly();
        StringBuilder state = new StringBuilder(where(source));
        if (copyable()) state.append(SEP).append("locked");
        String from = PendingEdits.copiedFrom(source);
        if (from != null) return state.append(SEP).append("copy of the ").append(from).append(" row, loads after a restart").toString();
        if (!source.dropped().isEmpty()) {
            List<String> mods = new ArrayList<>();
            for (RuleFiles.RuleFile file : source.dropped()) mods.add(file.modName());
            state.append(SEP).append("also in ").append(String.join(", ", mods)).append(", not loaded");
        }
        RuleAPI rule = rule();
        if (PendingEdits.restored(source)) state.append(SEP).append("edit from the last session, shows after Save");
        else if (changedOnDisk()) state.append(SEP).append("file changed since the game loaded it");
        return state.toString();
    }

    // the file's row is not the rule the game runs, and no staged edit explains it; for a rule from before a load, the file changed since that load
    boolean changedOnDisk() {
        RuleAPI rule = rule();
        if (source == null || rule == null || PendingEdits.restored(source)) return false;
        if (DialogueTracker.stale(rule)) return RuleFiles.changedSinceLoad(source.file());
        return !source.matches(rule.getTrigger(), rule.getText());
    }

    boolean blocked() {
        return source == null || !copyable() && readOnly() != null;
    }

    String source() {
        return source == null ? "" : source.file().modName();
    }

    protected static String where(RuleFiles.Source source) {
        return source.file().modName() + SEP + source.file().shortName() + SEP + (source.line() > 0 ? "line " + source.line() : "new row");
    }

    boolean option() {
        return false;
    }

    // the highlight lines of the shown paragraph, null where the entry has none
    RowHighlights.Highlights highlights() {
        return null;
    }

    // stages the paragraph's highlight lines and shows them on it; words and colours in text order, colour null for the default
    void highlight(List<String> words, List<String> colours, InteractionDialogAPI dialog) {
        throw error("Highlights are set on the shown text and AddText lines");
    }

    // the rule in memory keeps its old lines, Save has the game load the file
    protected void stageHighlights(String command, String raw, List<String> words, List<String> colours) {
        RowHighlights.Highlights expected = RowHighlights.of(source.cell("script"), command, raw);
        stage(source, "script", cell -> RowHighlights.set(cell, command, raw, expected, words, colours), "highlights", false, false);
    }

    // runs the change on the cell as loaded first, so a mismatch shows now and not on save
    protected void stage(RuleFiles.Source source, String column, UnaryOperator<String> change, String note, boolean text) {
        stage(source, column, change, note, text, live());
    }

    static void stage(RuleFiles.Source source, String column, UnaryOperator<String> change, String note, boolean text, boolean live) {
        String before = source.cell(column);
        String after = change.apply(before);
        source.cell(column, after);
        PendingEdits.add(new PendingEdits.Edit(source.file(), source.rowId(), column, change, note, text, live, before, after, false));
    }

    // the edit reaches the rule the game runs; not after the game read its rules again, and not for a row no rule in memory came from
    boolean live() {
        RuleAPI rule = rule();
        return rule != null && !DialogueTracker.stale(rule);
    }

    protected static String trimEnd(String text) {
        return text.replaceAll("\\s+$", "");
    }

    protected static RowEdits.EditException error(String message) {
        return new RowEdits.EditException(message);
    }
}
