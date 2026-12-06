package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowHighlights;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.ScriptTokens;
import dialogueeditor.tracking.DialogueTracker;

import java.util.List;

// a paragraph from an AddText or AddTextSmall line in a rule's script; the whole argument, all variants
final class CommandTextEntry extends Entry {

    private final DialogueTracker.Shown shown;

    CommandTextEntry(DialogueTracker.Shown shown, RuleFiles.Source source) {
        super(shown.ruleId(), source);
        this.shown = shown;
    }

    @Override
    RuleAPI rule() {
        return shown.rule();
    }

    @Override
    String kind() {
        return shown.command();
    }

    @Override
    String preview() {
        return shown.label().getText();
    }

    @Override
    String text() {
        return shown.raw();
    }

    @Override
    String readOnly() {
        String reason = super.readOnly();
        if (reason != null) return reason;
        return RowEdits.find(source.cell("script"), shown.command(), shown.raw()) == null
                ? "No " + shown.command() + " line in the row holds this text" : null;
    }

    @Override
    String apply(String text, InteractionDialogAPI dialog) {
        String value = trimEnd(text);
        if (value.isEmpty()) throw error("The text can't be empty, remove the line in the file instead");
        String command = shown.command();
        String old = shown.raw();
        Misc.Token token = LiveRules.token(shown.rule(), command, old, 0);
        stage(source, "script", cell -> RowEdits.replaceArg(cell, command, old, 0, old, ScriptTokens.quote(value)), command, true, token != null && live());

        shown.raw(value);
        if (token != null) token.string = value;
        String first = value.split("\n" + "OR" + "\n", -1)[0].trim();
        LiveRules.relabel(shown.label(), shown.panel(), LiveRules.replaceTokens(ruleId, first, dialog));
        return token == null ? "The running rule gets the line with Save" : null;
    }

    @Override
    RowHighlights.Highlights highlights() {
        return source == null ? null : RowHighlights.of(source.cell("script"), shown.command(), shown.raw());
    }

    @Override
    void highlight(List<String> words, List<String> colours, InteractionDialogAPI dialog) {
        stageHighlights(shown.command(), shown.raw(), words, colours);
        LiveRules.highlight(shown.label(), ruleId, words, colours, dialog);
    }
}
