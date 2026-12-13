package dialogueeditor.editor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Fonts;
import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.util.Misc;
import dialogueeditor.rules.RuleNames;
import org.lazywizard.lazylib.ui.FontException;
import org.lazywizard.lazylib.ui.LazyFont;
import org.lwjgl.BufferUtils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

// illustrated entities text field, $ and % allowed for rules text; with a token index it colours $names and lists them under the caret
public class MultilineTextField implements CustomUIPanelPlugin {

    public static final int MAX_CHARS = 5000;

    private static final float PAD = 5f;
    private static final float BAR_WIDTH = 4f;
    private static final float BAR_GAP = 4f;
    private static final float MIN_THUMB_HEIGHT = 16f;
    private static final float BLINK_TIME = 0.5f;
    private static final int WHEEL_LINES = 3;
    private static final float DRAG_SCROLL_LINES = 12f;
    private static final float LINE_BREAK_WIDTH = 4f;
    private static final int UNDO_LIMIT = 100;
    private static final IntBuffer SCISSOR_BOX = BufferUtils.createIntBuffer(16);
    private static final float LIST_W = 440f;
    private static final float LIST_ROW = 20f;
    private static final float LIST_PAD = 4f;
    private static final int LIST_ROWS = 7;
    private static final float LIST_SOURCE_W = 66f;
    private static final int TEXT = 0;
    private static final int KNOWN = 1;
    private static final int UNKNOWN = 2;
    private static final int GRAY = 3;
    private static final int TYPED = 4;

    private static boolean focusShown;

    private final LazyFont font;
    private final float fontSize;
    private final float lineHeight;
    private final List<MultilineTextField> focusGroup;

    private final StringBuilder text = new StringBuilder();
    private final List<int[]> lines = new ArrayList<>();
    private final Map<Integer, List<Run>> drawn = new HashMap<>();
    private float layoutWidth = -1f;

    private PositionAPI position;
    private int cursor;
    private int anchor;
    private float preferredX = -1f;
    private float scroll;
    private boolean focused;
    private float blink;

    private boolean draggingThumb;
    private float dragOffset;
    private boolean draggingText;
    private float mouseX;
    private float mouseY;

    private final Deque<Snapshot> undo = new ArrayDeque<>();
    private final Deque<Snapshot> redo = new ArrayDeque<>();
    private boolean wordOpen;

    private final Color[] tones = new Color[5];
    private float toneAlpha = -1f;

    private Tokens tokens;
    private RuleWords.Finder words;
    private PositionAPI bounds;
    private Runnable onEdit;
    private Runnable onApply;
    private List<Tokens.Span> spans = List.of();
    private int typingShown = -1;
    private boolean oneLine;
    private Runnable onEnter;
    private Runnable onFocus;
    private float padY = PAD;
    private boolean compact;
    private boolean locked;
    private boolean tabStop;
    private Run hint;
    private List<Mark> marks = new ArrayList<>();
    private Function<String, Color> markColours;
    private Runnable onMark;
    private int markShown = -1;

    private boolean listOpen;
    private boolean listWords;
    private boolean listKeyed;
    private int listFrom;
    private List<Tokens.Match> matches = List.of();
    private int listPick;
    private int listTop;
    private final List<Run> listDrawn = new ArrayList<>();
    private boolean listStale;

    private record Snapshot(String text, int cursor, int anchor, List<Mark> marks) {
    }

    // one colour stretch of a line; y counts rows in the token list; a mark's colour wins over the tone
    private record Run(float x, int y, LazyFont.DrawableString string, int tone, Color colour) {
    }

    // a highlighted stretch of the text; colour is a highlight colour token, null for the game's highlight colour
    record Mark(int start, int end, String colour) {
    }

    public MultilineTextField(String text, List<MultilineTextField> focusGroup) {
        font = loadFont();
        fontSize = font.getBaseHeight();
        lineHeight = fontSize + 2f;
        this.focusGroup = focusGroup;
        focusGroup.add(this);
        if (text != null) this.text.append(normalize(text));
        cursor = this.text.length();
        anchor = cursor;
    }

    private static LazyFont loadFont() {
        try {
            return LazyFont.loadFont(Fonts.DEFAULT_SMALL);
        } catch (FontException ex) {
            throw new RuntimeException("Could not load font " + Fonts.DEFAULT_SMALL, ex);
        }
    }

    public String getText() {
        return text.toString();
    }

    // the list stays inside bounds, the panel the field sits in
    void tokens(Tokens tokens, PositionAPI bounds) {
        this.tokens = tokens;
        this.bounds = bounds;
        layoutWidth = -1f;
    }

    // words the field also lists where the finder names a place for them; tab or a click takes one, enter only after an arrow key
    void words(RuleWords.Finder words, PositionAPI bounds) {
        this.words = words;
        this.bounds = bounds;
    }

    // runs after an edit, and when the caret enters or leaves an unknown name
    void onEdit(Runnable onEdit) {
        this.onEdit = onEdit;
    }

    // start of the unknown name the caret is writing, -1 when there is none; it is not marked until the caret leaves
    int caret() {
        return focused ? cursor : -1;
    }

    int typing() {
        if (!focused) return -1;
        for (Tokens.Span span : spans) {
            if (!span.known() && span.start() < cursor && cursor <= span.end()) return span.start();
        }
        return -1;
    }

    // ctrl+enter; runs inside processInput
    void onApply(Runnable onApply) {
        this.onApply = onApply;
    }

