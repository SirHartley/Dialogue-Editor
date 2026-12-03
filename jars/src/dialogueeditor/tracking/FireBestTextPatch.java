package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

@Patch(target = @ClassMatch(type = FireBest.class))
public class FireBestTextPatch {

    // addText(ruleId, text) shows the text of the rule that pickText just returned
    @RedirectMethodCall(target = @MethodMatch(methodName = "addText", parameterCount = 2),
            call = @MethodMatch(methodName = "addParagraph", parameterCount = 1),
            owner = @ClassMatch(subtype = TextPanelAPI.class))
    public static void addParagraph(MethodCallContext context) {
        Object label = context.call();
        context.setResult(label);
        DialogueTracker.ruleText(context.getCallReceiver(), context.getArg(0), label);
    }
}
