package dialogueeditor.tracking;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import patchlib.api.context.BeforeContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.match.StaticType;
import patchlib.api.patch.Before;
import patchlib.api.patch.Patch;
import patchlib.api.query.MethodQuery;
import patchlib.api.spec.MethodQuerySpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 0.98.5a-RC9: Rules.Ò00000(String, String, InteractionDialogAPI, Map) is behind RulesAPI.getAllMatching, Rules.o00000(String, ResourceLoaderState) loads one rules path again
@Patch(target = @ClassMatch(typeName = "com.fs.starfarer.campaign.rules.Rules"))
public class RulesReloadPatch {

    // a trigger no rule has
    private static final String DOOR = "dialogueeditor_reloadRules";
    private static final MethodQuerySpec LOAD = MethodQuery.create().staticType(StaticType.STATIC).returnType(void.class).parameterCount(2)
            .containsParameterType(String.class).build();

    private static String wanted;
    private static boolean loaded;
    private static RuntimeException failed;

    // the handler finds the loader by shape from inside the rules class; a failed load leaves the path with the rules read up to the bad row and throws with the loader's own message
    public static void reload(String rulesPath, InteractionDialogAPI dialog, Map<String, MemoryAPI> memory) {
        wanted = rulesPath;
        loaded = false;
        failed = null;
        try {
            Global.getSector().getRules().getAllMatching(null, DOOR, dialog, memory);
        } finally {
            wanted = null;
        }
        if (failed != null) {
            // the loader's exception arrives wrapped by the method handle call
            Throwable root = failed;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            throw new IllegalStateException(root.getMessage() == null ? root.toString() : root.getMessage(), failed);
        }
        if (!loaded) throw new IllegalStateException("The game's rules loader was not found");
    }

    @Before(target = @MethodMatch(staticType = StaticType.STATIC, returnType = List.class, parameterCount = 4))
    public static void matching(BeforeContext context) {
        if (wanted == null || !DOOR.equals(context.getArg(1))) return;
        context.skipOriginal(new ArrayList<>());
        if (!context.hasMethod(LOAD)) return;
        loaded = true;
        try {
            context.getMethod(LOAD).call(wanted, null);
        } catch (RuntimeException ex) {
            // a row the loader refuses is an expected outcome; thrown from the handler, patchlib would log it as a broken patch
            failed = ex;
        }
    }
}
