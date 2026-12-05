package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.DevMenuOptions;
import com.fs.starfarer.api.impl.campaign.RuleBasedInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.rulecmd.DumpMemory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// the steps of the open rules conversation, each with the memory keys it changed; dropped when the dialog closes
public final class ConversationHistory {

    private static final int STEP_LIMIT = 50;

    private static InteractionDialogAPI dialog;
    private static final List<Step> steps = new ArrayList<>();
    private static List<?> shownOptions;
    private static boolean restoring;
    private static int clicks;

    // a key as it was before the step first changed it
    private record Slot(boolean present, Object value, float expire, Set<String> required) {

    }

    // optionId is null for the opening trigger; options are the ones shown before the click; host is the dialog's plugin then
    private record Step(RuleBasedInteractionDialogPluginImpl plugin, InteractionDialogPlugin host, String optionText, String optionId,
                        List<?> options, PersonAPI person, Map<MemoryAPI, Map<String, Slot>> before) {

    }

    private ConversationHistory() {
    }

    public static void clear() {
        dialog = null;
        steps.clear();
        shownOptions = null;
        clicks = 0;
    }

    // ReinitDialog runs init inside a click; that opening belongs to the click, or Back would replay the click forever
    static void opened(RuleBasedInteractionDialogPluginImpl plugin, InteractionDialogAPI dialog) {
        if (clicks > 0 && dialog == ConversationHistory.dialog) return;
        follow(dialog);
        DialogueTracker.newStep(dialog.getTextPanel());
        add(new Step(plugin, dialog.getPlugin(), null, null, null, dialog.getInteractionTarget().getActivePerson(),
                new IdentityHashMap<>()));
    }

    static void clicked(RuleBasedInteractionDialogPluginImpl plugin, InteractionDialogAPI dialog, Object text, Object optionData) {
        if (optionData instanceof String id && !id.equals(RuleBasedInteractionDialogPluginImpl.FAILSAFE_LEAVE)
                && !id.equals(DumpMemory.OPTION_ID) && !DevMenuOptions.isDevOption(optionData)) {
            follow(dialog);
            DialogueTracker.newStep(dialog.getTextPanel());
            add(new Step(plugin, dialog.getPlugin(), text instanceof String label ? label : null, id,
                    dialog.getOptionPanel().getSavedOptionList(), dialog.getInteractionTarget().getActivePerson(),
                    new IdentityHashMap<>()));
        }
        clicks++;
    }

    static void clickDone(InteractionDialogAPI current) {
        clicks = Math.max(0, clicks - 1);
        ended(current);
    }

    // the panel keeps its option entries until options are added or cleared; relabels and colours change them in place
    static void ended(InteractionDialogAPI current) {
        if (current == dialog) shownOptions = current.getOptionPanel().getSavedOptionList();
    }

    // a trigger fired by hand counts to the open step: the options it left are the step's
    public static void firedByHand(InteractionDialogAPI current) {
        ended(current);
    }

    static void dismissed(Object closed) {
        if (closed == dialog) clear();
    }

    static boolean recording() {
        return !restoring && !steps.isEmpty();
    }

    // any memory counts, also one that joins the dialog's memory map later; the campaign is paused meanwhile
    static void changing(Object self, Object key) {
        if (!(self instanceof MemoryAPI memory) || !(key instanceof String name)) return;
        Map<String, Slot> slots = steps.get(steps.size() - 1).before().computeIfAbsent(memory, m -> new HashMap<>());
        if (!slots.containsKey(name)) slots.put(name, slot(memory, name));
    }

    private static Slot slot(MemoryAPI memory, String name) {
        boolean present = memory.contains(name);
        return new Slot(present, present ? memory.get(name) : null, memory.getExpire(name), new LinkedHashSet<>(memory.getRequired(name)));
    }

    // a change made by hand belongs to no step: Back keeps it, also where a step wrote the key before
    public static void outside(MemoryAPI memory, String key, Runnable change) {
        boolean was = restoring;
        restoring = true;
        try {
            change.run();
        } finally {
            restoring = was;
        }
        for (Step step : steps) {
            Map<String, Slot> slots = step.before().get(memory);
            if (slots != null && slots.containsKey(key)) slots.put(key, slot(memory, key));
        }
    }

