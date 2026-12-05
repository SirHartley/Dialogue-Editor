package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.TextPanelAPI;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

// every paragraph method of the text panel ends in addParagraph(String, Color); rules text is claimed right after by the text redirects
@Patch(target = @ClassMatch(subtype = TextPanelAPI.class))
public class CodeTextPatch {

    // 0.98.5a-RC9: declared on com.fs.starfarer.ui.newui.c, returning its own label class; the LabelAPI form is a bridge
    @After(target = @MethodMatch(methodName = "addParagraph", parameterCount = 2))
    public static void afterAddParagraph(AfterContext context) {
        if (context.isMostDerivedCall()) DialogueTracker.codeText(context.getSelf(), context.getReturnValue());
    }

    // java dialogs that clear the panel start over without an option click the tracker sees
    @After(target = @MethodMatch(methodName = "clear", parameterCount = 0))
    public static void afterClear(AfterContext context) {
        if (context.isMostDerivedCall()) DialogueTracker.cleared(context.getSelf());
    }
}