    // a field of one line: enter runs the action, pasted line breaks become spaces
    void oneLine(Runnable onEnter) {
        oneLine = true;
        this.onEnter = onEnter;
    }

    // a low box: 2 px over and under the view in place of 5, no scroll bar, and the line centred in the box like a label beside it
    void compact() {
        padY = 2f;
        compact = true;
    }

    // the text can be read, selected and copied, not changed; it is drawn gray
    void lock() {
        locked = true;
    }

    // tab moves the focus to the next field of the focus group that is a tab stop too, shift+tab to the one before
    void tabStop() {
        tabStop = true;
    }

    // runs when a click or tab gives the field the focus
    void onFocus(Runnable onFocus) {
        this.onFocus = onFocus;
    }

    // gray text shown while the field is empty
    void hint(String text) {
        hint = run(0f, 0, text, GRAY);
    }

    // ctrl+h runs onMark; colours turns a mark's colour token into the colour it is drawn in
    void marking(Function<String, Color> colours, Runnable onMark) {
        markColours = colours;
        this.onMark = onMark;
    }

    List<Mark> marks() {
        return List.copyOf(marks);
    }

    // the marks of the text as it was loaded; undo does not go back past them
    void marks(List<Mark> marks) {
        this.marks = new ArrayList<>(marks);
        this.marks.sort((a, b) -> a.start() - b.start());
        disposeDrawn();
    }

    // the mark the caret stands in or at, also while another field has the focus; -1 for none
    int markAt() {
        for (int i = 0; i < marks.size(); i++) {
            if (marks.get(i).start() <= cursor && cursor <= marks.get(i).end()) return i;
        }
        return -1;
    }

    // takes off the marks the selection or the caret touches, else marks the selection or the word at the caret; false when there is nothing to mark
    boolean toggleMark() {
        boolean selection = hasSelection();
        int from = selection ? selectionStart() : cursor;
        int to = selection ? selectionEnd() : cursor;
        List<Mark> kept = new ArrayList<>();
        for (Mark mark : marks) {
            boolean touched = selection ? mark.start() < to && from < mark.end() : mark.start() <= from && from <= mark.end();
            if (!touched) kept.add(mark);
        }
        if (kept.size() < marks.size()) {
            remember();
            marks = kept;
            marksEdited();
            return true;
        }
        if (!selection) {
            from = wordStart(cursor);
            to = wordEnd(cursor);
            while (from < to && !markable(text.charAt(from))) from++;
            while (to > from && !markable(text.charAt(to - 1))) to--;
        }
        while (from < to && Character.isWhitespace(text.charAt(from))) from++;
        while (to > from && Character.isWhitespace(text.charAt(to - 1))) to--;
        if (from >= to || text.substring(from, to).contains("\n")) {
            buzz();
            return false;
        }
        remember();
        marks.add(new Mark(from, to, null));
        marks.sort((a, b) -> a.start() - b.start());
        marksEdited();
        return true;
    }

    // the mark at the caret, or every mark when the caret stands in none, gets the colour; returns how many
    int colourMarks(String colour) {
        if (marks.isEmpty()) return 0;
        int at = markAt();
        remember();
        for (int i = 0; i < marks.size(); i++) {
            Mark mark = marks.get(i);
            if (at < 0 || i == at) marks.set(i, new Mark(mark.start(), mark.end(), colour));
        }
        marksEdited();
        return at < 0 ? marks.size() : 1;
    }

    private static boolean markable(char c) {
        return Character.isLetterOrDigit(c) || c == '$' || c == '_';
    }

    private void marksEdited() {
        wordOpen = false;
        disposeDrawn();
        if (onEdit != null) onEdit.run();
    }

    // laid out again on the next input or frame
    void setText(String s) {
        marks.clear();
        text.setLength(0);
        text.append(clean(s));
        cursor = text.length();
        anchor = cursor;
        scroll = 0f;
        layoutWidth = -1f;
    }

    public boolean isFocused() {
        return focused;
    }

    // true when a focused field advanced since the last call; campaign input runs before the ui, so this is the last frame
    static boolean takeFocusShown() {
        boolean shown = focusShown;
        focusShown = false;
        return shown;
    }

    @Override
    public void positionChanged(PositionAPI position) {
        this.position = position;
    }

    @Override
    public void advance(float amount) {
        if (focused) focusShown = true;
        blink = (blink + amount) % (2f * BLINK_TIME);
        int typing = typing();
        if (typing != typingShown) {
            typingShown = typing;
            disposeDrawn();
            if (onEdit != null) onEdit.run();
        }
        int mark = onMark == null ? -1 : markAt();
        if (mark != markShown) {
            markShown = mark;
            if (onEdit != null) onEdit.run();
        }
        if (draggingText && position != null) dragScroll(amount);
    }

