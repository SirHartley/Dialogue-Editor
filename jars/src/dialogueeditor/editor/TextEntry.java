package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowHighlights;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.tracking.DialogueTracker;

import java.util.List;

// a paragraph from a rule's own text cell
final class TextEntry extends Entry {

    private final DialogueTracker.Shown shown;

    TextEntry(DialogueTracker.Shown shown, RuleFiles.Source source) {
        super(shown.ruleId(), source);
        this.shown = shown;
    }

    // pickText hands back the list element itself, so identity finds the variant even when two read the same
    int variant() {
        List<String> variants = shown.rule().getText();
        for (int i = 0; i < variants.size(); i++) {
            if (variants.get(i) == shown.raw()) return i;
        }
        return variants.indexOf(shown.raw());
    }

    @Override
    RuleAPI rule() {
        return shown.rule();
    }

    @Override
    String kind() {
        int count = shown.rule().getText().size();
        int index = variant();
        return count > 1 && index >= 0 ? "Text " + (index + 1) + "/" + count : "Text";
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
        return variant() < 0 ? "The rule's text changed since this paragraph was shown" : null;
    }

    @Override
    String apply(String text, InteractionDialogAPI dialog) {
        String value = trimEnd(text);
        if (("\n" + value + "\n").contains(RowEdits.VARIANT_SEPARATOR)) throw error("A line with only OR splits the text, edit one variant at a time");
        List<String> variants = shown.rule().getText();
        int index = variant();
        String old = shown.raw();
        String note = variants.size() > 1 ? "text variant " + (index + 1) : "text";
        stage(source, "text", cell -> RowEdits.replaceVariant(cell, index, old, value), note, true);

        if (value.isEmpty() && variants.size() > 1) variants.remove(index);
        else variants.set(index, value);
        shown.raw(value);
        LiveRules.relabel(shown.label(), shown.panel(), LiveRules.replaceTokens(ruleId, value, dialog));
        return null;
    }

    // the lines right after the text, before the script's first line that adds a paragraph; shared by all variants
    @Override
    RowHighlights.Highlights highlights() {
        return source == null ? null : RowHighlights.of(source.cell("script"), null, null);
    }

    @Override
    void highlight(List<String> words, List<String> colours, InteractionDialogAPI dialog) {
        stageHighlights(null, null, words, colours);
        LiveRules.highlight(shown.label(), ruleId, words, colours, dialog);
    }
}
