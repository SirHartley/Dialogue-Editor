package dialogueeditor.editor;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import dialogueeditor.tracking.DialogueTracker;

import java.util.List;

// a paragraph java code added to the text panel; no rules row holds it, so it only names the code
final class CodeEntry extends Entry {

    private final DialogueTracker.Shown shown;

    CodeEntry(DialogueTracker.Shown shown) {
        super(shown.callers().get(0), null);
        this.shown = shown;
    }

    List<String> callers() {
        return shown.callers();
    }

    @Override
    RuleAPI rule() {
        return null;
    }

    @Override
    String kind() {
        return "Code";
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
        return "Added by Java code, not by a rules row";
    }

    @Override
    String source() {
        String caller = shown.callers().get(0);
        return caller.substring(0, caller.indexOf('.') < 0 ? caller.length() : caller.indexOf('.'));
    }

    @Override
    String apply(String text, InteractionDialogAPI dialog) {
        throw error(readOnly());
    }
}
