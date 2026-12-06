package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.Option;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.ScriptTokens;

import java.awt.Color;
import java.util.Map;

// an option's label, from the options cell or a SetOptionText line, and its SetOptionColor line
final class OptionEntry extends Entry {

    private final String id;
    private final RuleAPI rule;
    private final Option option;
    private String label;

    private RuleAPI colourRule;
    private RuleFiles.Source colourSource;
    private String colour;

    // option is null when the label comes from a SetOptionText line
    OptionEntry(String id, RuleAPI rule, Option option, String label, RuleFiles.Source source) {
        super(rule.getId(), source);
        this.id = id;
        this.rule = rule;
        this.option = option;
        this.label = label;
    }

    void colourLine(RuleAPI rule, RuleFiles.Source source, String colour) {
        colourRule = rule;
        colourSource = source;
        this.colour = colour;
    }

    String id() {
        return id;
    }

    @Override
    RuleAPI rule() {
        return rule;
    }

    @Override
    boolean option() {
        return true;
    }

    @Override
    String kind() {
        return "Option";
    }

    @Override
    String preview() {
        return id + ": " + label;
    }

    @Override
    String text() {
        return label;
    }

    @Override
    String state() {
        return super.state() + (option == null && !blocked() ? SEP + "SetOptionText" : "");
    }

    @Override
    String apply(String text, InteractionDialogAPI dialog) {
        String value = trimEnd(text).trim();
        String old = label;
        if (option != null) {
            stage(source, "options", cell -> RowEdits.replaceOptionText(cell, id, old, value), "option " + id + " label", false);
            option.text = value;
            dialog.getOptionPanel().setOptionText(LiveRules.replaceTokens(ruleId, value, dialog), id);
            label = value;
            return null;
        }
        if (value.isEmpty()) throw error("An option label can't be empty");
        if (value.contains("\n")) throw error("An option label is one line");
        Misc.Token token = LiveRules.token(rule, "SetOptionText", id, 1);
        stage(source, "script", cell -> RowEdits.replaceArg(cell, "SetOptionText", id, 1, old, ScriptTokens.quote(value)), "option " + id + " label", false,
                token != null && live());
        if (token != null) token.string = value;
        dialog.getOptionPanel().setOptionText(value, id);
        label = value;
        return token == null ? "The running rule gets the line with Save" : null;
    }

    String colour() {
        return colour;
    }

    // null when the colour can't be edited, empty when its line sits in the entry's own row
    String colourWhere() {
        RuleFiles.Source target = colourTarget();
        if (target == null || ModLocks.locked(target.file().modId())) return null;
        String row = target == source ? "" : "row " + target.rowId() + SEP + where(target);
        String added = colourSource == null ? "new line" : "";
        return row.isEmpty() || added.isEmpty() ? row + added : row + SEP + added;
    }

    // a missing SetOptionColor line goes into the row that sets the label
    private RuleFiles.Source colourTarget() {
        return colourSource != null ? colourSource : source;
    }

    // null resets to the default colour and removes the line
    String applyColour(String token, InteractionDialogAPI dialog) {
        RuleFiles.Source target = colourTarget();
        if (target == null || ModLocks.locked(target.file().modId())) throw error("No row that can be edited sets this option");
        Color color = token == null ? Misc.getButtonTextColor() : parse(token, LiveRules.memory(dialog));
        boolean existed = colourSource != null;
        Misc.Token live = existed && token != null ? LiveRules.token(colourRule, "SetOptionColor", id, 1) : null;
        if (existed || token != null) {
            stage(target, "script", cell -> RowEdits.setOptionColor(cell, id, token), "option " + id + " colour " + (token == null ? "default" : token), false,
                    live != null && live());
        }
        dialog.setOptionColor(id, color);

        if (live != null) live.string = token;
        String warning = live == null && (existed || token != null) ? "The running rule gets the colour line with Save" : null;
        if (!existed) colourRule = target.rowId().equals(ruleId) ? rule : null;
        colourSource = token == null ? null : target;
        colour = token;
        return warning;
    }

    private static Color parse(String token, Map<String, MemoryAPI> memory) {
        Color color;
        try {
            Misc.Token parsed = new Misc.Token(token, token.startsWith("$") ? Misc.TokenType.VARIABLE : Misc.TokenType.LITERAL);
            color = parsed.getColor(memory);
        } catch (RuntimeException ex) {
            color = null;
        }
        if (color == null) throw error("Unknown colour " + token);
        return color;
    }
}
