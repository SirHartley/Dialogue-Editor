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
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// the steps of the open rules conversation, each with the memory it started from; dropped when the dialog closes
public final class ConversationHistory {

    private static final int STEP_LIMIT = 50;

    private static InteractionDialogAPI dialog;
    private static final List<Step> steps = new ArrayList<>();
    private static List<?> shownOptions;

    private record Slot(String key, Object value, float expire, Set<String> required) {

    }

    // optionId is null for the opening trigger; options are the ones shown before the click; host is the dialog's plugin then
    private record Step(RuleBasedInteractionDialogPluginImpl plugin, InteractionDialogPlugin host, String optionText, String optionId,
                        List<?> options, PersonAPI person, Map<MemoryAPI, List<Slot>> memory) {

    }

    private ConversationHistory() {
    }

    public static void clear() {
        dialog = null;
        steps.clear();
        shownOptions = null;
    }

    static void opened(RuleBasedInteractionDialogPluginImpl plugin, InteractionDialogAPI dialog) {
        follow(dialog);
        DialogueTracker.newStep(dialog.getTextPanel());
        add(new Step(plugin, dialog.getPlugin(), null, null, null, dialog.getInteractionTarget().getActivePerson(),
                snapshot(plugin.getMemoryMap())));
    }

    static void clicked(RuleBasedInteractionDialogPluginImpl plugin, InteractionDialogAPI dialog, Object text, Object optionData) {
        if (!(optionData instanceof String id) || id.equals(RuleBasedInteractionDialogPluginImpl.FAILSAFE_LEAVE)
                || id.equals(DumpMemory.OPTION_ID) || DevMenuOptions.isDevOption(optionData)) return;
        follow(dialog);
        DialogueTracker.newStep(dialog.getTextPanel());
        add(new Step(plugin, dialog.getPlugin(), text instanceof String label ? label : null, id,
                dialog.getOptionPanel().getSavedOptionList(), dialog.getInteractionTarget().getActivePerson(),
                snapshot(plugin.getMemoryMap())));
    }

    // the panel keeps its option entries until options are added or cleared; relabels and colours change them in place
    static void ended(InteractionDialogAPI current) {
        if (current == dialog) shownOptions = current.getOptionPanel().getSavedOptionList();
    }

    static void dismissed(Object closed) {
        if (closed == dialog) clear();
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
        Step step = steps.get(steps.size() - 2);
        // a fleet's comm link runs the rules plugin inside its own, so the steps' plugins are compared, not dialog.getPlugin
        if (steps.get(steps.size() - 1).plugin() != step.plugin()) throw new IllegalStateException("The earlier step ran in another rules conversation");
        if (!sameEntries(current.getOptionPanel().getSavedOptionList(), shownOptions)) {
            throw new IllegalStateException("The options changed outside the rules since the last click");
        }
        steps.subList(steps.size() - 2, steps.size()).clear();
        restore(step.memory());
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

    // values are kept by reference, an object changed in place keeps its change
    private static Map<MemoryAPI, List<Slot>> snapshot(Map<String, MemoryAPI> memoryMap) {
        Map<MemoryAPI, List<Slot>> result = new IdentityHashMap<>();
        if (memoryMap == null) return result;
        for (MemoryAPI memory : memoryMap.values()) {
            if (memory == null || result.containsKey(memory)) continue;
            List<Slot> slots = new ArrayList<>();
            // get can swap saved entity ids for entities and drop dead ones, so walk a copy
            for (String key : new ArrayList<>(memory.getKeys())) {
                slots.add(new Slot(key, memory.get(key), memory.getExpire(key), new LinkedHashSet<>(memory.getRequired(key))));
            }
            result.put(memory, slots);
        }
        return result;
    }

    // links go first, so unsetting a key does not take its dependents with it
    private static void restore(Map<MemoryAPI, List<Slot>> snapshot) {
        for (var entry : snapshot.entrySet()) {
            MemoryAPI memory = entry.getKey();
            Set<String> kept = new LinkedHashSet<>();
            for (Slot slot : entry.getValue()) kept.add(slot.key());
            for (String key : new ArrayList<>(memory.getKeys())) {
                for (String required : new ArrayList<>(memory.getRequired(key))) memory.removeRequired(key, required);
            }
            for (String key : new ArrayList<>(memory.getKeys())) {
                if (!kept.contains(key)) memory.unset(key);
            }
            for (Slot slot : entry.getValue()) memory.set(slot.key(), slot.value(), slot.expire());
            for (Slot slot : entry.getValue()) {
                for (String required : slot.required()) memory.addRequired(slot.key(), required);
            }
        }
    }
}