    @Override
    public void processInput(List<InputEventAPI> events) {
        if (position == null) return;
        ensureLayout();

        for (InputEventAPI event : events) {
            if (event.isConsumed()) continue;

            if (listShown() && event.isMouseEvent()) {
                int row = listRow(event.getX(), event.getY());
                if (row >= 0) {
                    if (event.isLMBDownEvent()) {
                        listPick = row;
                        accept();
                    } else if (event.isMouseMoveEvent()) listPick = row;
                    else if (event.isMouseScrollEvent()) scrollList(event.getEventValue() > 0 ? -1 : 1);
                    event.consume();
                    continue;
                }
                if (event.isLMBDownEvent()) closeList();
            }

            if (draggingThumb && event.isMouseMoveEvent()) {
                dragThumb(event.getY());
                event.consume();
            } else if (draggingText && event.isMouseMoveEvent()) {
                mouseX = event.getX();
                mouseY = event.getY();
                select(mouseX, mouseY);
                event.consume();
            } else if ((draggingThumb || draggingText) && event.isLMBUpEvent()) {
                draggingThumb = false;
                draggingText = false;
                event.consume();
            } else if (event.isLMBDownEvent()) {
                if (contains(event)) {
                    click(event);
                    event.consume();
                } else focused = false;
            } else if (event.isMouseScrollEvent() && contains(event)) {
                scroll -= Math.signum(event.getEventValue()) * WHEEL_LINES * lineHeight;
                clampScroll();
                event.consume();
            } else if (focused && event.isKeyboardEvent()) {
                // the dialog hands its children input last added first, so this runs before the option hotkeys
                if (event.isKeyDownEvent() || event.isRepeat()) handleKey(event);
                event.consume();
            }
        }
    }

    // own hit test, containsEvent casts the event to the engine's internal type
    private boolean contains(InputEventAPI event) {
        float x = event.getX(), y = event.getY();
        return x >= position.getX() && x <= position.getX() + position.getWidth()
                && y >= position.getY() && y <= position.getY() + position.getHeight();
    }

    private void click(InputEventAPI event) {
        focus();
        float x = event.getX(), y = event.getY();

        if (maxScroll() > 0f && padY >= PAD && x >= barX() - BAR_GAP / 2f) {
            float top = thumbTop();
            if (y <= top && y >= top - thumbHeight()) {
                draggingThumb = true;
                dragOffset = top - y;
            } else {
                scroll += y > top ? -viewHeight() : viewHeight();
                clampScroll();
            }
            return;
        }

        int index = indexAt(x, y);
        if (event.isShiftDown()) {
            moveTo(index, true);
        } else if (event.isDoubleClick()) {
            anchor = wordStart(index);
            cursor = wordEnd(index);
            preferredX = -1f;
        } else {
            moveTo(index, false);
            draggingText = true;
            mouseX = x;
            mouseY = y;
        }
    }

    private void focus() {
        blink = 0f;
        if (focused) return;
        listOpen = false;
        for (MultilineTextField other : focusGroup) other.focused = false;
        focused = true;
        Global.getSoundPlayer().playUISound("ui_typer_buzz", 1f, 1f);
        if (onFocus != null) onFocus.run();
    }

    private void dragThumb(float y) {
        float travel = viewHeight() - thumbHeight();
        if (travel <= 0f) return;
        scroll = (textTop() - (y + dragOffset)) / travel * maxScroll();
        clampScroll();
    }

    // the mouse rests outside the box while the text scrolls, so this runs per frame and not per mouse event
    private void dragScroll(float amount) {
        float step = DRAG_SCROLL_LINES * lineHeight * amount;
        if (mouseY > textTop()) scroll -= step;
        else if (mouseY < textTop() - viewHeight()) scroll += step;
        else return;
        clampScroll();
        select(mouseX, mouseY);
    }

    private void select(float x, float y) {
        cursor = indexAt(x, y);
        preferredX = -1f;
        blink = 0f;
        wordOpen = false;
    }

    private void handleKey(InputEventAPI event) {
        int key = event.getEventValue();
        boolean shift = event.isShiftDown();
        // altgr reports ctrl and alt, so only plain ctrl counts as a shortcut
        boolean ctrl = event.isCtrlDown() && !event.isAltDown();
        boolean enter = key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER;

        if (ctrl && enter) {
            closeList();
            if (onApply != null) onApply.run();
            return;
        }
        if (ctrl && key == Keyboard.KEY_SPACE) {
            int from = tokens == null ? -1 : tokenStart();
            RuleWords.Place place = from < 0 ? place() : null;
            if (place != null) showWords(place);
            else showList(from < 0 ? cursor : from);
            return;
        }
        if (listShown()) {
            if (key == Keyboard.KEY_UP || key == Keyboard.KEY_DOWN) {
                listPick = Math.max(0, Math.min(matches.size() - 1, listPick + (key == Keyboard.KEY_UP ? -1 : 1)));
                listKeyed = true;
                scrollList(0);
                return;
            }
            if (key == Keyboard.KEY_ESCAPE) {
                closeList();
                return;
            }
            // a new command, trigger or option id is typed out and ended with enter, so enter leaves it alone
            boolean takes = key == Keyboard.KEY_TAB || enter && (!listWords || listKeyed);
            if (takes && accept()) return;
            if (enter && listWords) closeList();
        }

        boolean typedName = false;
        switch (key) {
            case Keyboard.KEY_ESCAPE -> {
                focused = false;
                anchor = cursor;
            }
            case Keyboard.KEY_TAB -> {
                int size = focusGroup.size();
                int at = focusGroup.indexOf(this);
                for (int i = 1; tabStop && i < size; i++) {
                    MultilineTextField next = focusGroup.get((at + (shift ? size - i : i)) % size);
                    if (!next.tabStop) continue;
                    anchor = cursor;
                    next.focus();
                    break;
                }
            }
            case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> {
                if (!oneLine) insert("\n");
                else if (onEnter != null) onEnter.run();
            }
            case Keyboard.KEY_BACK -> {
                if (hasSelection()) replace(selectionStart(), selectionEnd(), "", false);
                else replace(ctrl ? wordLeft(cursor) : cursor - 1, cursor, "", false);
            }
            case Keyboard.KEY_DELETE -> {
                if (hasSelection()) replace(selectionStart(), selectionEnd(), "", false);
                else replace(cursor, ctrl ? wordRight(cursor) : cursor + 1, "", false);
            }
            case Keyboard.KEY_LEFT -> {
                if (hasSelection() && !shift && !ctrl) moveTo(selectionStart(), false);
                else moveTo(ctrl ? wordLeft(cursor) : Math.max(0, cursor - 1), shift);
            }
            case Keyboard.KEY_RIGHT -> {
                if (hasSelection() && !shift && !ctrl) moveTo(selectionEnd(), false);
                else moveTo(ctrl ? wordRight(cursor) : Math.min(text.length(), cursor + 1), shift);
            }
            case Keyboard.KEY_UP -> moveLines(-1, shift);
            case Keyboard.KEY_DOWN -> moveLines(1, shift);
            case Keyboard.KEY_PRIOR -> moveLines(-visibleLines(), shift);
            case Keyboard.KEY_NEXT -> moveLines(visibleLines(), shift);
            case Keyboard.KEY_HOME -> moveTo(ctrl ? 0 : lines.get(lineOf(cursor))[0], shift);
            case Keyboard.KEY_END -> moveTo(ctrl ? text.length() : lastPos(lineOf(cursor)), shift);
            default -> {
                if (ctrl) shortcut(key, shift);
                else if (event.getEventChar() != 0) {
                    String typed = clean(String.valueOf(event.getEventChar()));
                    if (!typed.isEmpty()) {
                        replace(selectionStart(), selectionEnd(), typed, !Character.isWhitespace(typed.charAt(0)));
                        typedName = typed.charAt(0) == '$' || typed.charAt(0) == '.' || RuleNames.part(typed.charAt(0));
                    }
                }
            }
        }
        refreshList(typedName);
    }

