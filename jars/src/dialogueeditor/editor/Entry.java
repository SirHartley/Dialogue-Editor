package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;

import java.util.function.UnaryOperator;

abstract class Entry {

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

    String readOnly() {
        return source == null ? "Read only: " + ruleId + " is not in a rules file of an enabled mod (vanilla, or added from code)" : null;
    }

    String where() {
        return source == null ? ruleId : source.file().label() + ", row " + ruleId;
    }

    boolean option() {
        return false;
    }

    // runs the change on the cell as loaded first, so a mismatch shows now and not on save
    protected static void stage(RuleFiles.Source source, String column, UnaryOperator<String> change, String note, boolean text) {
        source.cell(column, change.apply(source.cell(column)));
        PendingEdits.add(new PendingEdits.Edit(source.file(), source.rowId(), column, change, note, text));
    }

    protected static String trimEnd(String text) {
        return text.replaceAll("\\s+$", "");
    }

    protected static RowEdits.EditException error(String message) {
        return new RowEdits.EditException(message);
    }
}
