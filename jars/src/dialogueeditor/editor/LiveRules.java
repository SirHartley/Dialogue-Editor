package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.ExpressionAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;

// changes to the loaded rules, so the running game shows an edit before the next restart
final class LiveRules {

    private static final MethodType COMMAND_CLASS = MethodType.methodType(String.class);
    private static final MethodType COMMAND_PARAMS = MethodType.methodType(List.class);

    private LiveRules() {
    }

    static Map<String, MemoryAPI> memory(InteractionDialogAPI dialog) {
        return dialog.getPlugin() == null ? null : dialog.getPlugin().getMemoryMap();
    }

    static String replaceTokens(String ruleId, String text, InteractionDialogAPI dialog) {
        Map<String, MemoryAPI> memory = memory(dialog);
        if (memory == null) return text;
        return Global.getSector().getRules().performTokenReplacement(ruleId, text, dialog.getInteractionTarget(), memory);
    }

    // paragraphs sit below each other, so the panel has to lay out again after a height change
    static void relabel(LabelAPI label, TextPanelAPI panel, String text) {
        float width = label.getPosition().getWidth();
        label.setText(text);
        label.autoSizeToWidth(width);
        panel.updateSize();
    }

    // the expression class is obfuscated, its public getCommandClass and getCommandParams keep their names
    static Misc.Token token(RuleAPI rule, String command, String firstArg, int index) {
        if (rule == null) return null;
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        for (ExpressionAPI expression : rule.getScriptCopy()) {
            try {
                String commandClass = (String) lookup.findVirtual(expression.getClass(), "getCommandClass", COMMAND_CLASS).invoke(expression);
                if (commandClass == null || !commandClass.substring(commandClass.lastIndexOf('.') + 1).equals(command)) continue;
                List<?> params = (List<?>) lookup.findVirtual(expression.getClass(), "getCommandParams", COMMAND_PARAMS).invoke(expression);
                if (params == null || params.size() <= index || !(params.get(0) instanceof Misc.Token first)) continue;
                if (first.string.equals(firstArg) && params.get(index) instanceof Misc.Token token) return token;
            } catch (Throwable ex) {
                return null;
            }
        }
        return null;
    }
}