    // the $ of the name the caret stands in or right behind, -1 when there is none or a number follows the $
    private int tokenStart() {
        int i = cursor;
        while (i > 0 && (RuleNames.part(text.charAt(i - 1)) || text.charAt(i - 1) == '.')) i--;
        if (i == 0 || text.charAt(i - 1) != '$') return -1;
        return i < cursor && (Character.isDigit(text.charAt(i)) || text.charAt(i) == '.') ? -1 : i - 1;
    }

    // typing a name opens the list; other keys only keep it open while the caret stays in the name
    private void refreshList(boolean mayOpen) {
        boolean open = focused && !hasSelection() && (listOpen || mayOpen);
        int from = open && tokens != null ? tokenStart() : -1;
        RuleWords.Place place = open && from < 0 ? place() : null;
        if (from >= 0) showList(from);
        else if (place != null) showWords(place);
        else closeList();
    }

    private RuleWords.Place place() {
        return words == null || locked ? null : words.at(text, cursor);
    }

    private void showList(int from) {
        if (tokens == null) return;
        matches = tokens.match(from < cursor ? text.substring(from + 1, cursor) : "");
        listWords = false;
        opened(from);
    }

    private void showWords(RuleWords.Place place) {
        matches = Tokens.match(place.words(), text.substring(place.from(), cursor), 0, false);
        listWords = true;
        opened(place.from());
    }

    private void opened(int from) {
        listOpen = !matches.isEmpty();
        listFrom = from;
        listPick = 0;
        listTop = 0;
        listKeyed = false;
        listStale = true;
    }

    private void closeList() {
        listOpen = false;
    }

    private boolean listShown() {
        return listOpen && focused && position != null;
    }

    // false when the pick is what stands there already, so enter still breaks the line
    private boolean accept() {
        String name = matches.get(listPick).token().name();
        int end = Math.max(cursor, listFrom < cursor ? RuleNames.end(text, listFrom) : cursor);
        if (listWords) {
            end = cursor;
            while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        }
        int from = listFrom;
        closeList();
        if (text.substring(from, end).equals(name)) {
            if (cursor == end) return false;
            moveTo(end, false);
            return true;
        }
        replace(from, end, name, false);
        return true;
    }

    private void scrollList(int rows) {
        int shown = Math.min(LIST_ROWS, matches.size());
        listTop = Math.max(0, Math.min(matches.size() - shown, listTop + rows));
        if (rows == 0) listTop = Math.max(listPick - shown + 1, Math.min(listPick, listTop));
        else listPick = Math.max(listTop, Math.min(listTop + shown - 1, listPick));
        listStale = true;
    }

    // x, top, width and height of the list: under the $ it completes, above the line when there is no room below
    private float[] listBox() {
        int line = lineOf(listFrom);
        float h = Math.min(LIST_ROWS, matches.size()) * LIST_ROW + 2f * LIST_PAD;
        float left = bounds.getX() + 4f;
        float w = Math.min(LIST_W, bounds.getWidth() - 8f);
        float x = Math.max(left, Math.min(textLeft() + width(lines.get(line)[0], listFrom), left + bounds.getWidth() - 8f - w));
        float lineTop = Math.min(textTop(), Math.max(textTop() - viewHeight() + lineHeight, textTop() + scroll - line * lineHeight));
        float top = lineTop - lineHeight - 2f;
        if (top - h < bounds.getY() + 4f) top = Math.min(bounds.getY() + bounds.getHeight() - 4f, lineTop + 2f + h);
        return new float[]{(float) Math.floor(x), (float) Math.floor(top), w, h};
    }

