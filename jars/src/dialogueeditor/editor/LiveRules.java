package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.rules.ExpressionAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.campaign.rules.RuleAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RowChecks;
import dialogueeditor.tracking.DialogueTracker;
import org.json.JSONArray;
import org.json.JSONException;

import java.awt.Color;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// changes to the loaded rules, so the running game shows an edit before the next restart
final class LiveRules {

    private static final MethodType COMMAND_CLASS = MethodType.methodType(String.class);
    private static final MethodType COMMAND_PARAMS = MethodType.methodType(List.class);
    private static final MethodType FROM_LINE = MethodType.methodType(void.class, String.class);
    private static final MethodType SCORE = MethodType.methodType(int.class);

    private static Class<?> expressionType;
    private static final Map<String, Boolean> commands = new HashMap<>();
    private static String closestFor;
    private static String closest;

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

    // the label as SetTextHighlights and SetTextHighlightColors leave it
    static void highlight(LabelAPI label, String ruleId, List<String> words, List<String> colours, InteractionDialogAPI dialog) {
        String[] shown = new String[words.size()];
        Color[] tints = new Color[words.size()];
        for (int i = 0; i < words.size(); i++) {
            shown[i] = replaceTokens(ruleId, words.get(i), dialog);
            tints[i] = colour(i < colours.size() ? colours.get(i) : null, dialog);
        }
        label.setHighlight(shown);
        label.setHighlightColors(tints);
    }

    // a highlight colour token as SetTextHighlightColors reads it; the game's highlight colour for none or one that does not read
    static Color colour(String token, InteractionDialogAPI dialog) {
        if (token == null || token.isEmpty()) return Misc.getHighlightColor();
        try {
            Misc.Token parsed = new Misc.Token(token, token.startsWith("$") ? Misc.TokenType.VARIABLE : Misc.TokenType.LITERAL);
            Color colour = parsed.getColor(memory(dialog));
            return colour == null ? Misc.getHighlightColor() : colour;
        } catch (RuntimeException ex) {
            return Misc.getHighlightColor();
        }
    }

    // paragraphs sit below each other, so the panel has to lay out again after a height change
    static void relabel(LabelAPI label, TextPanelAPI panel, String text) {
        float width = label.getPosition().getWidth();
        label.setText(text);
        label.autoSizeToWidth(width);
        panel.updateSize();
    }

    // the engine's own parse of one condition line. conditions and script lines share one obfuscated class with a public
    // constructor from the line, so the class comes from a script line of a rule that fired; null when none is at hand or the line does not parse
    static ExpressionAPI condition(String line) {
        try {
            if (expressionType == null) {
                for (RuleAPI rule : DialogueTracker.rules()) {
                    List<ExpressionAPI> script = rule.getScriptCopy();
                    if (script.isEmpty()) continue;
                    expressionType = script.get(0).getClass();
                    break;
                }
            }
            if (expressionType == null) return null;
            return (ExpressionAPI) MethodHandles.publicLookup().findConstructor(expressionType, FROM_LINE).invoke(line.trim());
        } catch (Throwable ex) {
            return null;
        }
    }

    // 1 unless the line ends in score:N; -1 when it can't be read
    static int score(ExpressionAPI condition) {
        try {
            return (int) MethodHandles.publicLookup().findVirtual(condition.getClass(), "getScore", SCORE).invoke(condition);
        } catch (Throwable ex) {
            return -1;
        }
    }

    // a line that runs a command class, also when negated
    static boolean command(ExpressionAPI condition) {
        try {
            return MethodHandles.publicLookup().findVirtual(condition.getClass(), "getCommandClass", COMMAND_CLASS).invoke(condition) != null;
        } catch (Throwable ex) {
            return true;
        }
    }

    // the first line of a conditions or script cell that runs a command the game has no class for, as a sentence; null when it knows them all
    static String unknownCommand(String name, String cell) {
        for (RowChecks.Call call : RowChecks.commands(cell)) {
            if (knownCommand(call.name())) continue;
            String near = closestCommand(call.name());
            return name + " line " + call.line() + ": " + call.name() + " is not a command." + (near == null ? "" : " Closest: " + near + ".");
        }
        return null;
    }

    // asked on every key while the name stands there, so the last answer is kept
    private static String closestCommand(String name) {
        if (!name.equals(closestFor)) {
            closest = Tokens.closest(name, RuleWords.commandNames());
            closestFor = name;
        }
        return closest;
    }

    // the engine's own lookup: the name in each package of ruleCommandPackages, loaded by the parent of the script class loader
    static boolean knownCommand(String name) {
        return commands.computeIfAbsent(name, key -> {
            List<String> packages = new ArrayList<>();
            try {
                JSONArray listed = Global.getSettings().getJSONArray("ruleCommandPackages");
                for (int i = 0; i < listed.length(); i++) packages.add(listed.getString(i));
            } catch (JSONException ex) {
                packages.add("com.fs.starfarer.api.impl.campaign.rulecmd");
            }
            ClassLoader scripts = Global.getSettings().getScriptClassLoader();
            ClassLoader loader = scripts.getParent() == null ? scripts : scripts.getParent();
            for (String pack : packages) {
                try {
                    loader.loadClass(pack + "." + key);
                    return true;
                } catch (ClassNotFoundException | RuntimeException | LinkageError ex) {
                    // not in this package
                }
            }
            return false;
        });
    }

    // Rules.getBestMatching and getAllMatching pass a condition on Boolean true or a String that reads true
    static boolean passes(ExpressionAPI condition, String ruleId, InteractionDialogAPI dialog, Map<String, MemoryAPI> memory) {
        Object result = condition.execute(ruleId, dialog, memory);
        return result instanceof String text ? text.toLowerCase().trim().equals("true") : Boolean.TRUE.equals(result);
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
