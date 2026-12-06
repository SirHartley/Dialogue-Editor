package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddText;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;

@Patch(target = @ClassMatch(type = AddText.class))
public class AddTextPatch {

    @RedirectMethodCall(target = @MethodMatch(methodName = "execute", parameterCount = 4),
            call = @MethodMatch(methodName = "addParagraph"),
            owner = @ClassMatch(subtype = TextPanelAPI.class))
    public static void addParagraph(MethodCallContext context) {
        Object label = context.call();
        context.setResult(label);
        DialogueTracker.commandText(context.getCallReceiver(), context.getArg(0), "AddText", context.getArg(2), label);
    }
}