    private int listRow(float x, float y) {
        float[] box = listBox();
        if (x < box[0] || x > box[0] + box[2] || y > box[1] || y < box[1] - box[3]) return -1;
        int row = (int) Math.floor((box[1] - LIST_PAD - y) / LIST_ROW);
        return Math.max(0, Math.min(Math.min(LIST_ROWS, matches.size()) - 1, row)) + listTop;
    }

    private void shortcut(int key, boolean shift) {
        switch (key) {
            case Keyboard.KEY_A -> {
                anchor = 0;
                cursor = text.length();
                preferredX = -1f;
            }
            case Keyboard.KEY_C -> copy();
            case Keyboard.KEY_X -> {
                if (copy()) replace(selectionStart(), selectionEnd(), "", false);
            }
            case Keyboard.KEY_V -> paste();
            case Keyboard.KEY_Z -> {
                if (shift) restore(redo, undo);
                else restore(undo, redo);
            }
            case Keyboard.KEY_Y -> restore(redo, undo);
            case Keyboard.KEY_H -> {
                if (onMark != null) onMark.run();
            }
            default -> {
            }
        }
    }

    private boolean copy() {
        if (!hasSelection()) return false;
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text.substring(selectionStart(), selectionEnd())), null);
            return true;
        } catch (Exception ex) {
            buzz();
            return false;
        }
    }

    private void paste() {
        try {
            Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
            if (data instanceof String pasted) insert(clean(pasted));
        } catch (Exception ex) {
            buzz();
        }
    }

    private void insert(String s) {
        replace(selectionStart(), selectionEnd(), s, false);
    }

    // every edit comes through here. typing a word only remembers its first letter for undo
    private void replace(int from, int to, String s, boolean wordChar) {
        if (locked) {
            buzz();
            return;
        }
        from = Math.max(0, from);
        to = Math.min(text.length(), to);
        int room = MAX_CHARS - text.length() + Math.max(0, to - from);
        if (s.length() > room) s = s.substring(0, Math.max(0, room));
        if (from >= to && s.isEmpty()) {
            buzz();
            return;
        }

        if (!(wordChar && wordOpen && from == to && from == cursor)) remember();
        text.replace(from, to, s);
        shiftMarks(from, to, s.length(), wordChar && s.chars().allMatch(c -> markable((char) c)));
        cursor = from + s.length();
        anchor = cursor;
        wordOpen = wordChar;
        edited();
    }

    // marks after the edit move, an edit inside a mark resizes it, letters typed at its end grow it, one across its edge leaves what is outside
    private void shiftMarks(int from, int to, int length, boolean grows) {
        if (marks.isEmpty()) return;
        int delta = length - (to - from);
        List<Mark> moved = new ArrayList<>();
        for (Mark mark : marks) {
            int start = mark.start();
            int end = mark.end();
            if (from == to) {
                if (from <= start) {
                    start += delta;
                    end += delta;
                } else if (from < end || from == end && grows) end += delta;
            } else if (to <= start) {
                start += delta;
                end += delta;
            } else if (from < end) {
                if (from >= start && to <= end) end += delta;
                else if (from <= start && to >= end) end = start;
                else if (from < start) {
                    start = from + length;
                    end += delta;
                } else end = from;
            }
            if (end > start) moved.add(new Mark(start, end, mark.colour()));
        }
        marks = moved;
    }

    private void remember() {
        undo.push(snapshot());
        while (undo.size() > UNDO_LIMIT) undo.removeLast();
        redo.clear();
    }

    private Snapshot snapshot() {
        return new Snapshot(text.toString(), cursor, anchor, List.copyOf(marks));
    }

    private void restore(Deque<Snapshot> from, Deque<Snapshot> to) {
        if (from.isEmpty() || locked) {
            buzz();
            return;
        }
        to.push(snapshot());
        Snapshot state = from.pop();
        text.setLength(0);
        text.append(state.text());
        cursor = state.cursor();
        anchor = state.anchor();
        marks = new ArrayList<>(state.marks());
        wordOpen = false;
        edited();
    }

    private void edited() {
        relayout();
        preferredX = -1f;
        blink = 0f;
        showCursor();
        Global.getSoundPlayer().playUISound("ui_typer_type", 1f, 1f);
        if (onEdit != null) onEdit.run();
    }

    private void moveTo(int index, boolean extend) {
        cursor = index;
        if (!extend) anchor = index;
        preferredX = -1f;
        blink = 0f;
        wordOpen = false;
        showCursor();
    }

    private void moveLines(int delta, boolean extend) {
        int line = lineOf(cursor);
        if (preferredX < 0f) preferredX = width(lines.get(line)[0], cursor);
        int target = line + delta;
        if (target < 0) cursor = 0;
        else if (target >= lines.size()) cursor = text.length();
        else cursor = indexAt(target, preferredX);
        if (!extend) anchor = cursor;
        blink = 0f;
        wordOpen = false;
        showCursor();
    }

    private boolean hasSelection() {
        return anchor != cursor;
    }

    private int selectionStart() {
        return Math.min(anchor, cursor);
    }

    private int selectionEnd() {
        return Math.max(anchor, cursor);
    }

    private void showCursor() {
        float top = lineOf(cursor) * lineHeight;
        if (top < scroll) scroll = top;
        else if (top + lineHeight > scroll + viewHeight()) scroll = top + lineHeight - viewHeight();
        clampScroll();
    }

    private int wordLeft(int index) {
        while (index > 0 && Character.isWhitespace(text.charAt(index - 1))) index--;
        while (index > 0 && !Character.isWhitespace(text.charAt(index - 1))) index--;
        return index;
    }

    private int wordRight(int index) {
        int length = text.length();
        while (index < length && !Character.isWhitespace(text.charAt(index))) index++;
        while (index < length && Character.isWhitespace(text.charAt(index))) index++;
        return index;
    }

    private int wordStart(int index) {
        while (index > 0 && !Character.isWhitespace(text.charAt(index - 1))) index--;
        return index;
    }

    private int wordEnd(int index) {
        int length = text.length();
        while (index < length && !Character.isWhitespace(text.charAt(index))) index++;
        return index;
    }

    private static String normalize(String s) {
        return s.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ')
                .replace('‘', '\'').replace('’', '\'').replace('“', '"').replace('”', '"')
                .replace('–', '-').replace('—', '-').replace("…", "...");
    }

    private String clean(String s) {
        StringBuilder out = new StringBuilder();
        for (char c : normalize(s).toCharArray()) {
            if (c == '\n' && oneLine) out.append(' ');
            else if (c == '\n' || isValidChar(c)) out.append(c);
        }
        return out.toString();
    }

    // vanilla TextFieldAPI.isValidChar without its $ and % ban, lazyfont hands back the '?' glyph for chars the font lacks
    private boolean isValidChar(char c) {
        if (c < 32 || c == 127) return false;
        return c == '?' || font.getChar(c) != font.getChar('?');
    }

    private void buzz() {
        Global.getSoundPlayer().playUISound("ui_typer_buzz", 1f, 1f);
    }

    private void ensureLayout() {
        float width = textWidth();
        if (width == layoutWidth) return;
        layoutWidth = width;
        relayout();
    }

    private void relayout() {
        lines.clear();
        disposeDrawn();
        spans = tokens == null ? List.of() : tokens.spans(text);

        int start = 0;
        while (true) {
            int newline = text.indexOf("\n", start);
            wrap(start, newline < 0 ? text.length() : newline);
            if (newline < 0) break;
            start = newline + 1;
        }

        clampScroll();
    }

    private void wrap(int start, int end) {
        if (start == end) {
            lines.add(new int[]{start, end});
            return;
        }

        while (start < end) {
            int cut = fit(start, end);
            if (cut < end) {
                int space = text.lastIndexOf(" ", cut);
                if (space >= start) cut = space + 1;
            }
            lines.add(new int[]{start, cut});
            start = cut;
        }
    }

    private int fit(int start, int end) {
        if (width(start, end) <= layoutWidth) return end;
        int low = start + 1;
        int high = end;
        if (width(start, low) > layoutWidth) return low;
        while (high - low > 1) {
            int mid = (low + high) >>> 1;
            if (width(start, mid) <= layoutWidth) low = mid;
            else high = mid;
        }
        return low;
    }

    private float width(int start, int end) {
        return font.calcWidth(text.substring(start, end), fontSize);
    }

    private int lineOf(int index) {
        for (int i = 0; i < lines.size(); i++) {
            if (index <= lastPos(i)) return i;
        }
        return lines.size() - 1;
    }

    // a wrapped line hands its end index to the next line, so the cursor never sits behind the wrap space
    private int lastPos(int line) {
        int end = lines.get(line)[1];
        boolean wrapped = line + 1 < lines.size() && lines.get(line + 1)[0] == end;
        return wrapped ? end - 1 : end;
    }

    private int indexAt(float x, float y) {
        int line = (int) Math.floor((textTop() - y + scroll) / lineHeight);
        return indexAt(Math.max(0, Math.min(lines.size() - 1, line)), x - textLeft());
    }

    private int indexAt(int line, float x) {
        int start = lines.get(line)[0];
        int last = lastPos(line);
        int best = start;
        float bestDistance = Float.MAX_VALUE;
        for (int i = start; i <= last; i++) {
            float distance = Math.abs(width(start, i) - x);
            if (distance < bestDistance) {
                best = i;
                bestDistance = distance;
            } else if (distance > bestDistance) break;
        }
        return best;
    }

    private int visibleLines() {
        return Math.max(1, (int) (viewHeight() / lineHeight));
    }

    private void clampScroll() {
        scroll = Math.max(0f, Math.min(maxScroll(), scroll));
    }

    private float maxScroll() {
        return Math.max(0f, lines.size() * lineHeight - viewHeight());
    }

    private float textLeft() {
        return position.getX() + PAD;
    }

    private float textTop() {
        // measured in game against a label centred in the same height: 2 px in a 24 px box, 1 px in a 22 px box
        float drop = compact ? Math.max(0f, (float) Math.floor((position.getHeight() - fontSize) / 2f) - padY) : 0f;
        return position.getY() + position.getHeight() - padY - drop;
    }

    private float textWidth() {
        return position.getWidth() - 2f * PAD - (padY < PAD ? 0f : BAR_GAP + BAR_WIDTH);
    }

    private float viewHeight() {
        return position.getHeight() - 2f * padY;
    }

    private float barX() {
        return position.getX() + position.getWidth() - PAD - BAR_WIDTH;
    }

    private float thumbHeight() {
        float content = lines.size() * lineHeight;
        return Math.min(viewHeight(), Math.max(MIN_THUMB_HEIGHT, viewHeight() * viewHeight() / content));
    }

    private float thumbTop() {
        float max = maxScroll();
        return textTop() - (max > 0f ? (viewHeight() - thumbHeight()) * scroll / max : 0f);
    }

    @Override
    public void renderBelow(float alphaMult) {
        if (position == null) return;
        drawQuad(position.getX(), position.getY(), position.getWidth(), position.getHeight(),
                Misc.getDarkPlayerColor().darker(), alphaMult);
    }

    @Override
    public void render(float alphaMult) {
        if (position == null) return;
        ensureLayout();

        float x = position.getX();
        float y = position.getY();
        float w = position.getWidth();
        float h = position.getHeight();
        drawBorder(x, y, w, h, focused ? Misc.getBasePlayerColor() : Misc.getDarkPlayerColor(), alphaMult);

        boolean parentClip = pushScissor(x, y + padY, w, viewHeight());

        int first = Math.max(0, (int) (scroll / lineHeight));
        int last = Math.min(lines.size() - 1, (int) ((scroll + viewHeight()) / lineHeight));
        if (focused && hasSelection()) {
            Color highlight = withAlpha(Misc.getBasePlayerColor(), 0.35f);
            for (int i = first; i <= last; i++) drawSelection(i, highlight, alphaMult);
        }

        tones(alphaMult);
        for (int i = first; i <= last; i++) {
            for (Run run : drawn(i)) draw(run, textLeft(), textTop() + scroll - i * lineHeight - 1f);
        }
        if (hint != null && text.length() == 0) draw(hint, textLeft(), textTop() - 1f);

        if (focused && blink < BLINK_TIME) {
            int line = lineOf(cursor);
            float cursorX = textLeft() + width(lines.get(line)[0], cursor);
            float lineTop = textTop() + scroll - line * lineHeight;
            drawQuad(cursorX, lineTop - lineHeight, 1f, lineHeight, Misc.getBasePlayerColor(), alphaMult);
        }

        popScissor(parentClip);

        if (maxScroll() > 0f && padY >= PAD) {
            drawQuad(barX(), y + padY, BAR_WIDTH, viewHeight(), Misc.getDarkPlayerColor(), alphaMult);
            drawQuad(barX(), thumbTop() - thumbHeight(), BAR_WIDTH, thumbHeight(), Misc.getBasePlayerColor(), alphaMult);
        }

        if (listShown()) drawList(alphaMult);
    }

    // drawn by hand over the panels below the field: black box, the game tooltip's side brackets, one row per name
    private void drawList(float alphaMult) {
        float[] box = listBox();
        float x = box[0], top = box[1], w = box[2], h = box[3];
        drawQuad(x, top - h, w, h, Color.BLACK, alphaMult);
        Color border = Misc.getBasePlayerColor();
        drawQuad(x, top - h, 1f, h, border, alphaMult);
        drawQuad(x + w - 1f, top - h, 1f, h, border, alphaMult);
        for (float edge : new float[]{top - 1f, top - h}) {
            drawQuad(x, edge, 6f, 1f, border, alphaMult);
            drawQuad(x + w - 6f, edge, 6f, 1f, border, alphaMult);
        }
        if (listPick >= listTop && listPick < listTop + LIST_ROWS) {
            drawQuad(x + 1f, top - LIST_PAD - (listPick - listTop + 1) * LIST_ROW, w - 2f, LIST_ROW, Misc.getDarkPlayerColor(), alphaMult);
        }

        if (listStale) buildList(w);
        float textTop = top - LIST_PAD - (float) Math.floor((LIST_ROW - lineHeight) / 2f) - 1f;
        for (Run run : listDrawn) draw(run, x, textTop - run.y() * LIST_ROW);
    }

    // columns: name with the typed letters marked, value, source right aligned
    private void buildList(float w) {
        listStale = false;
        for (Run run : listDrawn) run.string().dispose();
        listDrawn.clear();
        float rest = w - 16f - LIST_SOURCE_W - 12f;
        float nameW = Math.round(rest * 0.57f);
        float valueW = rest - nameW;
        int shown = Math.min(LIST_ROWS, matches.size() - listTop);
        for (int row = 0; row < shown; row++) {
            Tokens.Match match = matches.get(listTop + row);
            Tokens.Token token = match.token();
            String name = fit(token.name(), nameW);
            int whole = name.equals(token.name()) ? name.length() : name.length() - 3;
            int from = 0;
            for (int i = 1; i <= name.length(); i++) {
                boolean hit = from < whole && match.hit()[from];
                if (i < name.length() && (i < whole && match.hit()[i]) == hit) continue;
                listDrawn.add(run(8f + font.calcWidth(name.substring(0, from), fontSize), row, name.substring(from, i), hit ? TYPED : TEXT));
                from = i;
            }
            String value = fit(token.value() == null ? "not set here" : token.value().replace('\n', ' '), valueW);
            listDrawn.add(run(8f + nameW + 6f, row, value, GRAY));
            String source = fit(token.source(), LIST_SOURCE_W);
            listDrawn.add(run(w - 8f - font.calcWidth(source, fontSize), row, source, GRAY));
        }
    }

    private String fit(String s, float w) {
        if (font.calcWidth(s, fontSize) <= w) return s;
        int length = s.length();
        while (length > 0 && font.calcWidth(s.substring(0, length) + "...", fontSize) > w) length--;
        return s.substring(0, length) + "...";
    }

    private Run run(float x, int y, String s, int tone) {
        return run(x, y, s, tone, null);
    }

    private Run run(float x, int y, String s, int tone, Color colour) {
        LazyFont.DrawableString string = font.createText(s, Color.WHITE, fontSize);
        string.setAnchor(LazyFont.TextAnchor.TOP_LEFT);
        return new Run((float) Math.floor(x), y, string, tone, colour);
    }

    private void draw(Run run, float x, float y) {
        run.string().setBaseColor(run.colour() == null ? tones[run.tone()] : withAlpha(run.colour(), toneAlpha));
        run.string().draw(x + run.x(), y);
    }

    // a selection that runs on past the line end gets a little extra width, so selected line breaks show
    private void drawSelection(int line, Color highlight, float alphaMult) {
        int start = lines.get(line)[0];
        int end = lines.get(line)[1];
        int from = Math.max(start, selectionStart());
        int to = Math.min(end, selectionEnd());
        boolean pastEnd = selectionEnd() > end;
        if (from > to || (from == to && !pastEnd)) return;

        float left = textLeft() + width(start, from);
        float right = textLeft() + width(start, to) + (pastEnd ? LINE_BREAK_WIDTH : 0f);
        float top = textTop() + scroll - line * lineHeight;
        drawQuad(left, top - lineHeight, right - left, lineHeight, highlight, alphaMult);
    }

    // vanilla scroll panels clip with their own scissor, so intersect with it and put it back after
    private static boolean pushScissor(float x, float y, float w, float h) {
        boolean parentClip = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        GL11.glGetInteger(GL11.GL_SCISSOR_BOX, SCISSOR_BOX);

        // glScissor takes physical pixels, ui positions are virtual
        float scale = Global.getSettings().getScreenScaleMult();
        int left = (int) (x * scale);
        int bottom = (int) (y * scale);
        int right = left + (int) Math.ceil(w * scale);
        int top = bottom + (int) Math.ceil(h * scale);

        if (parentClip) {
            left = Math.max(left, SCISSOR_BOX.get(0));
            bottom = Math.max(bottom, SCISSOR_BOX.get(1));
            right = Math.min(right, SCISSOR_BOX.get(0) + SCISSOR_BOX.get(2));
            top = Math.min(top, SCISSOR_BOX.get(1) + SCISSOR_BOX.get(3));
        }

        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
        return parentClip;
    }

    private static void popScissor(boolean parentClip) {
        if (parentClip) GL11.glScissor(SCISSOR_BOX.get(0), SCISSOR_BOX.get(1), SCISSOR_BOX.get(2), SCISSOR_BOX.get(3));
        else GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    // a line is one run per colour stretch; lazyfont's own substring colours are off by one glyph in the first line
    private List<Run> drawn(int line) {
        List<Run> runs = drawn.get(line);
        if (runs != null) return runs;
        runs = new ArrayList<>();
        int start = lines.get(line)[0];
        int end = lines.get(line)[1];
        int typing = typing();
        int from = start;
        int span = 0;
        int mark = 0;
        while (from < end) {
            while (span < spans.size() && spans.get(span).end() <= from) span++;
            while (mark < marks.size() && marks.get(mark).end() <= from) mark++;
            int to = end;
            int tone = TEXT;
            if (span < spans.size()) {
                Tokens.Span at = spans.get(span);
                if (at.start() > from) to = Math.min(to, at.start());
                else {
                    to = Math.min(to, at.end());
                    tone = at.known() ? KNOWN : at.start() == typing ? TEXT : UNKNOWN;
                }
            }
            Color colour = null;
            if (mark < marks.size()) {
                Mark at = marks.get(mark);
                if (at.start() > from) to = Math.min(to, at.start());
                else {
                    to = Math.min(to, at.end());
                    colour = markColours == null ? Misc.getHighlightColor() : markColours.apply(at.colour());
                }
            }
            runs.add(run(width(start, from), 0, text.substring(from, to), tone, colour));
            from = to;
        }
        drawn.put(line, runs);
        return runs;
    }

    private void disposeDrawn() {
        for (List<Run> runs : drawn.values()) {
            for (Run run : runs) run.string().dispose();
        }
        drawn.clear();
    }

    private void tones(float alphaMult) {
        if (alphaMult == toneAlpha) return;
        toneAlpha = alphaMult;
        tones[TEXT] = withAlpha(locked ? Misc.getGrayColor() : Misc.getTextColor(), alphaMult);
        tones[KNOWN] = withAlpha(Misc.getBasePlayerColor(), alphaMult);
        tones[UNKNOWN] = withAlpha(Misc.getNegativeHighlightColor(), alphaMult);
        tones[GRAY] = withAlpha(Misc.getGrayColor(), alphaMult);
        tones[TYPED] = withAlpha(Misc.getHighlightColor(), alphaMult);
    }

    private static Color withAlpha(Color color, float alphaMult) {
        int alpha = Math.max(0, Math.min(255, Math.round(color.getAlpha() * alphaMult)));
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
    }

    private static void drawQuad(float x, float y, float w, float h, Color color, float alphaMult) {
        setColor(color, alphaMult);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x, y);
        GL11.glVertex2f(x, y + h);
        GL11.glVertex2f(x + w, y + h);
        GL11.glVertex2f(x + w, y);
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void drawBorder(float x, float y, float w, float h, Color color, float alphaMult) {
        setColor(color, alphaMult);
        GL11.glBegin(GL11.GL_LINE_LOOP);
        GL11.glVertex2f(x, y);
        GL11.glVertex2f(x, y + h);
        GL11.glVertex2f(x + w, y + h);
        GL11.glVertex2f(x + w, y);
        GL11.glEnd();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void setColor(Color color, float alphaMult) {
        Color c = withAlpha(color, alphaMult);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4ub((byte) c.getRed(), (byte) c.getGreen(), (byte) c.getBlue(), (byte) c.getAlpha());
    }

    @Override
    public void buttonPressed(Object buttonId) {
    }
}