package dialogueeditor.tracking;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.impl.campaign.RuleBasedInteractionDialogPluginImpl;
import dialogueeditor.editor.EditorPanel;
import patchlib.api.context.AfterContext;
import patchlib.api.context.BeforeContext;
import patchlib.api.context.MethodCallContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.patch.RedirectMethodCall;
import patchlib.api.query.FieldQuery;
import patchlib.api.spec.FieldQuerySpec;

@Patch(target = @ClassMatch(type = RuleBasedInteractionDialogPluginImpl.class))
public class ConversationPatch {

    private static final FieldQuerySpec DIALOG = FieldQuery.create().subtype(InteractionDialogAPI.class).build();

    // init fires the opening trigger only outside embedded mode, after updateMemory built the memory map
    @RedirectMethodCall(target = @MethodMatch(methodName = "init", parameterCount = 1),
            call = @MethodMatch(methodName = "fireBest", parameterCount = 1),
            owner = @ClassMatch(type = RuleBasedInteractionDialogPluginImpl.class))
    public static void opening(MethodCallContext context) {
        if (context.getSelf() instanceof RuleBasedInteractionDialogPluginImpl plugin && context.getArg(0) instanceof InteractionDialogAPI dialog) {
            ConversationHistory.opened(plugin, dialog);
        }
        context.setResult(context.call());
        if (context.getArg(0) instanceof InteractionDialogAPI dialog) ConversationHistory.ended(dialog);
    }

    @Before(target = @MethodMatch(methodName = "optionSelected", parameterCount = 2))
    public static void beforeClick(BeforeContext context) {
        if (context.getSelf() instanceof RuleBasedInteractionDialogPluginImpl plugin
                && context.getField(DIALOG).get() instanceof InteractionDialogAPI dialog) {
            ConversationHistory.clicked(plugin, dialog, context.getArg(0), context.getArg(1));
        }
    }

    @After(target = @MethodMatch(methodName = "optionSelected", parameterCount = 2))
    public static void afterClick(AfterContext context) {
        if (context.getField(DIALOG).get() instanceof InteractionDialogAPI dialog) {
            ConversationHistory.clickDone(dialog);
            EditorPanel.stepShown(dialog);
        }
    }
}
