package livecheck;

import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import dialogueeditor.editor.MultilineTextField;

import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// the Tools view's tabs: Trace, Memory, Find, Trigger, Mods
final class Tools {

    static final int TRACE = 0;
    static final int MEMORY = 1;
    static final int FIND = 2;
    static final int TRIGGER = 3;
    static final int MODS = 4;
    static final String[] TABS = {"Trace", "Memory", "Find", "Trigger", "Mods"};

    private Tools() {
    }

    static void tab(int i) {
        De.view(true);
        De.set(De.panel(), "tab", int.class, i);
        rebuild();
    }

    static void rebuild() {
        De.call(De.panel(), "rebuild", MethodType.methodType(void.class));
    }

    static double rebuildMs() {
        long start = System.nanoTime();
        rebuild();
        return (System.nanoTime() - start) / 1e6;
    }

    static Object toolTab(int i) {
        Object[] tabs = (Object[]) De.get(De.panel(), "toolTabs", De.editorClass("ToolTab").arrayType());
        return tabs[i];
    }

    static MultilineTextField field(Object owner, String name) {
        return (MultilineTextField) De.get(owner, name, MultilineTextField.class);
    }

    // what select all and typing does
    static void type(MultilineTextField f, String s) {
        De.call(f, "focus", MethodType.methodType(void.class));
        De.call(f, "replace", MethodType.methodType(void.class, int.class, int.class, String.class, boolean.class), 0, f.getText().length(), s, false);
        De.call(f, "moveTo", MethodType.methodType(void.class, int.class, boolean.class), s.length(), false);
    }

    static void enter(MultilineTextField f) {
        List<InputEventAPI> events = new ArrayList<>();
        events.add(FakeEvent.key(28, '\n', false));
        f.processInput(events);
    }

    // tab labels that are cut or missing
    static List<String> cutTabs() {
        List<String> out = new ArrayList<>();
        for (String name : TABS) {
            boolean whole = false;
            for (ButtonAPI b : De.buttons(De.root())) whole |= name.equals(b.getText());
            if (!whole) out.add(name);
        }
        return out;
    }

    static String text() {
        return Ui.text(De.root());
    }
}
