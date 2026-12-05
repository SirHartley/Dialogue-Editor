package dialogueeditor.rules;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class RulesCsv {

    private enum Kind {
        CHAR, QUOTE, CR
    }

    private record Unit(Kind kind, String text, int start, int end) {

    }

    public record Cell(int start, int end, String value) {

    }

    public record Row(int start, boolean comment, List<Cell> cells) {

        public String value(int column) {
            return column >= 0 && column < cells.size() ? cells.get(column).value() : null;
        }
    }

    private record Edit(int start, int end, byte[] bytes) {

    }

    private final byte[] bytes;
    private final List<String> header;
    private final List<Row> rows;
    private final Map<String, Row> byId = new HashMap<>();
    private final boolean crlf;
    private int[] lines;

    private RulesCsv(byte[] bytes, List<String> header, List<Row> rows, boolean crlf) {
        this.bytes = bytes;
        this.header = header;
        this.rows = rows;
        this.crlf = crlf;
        int id = column("id");
        for (Row row : rows) {
            String key = row.value(id);
            if (!row.comment() && key != null && !key.isEmpty()) byId.putIfAbsent(key, row);
        }
    }

    public byte[] bytes() {
        return bytes;
    }

    public List<String> header() {
        return Collections.unmodifiableList(header);
    }

    public List<Row> rows() {
        return Collections.unmodifiableList(rows);
    }

    public int column(String name) {
        return header.indexOf(name);
    }

    public Row row(String id) {
        return byId.get(id);
    }

    // 1 based line of the row in the file it was read from, the header is line 1
    public int line(Row row) {
        if (lines != null) return lines[rows.indexOf(row)];
        int line = 1;
        for (int i = 0; i < row.start(); i++) {
            if (bytes[i] == '\n') line++;
        }
        return line;
    }

    // the header and the rows whose first cell names one of the ids; walks the bytes with the loader's quote rules and builds cells only for those rows
    public static RulesCsv rows(byte[] b, Collection<String> ids) {
        int longest = 0;
        for (String id : ids) longest = Math.max(longest, id.getBytes(StandardCharsets.UTF_8).length);
        int limit = longest;
        return pick(b, (start, end, firstEnd) -> wanted(b, start, firstEnd, limit, ids));
    }

    // the header and the rows that hold every needle somewhere in their bytes; the caller checks the cells
    public static RulesCsv rowsWith(byte[] b, List<String> needles) {
        return rowsWith(b, needles, List.of(), Integer.MAX_VALUE);
    }

    // as above, for rows that also hold one of any when any is not empty; stops after limit rows
    public static RulesCsv rowsWith(byte[] b, List<String> needles, Collection<String> any, int limit) {
        List<byte[]> wanted = new ArrayList<>();
        for (String needle : needles) wanted.add(needle.getBytes(StandardCharsets.UTF_8));
        List<byte[]> one = new ArrayList<>();
        for (String needle : any) one.add(needle.getBytes(StandardCharsets.UTF_8));
        int[] left = {limit};
        return pick(b, (start, end, firstEnd) -> {
            if (left[0] <= 0) return false;
            for (byte[] needle : wanted) {
                if (!holds(b, start, end, needle)) return false;
            }
            boolean found = one.isEmpty();
            for (int i = 0; i < one.size() && !found; i++) found = holds(b, start, end, one.get(i));
            if (found) left[0]--;
            return found;
        });
    }

    // id and trigger of every row whose first two cells are plain text, without building the other cells
    public static List<String[]> heads(byte[] b) {
        List<String[]> heads = new ArrayList<>();
        pick(b, (start, end, firstEnd) -> {
            while (start < firstEnd && b[start] == '\r') start++;
            int from = firstEnd + 1;
            int to = from;
            while (to < end && b[to] != ',' && b[to] != '\n' && b[to] != '\r') to++;
            if (start < firstEnd && from < to && b[start] != '#' && plain(b, start, firstEnd) && plain(b, from, to)) {
                heads.add(new String[]{new String(b, start, firstEnd - start, StandardCharsets.US_ASCII).trim(), new String(b, from, to - from, StandardCharsets.US_ASCII).trim()});
            }
            return false;
        });
        return heads;
    }

    // the named columns of every row that is no comment, in the order named, without building the other cells; a column the file lacks reads empty.
    // bad bytes read as ' like in parse, one per byte the decoder gives up on
    public static List<String[]> cells(byte[] b, String... names) {
        List<String[]> rows = new ArrayList<>();
        int at = b.length >= 3 && (b[0] & 0xff) == 0xef && (b[1] & 0xff) == 0xbb && (b[2] & 0xff) == 0xbf ? 3 : 0;
        int headerEnd = at;
        while (headerEnd < b.length && b[headerEnd] != '\n') headerEnd++;
        if (headerEnd >= b.length) return rows;
        String[] header = new String(b, at, headerEnd - at, StandardCharsets.UTF_8).replace("\r", "").split(",");
        int[] slots = new int[header.length];
        for (int i = 0; i < header.length; i++) {
            String name = header[i].trim();
            if (name.startsWith("\"")) name = name.substring(1);
            if (name.endsWith("\"")) name = name.substring(0, name.length() - 1);
            slots[i] = Arrays.asList(names).indexOf(name);
        }

        String[] row = null;
        StringBuilder value = new StringBuilder();
        boolean rowStart = true;
        boolean skipped = false;
        boolean quoted = false;
        int column = 0;
        int slot = -1;
        int run = 0;
        for (at = headerEnd + 1; at <= b.length; at++) {
            boolean end = at == b.length;
            if (rowStart && (end || b[at] != '\r')) {
                rowStart = false;
                skipped = end || b[at] == '#' || b[at] == '\n';
                row = new String[names.length];
                Arrays.fill(row, "");
                column = 0;
                slot = slots.length > 0 ? slots[0] : -1;
                run = at;
            }
            int quote = end ? 0 : quoteLength(b, at);
            if (quote > 0) {
                if (slot >= 0) value.append(new String(b, run, at - run, StandardCharsets.UTF_8));
                int next = at + quote;
                while (next < b.length && b[next] == '\r') next++;
                int second = next < b.length ? quoteLength(b, next) : 0;
                if (second > 0) {
                    if (slot >= 0) value.append('"');
                    at = next + second;
                } else {
                    quoted = !quoted;
                    at += quote;
                }
                run = at--;
                continue;
            }
            if (quoted && !end || !end && b[at] != ',' && b[at] != '\n') continue;
            if (slot >= 0) {
                value.append(new String(b, run, at - run, StandardCharsets.UTF_8));
                row[slot] = value.toString().replace("\r", "").replace('\u2018', '\'').replace('\ufffd', '\'');
                value.setLength(0);
            }
            column++;
            slot = column < slots.length ? slots[column] : -1;
            run = at + 1;
            if (end || b[at] == '\n') {
                if (!skipped) rows.add(row);
                rowStart = true;
            }
        }
        return rows;
    }

    private static boolean plain(byte[] b, int start, int end) {
        for (int i = start; i < end; i++) {
            if (b[i] <= 0 || b[i] == '"') return false;
        }
        return true;
    }

    private interface RowTest {

        boolean wanted(int start, int end, int firstEnd);
    }

    // ascii letters match in either case
    private static boolean holds(byte[] b, int start, int end, byte[] needle) {
        outer:
        for (int i = start; i <= end - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (lower(b[i + j]) != lower(needle[j])) continue outer;
            }
            return true;
        }
        return needle.length == 0;
    }

    private static byte lower(byte c) {
        return c >= 'A' && c <= 'Z' ? (byte) (c + 32) : c;
    }

    private static RulesCsv pick(byte[] b, RowTest test) {
        int at = b.length >= 3 && (b[0] & 0xff) == 0xef && (b[1] & 0xff) == 0xbb && (b[2] & 0xff) == 0xbf ? 3 : 0;
        while (at < b.length && b[at] != '\n') at++;
        if (at >= b.length) return parse(b);
        int headerEnd = ++at;

        List<int[]> picked = new ArrayList<>();
        int size = headerEnd;
        int line = 2;
        int rowStart = at;
        int rowLine = line;
        int firstEnd = -1;
        boolean quoted = false;
        while (at <= b.length) {
            boolean end = at == b.length;
            int quote = end ? 0 : quoteLength(b, at);
            if (quote > 0) {
                int next = at + quote;
                while (next < b.length && b[next] == '\r') next++;
                int second = next < b.length ? quoteLength(b, next) : 0;
                if (second > 0) {
                    at = next + second;
                } else {
                    quoted = !quoted;
                    at += quote;
                }
                continue;
            }
            if (!end && b[at] == '\n') line++;
            if (!quoted && firstEnd < 0 && (end || b[at] == ',' || b[at] == '\n')) firstEnd = at;
            if (!quoted && (end || b[at] == '\n')) {
                if (test.wanted(rowStart, at, firstEnd)) {
                    picked.add(new int[]{rowStart, at, rowLine});
                    size += at - rowStart + 1;
                }
                rowStart = at + 1;
                rowLine = line;
                firstEnd = -1;
            }
            at++;
        }
        if (quoted) throw new IllegalStateException("Mismatched quotes in rules file");

        byte[] part = new byte[size];
        System.arraycopy(b, 0, part, 0, headerEnd);
        int to = headerEnd;
        int[] lines = new int[picked.size()];
        for (int i = 0; i < picked.size(); i++) {
            int[] row = picked.get(i);
            System.arraycopy(b, row[0], part, to, row[1] - row[0]);
            to += row[1] - row[0];
            part[to++] = '\n';
            lines[i] = row[2];
        }
        RulesCsv csv = parse(part);
        if (csv.rows.size() != lines.length) return parse(b);
        csv.lines = lines;
        return csv;
    }

    // a straight quote, or a run of curly double quotes, which the loader reads as one quote
    private static int quoteLength(byte[] b, int at) {
        if (b[at] == '"') return 1;
        int end = at;
        while (end + 2 < b.length && (b[end] & 0xff) == 0xe2 && (b[end + 1] & 0xff) == 0x80
                && ((b[end + 2] & 0xff) == 0x9c || (b[end + 2] & 0xff) == 0x9d)) {
            end += 3;
        }
        return end - at;
    }

    private static boolean wanted(byte[] b, int start, int end, int longest, Collection<String> ids) {
        while (start < end && b[start] == '\r') start++;
        if (start >= end || b[start] == '#') return false;
        boolean plain = true;
        for (int i = start; i < end && plain; i++) plain = b[i] > 0 && b[i] != '"' && b[i] != '\r';
        if (plain) return end - start <= longest && ids.contains(new String(b, start, end - start, StandardCharsets.US_ASCII));

        List<Unit> units = decode(Arrays.copyOfRange(b, start, end));
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < units.size(); i++) {
            Unit unit = units.get(i);
            if (unit.kind() == Kind.QUOTE) {
                int next = nextSolid(units, i + 1);
                if (next < 0 || units.get(next).kind() != Kind.QUOTE) continue;
                value.append('"');
                i = next;
            } else if (unit.kind() == Kind.CHAR) {
                value.append(text(unit));
            }
        }
        return ids.contains(value.toString());
    }

    // mirrors the game's loader: utf-8, \r dropped, curly double quote runs act as quotes, curly single and bad bytes read as '
    public static RulesCsv parse(byte[] bytes) {
        List<Unit> units = decode(bytes);
        int newline = -1;
        for (int i = 0; i < units.size(); i++) {
            Unit unit = units.get(i);
            if (unit.kind() == Kind.CHAR && unit.text().equals("\n")) {
                newline = i;
                break;
            }
        }
        boolean crlf = newline > 0 && units.get(newline - 1).kind() == Kind.CR;
        List<String> header = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        if (newline < 0) return new RulesCsv(bytes, header, rows, crlf);

        StringBuilder line = new StringBuilder();
        for (int i = 0; i < newline; i++) {
            Unit unit = units.get(i);
            if (unit.kind() == Kind.QUOTE) line.append('"');
            else if (unit.kind() == Kind.CHAR) line.append(text(unit));
        }
        for (String name : line.toString().split(",")) {
            name = name.trim();
            if (name.startsWith("\"")) name = name.substring(1);
            if (name.endsWith("\"")) name = name.substring(0, name.length() - 1);
            header.add(name.replace("\"\"", "\""));
        }

        int end = bytes.length;
        units = new ArrayList<>(units.subList(newline + 1, units.size()));
        units.add(new Unit(Kind.CHAR, "\n", end, end));
        parseRows(units, rows);
        return new RulesCsv(bytes, header, rows, crlf);
    }

    private static void parseRows(List<Unit> units, List<Row> rows) {
        boolean rowStart = true;
        boolean comment = false;
        boolean emptyLine = false;
        boolean quoted = false;
        int cellStart = units.get(0).start();
        int rowOffset = cellStart;
        List<Cell> cells = new ArrayList<>();
        StringBuilder value = new StringBuilder();

        for (int i = 0; i < units.size(); i++) {
            Unit unit = units.get(i);
            if (unit.kind() == Kind.CR) continue;
            if (rowStart) {
                rowStart = false;
                comment = unit.kind() == Kind.CHAR && unit.text().equals("#");
                emptyLine = unit.kind() == Kind.CHAR && unit.text().equals("\n");
                rowOffset = cellStart;
                cells = new ArrayList<>();
                value = new StringBuilder();
            }
            if (unit.kind() == Kind.QUOTE) {
                int next = nextSolid(units, i + 1);
                if (next >= 0 && units.get(next).kind() == Kind.QUOTE) {
                    value.append('"');
                    i = next;
                } else {
                    quoted = !quoted;
                }
            } else if (!quoted && (unit.text().equals(",") || unit.text().equals("\n"))) {
                cells.add(new Cell(cellStart, trimCr(units, i, cellStart), value.toString()));
                value = new StringBuilder();
                cellStart = unit.end();
                if (unit.text().equals("\n")) {
                    if (!emptyLine) rows.add(new Row(rowOffset, comment, cells));
                    rowStart = true;
                }
            } else {
                value.append(text(unit));
            }
        }
        if (quoted) throw new IllegalStateException("Mismatched quotes in rules file");
    }

    private static String text(Unit unit) {
        return unit.text().equals("\u2018") ? "'" : unit.text();
    }

    private static int nextSolid(List<Unit> units, int from) {
        for (int i = from; i < units.size(); i++) {
            if (units.get(i).kind() != Kind.CR) return i;
        }
        return -1;
    }

    private static int trimCr(List<Unit> units, int separator, int cellStart) {
        int end = units.get(separator).start();
        for (int i = separator - 1; i >= 0 && units.get(i).kind() == Kind.CR && units.get(i).start() >= cellStart; i--) {
            end = units.get(i).start();
        }
        return end;
    }

    private static List<Unit> decode(byte[] b) {
        List<Unit> units = new ArrayList<>();
        int i = b.length >= 3 && (b[0] & 0xff) == 0xef && (b[1] & 0xff) == 0xbb && (b[2] & 0xff) == 0xbf ? 3 : 0;
        while (i < b.length) {
            int length = sequenceLength(b, i);
            int codePoint = length == 0 ? 0xfffd : codePoint(b, i, length);
            if (length == 0) length = 1;
            Unit unit = unit(codePoint, i, i + length);
            Unit last = units.isEmpty() ? null : units.get(units.size() - 1);
            if (last != null && last.end() == unit.start() && merges(last, unit)) {
                units.set(units.size() - 1, new Unit(last.kind(), last.text(), last.start(), unit.end()));
            } else {
                units.add(unit);
            }
            i += length;
        }
        return units;
    }

    private static Unit unit(int codePoint, int start, int end) {
        if (codePoint == '\r') return new Unit(Kind.CR, "", start, end);
        if (codePoint == '"') return new Unit(Kind.QUOTE, "\"", start, end);
        if (codePoint == 0x201c || codePoint == 0x201d) return new Unit(Kind.QUOTE, "“", start, end);
        if (codePoint == 0x2018 || codePoint == 0x2019 || codePoint == 0xfffd) return new Unit(Kind.CHAR, "‘", start, end);
        return new Unit(Kind.CHAR, new String(Character.toChars(codePoint)), start, end);
    }

    // a run of curly quotes collapses into one character before parsing
    private static boolean merges(Unit last, Unit next) {
        return last.text().equals(next.text()) && (last.text().equals("“") || last.text().equals("‘"));
    }

    private static int sequenceLength(byte[] b, int i) {
        int lead = b[i] & 0xff;
        if (lead < 0x80) return 1;
        int length;
        if (lead >= 0xc2 && lead <= 0xdf) length = 2;
        else if (lead >= 0xe0 && lead <= 0xef) length = 3;
        else if (lead >= 0xf0 && lead <= 0xf4) length = 4;
        else return 0;
        if (i + length > b.length) return 0;
        for (int k = 1; k < length; k++) {
            if ((b[i + k] & 0xc0) != 0x80) return 0;
        }
        return length;
    }

    private static int codePoint(byte[] b, int i, int length) {
        int lead = b[i] & 0xff;
        if (length == 1) return lead;
        int value = lead & (0xff >> (length + 1));
        for (int k = 1; k < length; k++) value = (value << 6) | (b[i + k] & 0x3f);
        return value;
    }

    public static String normalize(String text) {
        return text.replace("\r", "").replaceAll("[\\u201c\\u201d]+", "\"").replaceAll("[\\u2018\\u2019\\ufffd]+", "'");
    }

    // a curly double quote in a cell would end the cell for the game, so new text only gets straight quotes
    public static String straighten(String text) {
        return text.replace("\r", "").replace('\u201c', '"').replace('\u201d', '"').replace('\u2018', '\'').replace('\u2019', '\'');
    }

    public byte[] write(Map<Row, Map<Integer, String>> changes) {
        if (lines != null) throw new IllegalStateException("Only a whole file can be written");
        List<Edit> edits = new ArrayList<>();
        for (var change : changes.entrySet()) {
            Row row = change.getKey();
            for (var cell : change.getValue().entrySet()) {
                int column = cell.getKey();
                byte[] encoded = encode(straighten(cell.getValue()));
                if (column < row.cells().size()) {
                    Cell target = row.cells().get(column);
                    edits.add(new Edit(target.start(), target.end(), encoded));
                } else {
                    int at = row.cells().get(row.cells().size() - 1).end();
                    byte[] commas = ",".repeat(column - row.cells().size() + 1).getBytes(StandardCharsets.UTF_8);
                    byte[] joined = new byte[commas.length + encoded.length];
                    System.arraycopy(commas, 0, joined, 0, commas.length);
                    System.arraycopy(encoded, 0, joined, commas.length, encoded.length);
                    edits.add(new Edit(at, at, joined));
                }
            }
        }
        edits.sort((a, b) -> a.start() != b.start() ? Integer.compare(a.start(), b.start()) : Integer.compare(a.end(), b.end()));
        int size = bytes.length;
        int at = 0;
        for (Edit edit : edits) {
            if (edit.start() < at) throw new IllegalStateException("Overlapping cell edits");
            size += edit.bytes().length - (edit.end() - edit.start());
            at = edit.end();
        }
        // java.io.ByteArrayOutputStream is blocked by the script class loader
        byte[] result = new byte[size];
        int to = 0;
        at = 0;
        for (Edit edit : edits) {
            System.arraycopy(bytes, at, result, to, edit.start() - at);
            to += edit.start() - at;
            System.arraycopy(edit.bytes(), 0, result, to, edit.bytes().length);
            to += edit.bytes().length;
            at = edit.end();
        }
        System.arraycopy(bytes, at, result, to, bytes.length - at);
        verify(result, changes);
        return result;
    }

    // bytes of a new file that holds only the header
    public static byte[] blank(List<String> header) {
        return (String.join(",", header) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    // adds a row at the end, values by column name; every other byte stays, a missing last line break is added first
    public byte[] append(Map<String, String> values) {
        return insert(null, values);
    }

    // adds a row behind the given row of this file, at the end for null
    public byte[] insert(Row after, Map<String, String> values) {
        if (lines != null) throw new IllegalStateException("Only a whole file can be written");
        for (var value : values.entrySet()) {
            if (!value.getValue().isEmpty() && column(value.getKey()) < 0) throw new IllegalStateException("The file has no " + value.getKey() + " column");
        }
        int index = rows.size();
        int at = bytes.length;
        if (after != null) {
            index = rows.indexOf(after) + 1;
            if (index <= 0 || after.cells().isEmpty()) throw new IllegalStateException("The row to add behind is not in the file");
            int end = after.cells().get(after.cells().size() - 1).end();
            while (end < bytes.length && bytes[end] != '\n') end++;
            at = Math.min(bytes.length, end + 1);
        }
        String newline = crlf ? "\r\n" : "\n";
        List<String> expected = new ArrayList<>();
        StringBuilder row = new StringBuilder();
        if (at == bytes.length && bytes.length > 0 && bytes[bytes.length - 1] != '\n') row.append(newline);
        for (int i = 0; i < header.size(); i++) {
            String value = straighten(values.getOrDefault(header.get(i), ""));
            expected.add(value);
            if (i > 0) row.append(',');
            row.append(new String(encode(value), StandardCharsets.UTF_8));
        }
        row.append(newline);
        byte[] added = row.toString().getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[bytes.length + added.length];
        System.arraycopy(bytes, 0, result, 0, at);
        System.arraycopy(added, 0, result, at, added.length);
        System.arraycopy(bytes, at, result, at + added.length, bytes.length - at);

        RulesCsv written = parse(result);
        if (!written.header.equals(header) || written.rows.size() != rows.size() + 1) throw new IllegalStateException("File with the new row does not read back with one more row");
        for (int i = 0; i < rows.size(); i++) {
            if (!values(rows.get(i)).equals(values(written.rows.get(i < index ? i : i + 1)))) throw new IllegalStateException("File with the new row changes row " + (i + 1));
        }
        List<String> read = values(written.rows.get(index));
        for (int i = 0; i < expected.size(); i++) {
            if (!normalize(expected.get(i)).equals(normalize(i < read.size() ? read.get(i) : ""))) throw new IllegalStateException("The new row reads back a different value");
        }
        return result;
    }

    private static List<String> values(Row row) {
        List<String> values = new ArrayList<>();
        for (Cell cell : row.cells()) values.add(cell.value());
        return values;
    }

    private byte[] encode(String value) {
        if (value.isEmpty()) return new byte[0];
        String text = "\"" + value.replace("\"", "\"\"") + "\"";
        if (crlf) text = text.replace("\n", "\r\n");
        return text.getBytes(StandardCharsets.UTF_8);
    }

    // the new file must read back exactly as intended: same rows, same cells, only the edited values changed
    private void verify(byte[] result, Map<Row, Map<Integer, String>> changes) {
        RulesCsv after = parse(result);
        if (!after.header.equals(header) || after.rows.size() != rows.size()) {
            throw new IllegalStateException("Edited file does not read back with the same rows");
        }
        for (int i = 0; i < rows.size(); i++) {
            Row before = rows.get(i);
            Row now = after.rows.get(i);
            Map<Integer, String> edited = changes.getOrDefault(before, Map.of());
            int columns = Math.max(before.cells().size(), edited.keySet().stream().mapToInt(c -> c + 1).max().orElse(0));
            if (before.comment() != now.comment() || now.cells().size() != columns) {
                throw new IllegalStateException("Edited file changes the layout of row " + (i + 1));
            }
            for (int c = 0; c < columns; c++) {
                String expected = edited.containsKey(c) ? straighten(edited.get(c)) : before.value(c);
                if (expected == null) expected = "";
                if (!normalize(expected).equals(normalize(now.value(c)))) {
                    throw new IllegalStateException("Edited file reads back a different value in row " + (i + 1));
                }
            }
        }
    }
}
