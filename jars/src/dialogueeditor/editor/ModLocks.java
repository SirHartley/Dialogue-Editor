package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

// which mods are locked for edits, where copies go and whether the vanilla warning was shown; kept in saves/common so no save game holds it
final class ModLocks {

    private static final Logger log = Global.getLogger(ModLocks.class);
    private static final String FILE = "dialogueeditor_locks.json";
    // stands for the game's own files, which have no mod id
    private static final String VANILLA = "<vanilla>";

    private static Set<String> locked;
    private static String target;
    private static boolean warned;

    private ModLocks() {
    }

    // modId is null for the game's own files
    static boolean locked(String modId) {
        return ids().contains(key(modId));
    }

    static void toggle(String modId) {
        if (!ids().remove(key(modId))) locked.add(key(modId));
        store();
    }

    // the mod copies go to, null until one is marked or when it is locked
    static String target() {
        ids();
        return target == null || locked(target) ? null : target;
    }

    static void target(String modId) {
        ids();
        target = modId;
        store();
    }

    static boolean warned() {
        ids();
        return warned;
    }

    static void setWarned() {
        ids();
        warned = true;
        store();
    }

    private static String key(String modId) {
        return modId == null ? VANILLA : modId;
    }

    private static Set<String> ids() {
        if (locked != null) return locked;
        locked = new LinkedHashSet<>();
        try {
            if (!Global.getSettings().fileExistsInCommon(FILE)) return locked;
            JSONObject json = new JSONObject(Global.getSettings().readTextFileFromCommon(FILE));
            JSONArray ids = json.optJSONArray("locked");
            for (int i = 0; ids != null && i < ids.length(); i++) locked.add(ids.getString(i));
            target = json.optString("target", null);
            warned = json.optBoolean("vanillaWarned", false);
        } catch (IOException | JSONException ex) {
            log.warn("Dialogue editor could not read its locks", ex);
        }
        return locked;
    }

    private static void store() {
        try {
            JSONObject json = new JSONObject();
            json.put("locked", new JSONArray(locked));
            if (target != null) json.put("target", target);
            json.put("vanillaWarned", warned);
            Global.getSettings().writeTextFileToCommon(FILE, json.toString(2));
        } catch (IOException | JSONException ex) {
            log.warn("Dialogue editor could not store its locks", ex);
        }
    }
}
