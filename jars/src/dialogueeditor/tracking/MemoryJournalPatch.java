package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;

// 0.98.5a-RC9: vanilla's only implementation is com.fs.starfarer.campaign.rules.Memory; set with expire calls expire, unset unsets dependents through itself
@Patch(target = @ClassMatch(subtype = MemoryAPI.class))
public class MemoryJournalPatch {

    @Before(target = @MethodMatch(methodName = "set"))
    public static void set(BeforeContext context) {
        if (ConversationHistory.recording()) ConversationHistory.changing(context.getSelf(), context.getArg(0));
    }

    @Before(target = @MethodMatch(methodName = "unset", parameterCount = 1))
    public static void unset(BeforeContext context) {
        if (ConversationHistory.recording()) ConversationHistory.changing(context.getSelf(), context.getArg(0));
    }

    @Before(target = @MethodMatch(methodName = "expire", parameterCount = 2))
    public static void expire(BeforeContext context) {
        if (ConversationHistory.recording()) ConversationHistory.changing(context.getSelf(), context.getArg(0));
    }

    @Before(target = @MethodMatch(methodName = "addRequired", parameterCount = 2))
    public static void addRequired(BeforeContext context) {
        if (ConversationHistory.recording()) ConversationHistory.changing(context.getSelf(), context.getArg(0));
    }

    @Before(target = @MethodMatch(methodName = "removeRequired", parameterCount = 2))
    public static void removeRequired(BeforeContext context) {
        if (ConversationHistory.recording()) ConversationHistory.changing(context.getSelf(), context.getArg(0));
    }

    @Before(target = @MethodMatch(methodName = "clear", parameterCount = 0))
    public static void clear(BeforeContext context) {
        if (ConversationHistory.recording()) ConversationHistory.clearing(context.getSelf());
    }
}