    static void clearing(Object self) {
        if (!(self instanceof MemoryAPI memory)) return;
        for (String key : new ArrayList<>(memory.getKeys())) changing(memory, key);
    }

    private static void follow(InteractionDialogAPI current) {
        if (current == dialog) return;
        clear();
        dialog = current;
    }

    private static void add(Step step) {
        steps.add(step);
        if (steps.size() > STEP_LIMIT) steps.remove(0);
    }

    // steps kept for the dialog, 0 when it has none
    public static int count(InteractionDialogAPI current) {
        return current == dialog ? steps.size() : 0;
    }

    // the option that started the current step, null for the opening
    public static String stepOption(InteractionDialogAPI current) {
        if (current != dialog || steps.isEmpty()) return null;
        Step step = steps.get(steps.size() - 1);
        if (step.optionId() == null) return null;
        return step.optionText() != null ? step.optionText() : step.optionId();
    }

    // the step a back would show, null when there is none
    public static String previous(InteractionDialogAPI current) {
        if (current != dialog || steps.size() < 2) return null;
        Step step = steps.get(steps.size() - 2);
        if (step.optionId() == null) return "the opening";
        return "\"" + (step.optionText() != null ? step.optionText() : step.optionId()) + "\"";
    }

    // runs the step before the current one again from the memory it started with
    public static void back(InteractionDialogAPI current) {
        if (previous(current) == null) throw new IllegalStateException("No earlier step in this conversation");
        Step last = steps.get(steps.size() - 1);
        Step step = steps.get(steps.size() - 2);
        // a fleet's comm link runs the rules plugin inside its own, so the steps' plugins are compared, not dialog.getPlugin
        if (last.plugin() != step.plugin()) throw new IllegalStateException("The earlier step ran in another rules conversation");
        if (!sameEntries(current.getOptionPanel().getSavedOptionList(), shownOptions)) {
            throw new IllegalStateException("The options changed outside the rules since the last click");
        }
        steps.subList(steps.size() - 2, steps.size()).clear();
        restoring = true;
        try {
            undo(last.before());
            undo(step.before());
        } finally {
            restoring = false;
        }
        current.getInteractionTarget().setActivePerson(step.person());
        step.plugin().notifyActivePersonChanged();
        current.getTextPanel().clear();
        // paged options and bar events swap in their own plugin during a step
        current.setPlugin(step.host());
        // the fid only forwards clicks to its comm link delegate while this is set, cutting the link clears it
        if (step.host() instanceof FleetInteractionDialogPluginImpl && step.host() != step.plugin()) FleetInteractionDialogPluginImpl.inConversation = true;
        if (step.optionId() == null) {
            current.getOptionPanel().clearOptions();
            step.plugin().init(current);
        } else {
            // the selected option's text is printed from the option panel, so it needs the old options back
            current.getOptionPanel().restoreSavedOptions(step.options());
            step.plugin().optionSelected(step.optionText(), step.optionId());
        }
        ended(current);
    }

    private static boolean sameEntries(List<?> a, List<?> b) {
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i) != b.get(i)) return false;
        }
        return true;
    }

    // links go first, so unsetting a key does not take its dependents with it; values are kept by reference
    private static void undo(Map<MemoryAPI, Map<String, Slot>> before) {
        for (var entry : before.entrySet()) {
            MemoryAPI memory = entry.getKey();
            Map<String, Slot> slots = entry.getValue();
            for (String key : slots.keySet()) {
                for (String required : new ArrayList<>(memory.getRequired(key))) memory.removeRequired(key, required);
            }
            for (var slot : slots.entrySet()) {
                if (!slot.getValue().present()) memory.unset(slot.getKey());
            }
            for (var slot : slots.entrySet()) {
                if (slot.getValue().present()) memory.set(slot.getKey(), slot.getValue().value(), slot.getValue().expire());
            }
            for (var slot : slots.entrySet()) {
                for (String required : slot.getValue().required()) memory.addRequired(slot.getKey(), required);
            }
        }
    }
}
