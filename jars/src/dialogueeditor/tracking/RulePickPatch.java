package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.rules.RuleAPI;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

// 0.98.5a-RC9: the only vanilla RuleAPI is com.fs.starfarer.campaign.rules.Object
@Patch(target = @ClassMatch(subtype = RuleAPI.class))
public class RulePickPatch {

    @After(target = @MethodMatch(methodName = "pickText", parameterCount = 0))
    public static void picked(AfterContext context) {
        if (context.getSelf() instanceof RuleAPI rule) DialogueTracker.picked(rule, (String) context.getReturnValue());
    }
}
