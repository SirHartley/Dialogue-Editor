package dialogueeditor.tools;

import dialogueeditor.rules.RowChecks;
import dialogueeditor.rules.TextChecks;
import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowHighlights;
import dialogueeditor.rules.RowWords;
import dialogueeditor.rules.RuleFiles;
import dialogueeditor.rules.RuleNames;
import dialogueeditor.rules.RulesCsv;
import dialogueeditor.rules.RulesIndex;
import dialogueeditor.rules.ScriptTokens;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// headless checks for the rules.csv reader and writer; an optional path also round trips a real rules file
public final class RulesCsvChecks {

    private static final String HEADER = "id,trigger,conditions,script,text,options,notes\n";

    private static int checks;

    private RulesCsvChecks() {
    }

    public static void main(String[] args) throws Exception {
        checkParse();
        checkWrite();
        checkVariants();
        checkOptions();
        checkScript();
        checkReview();
        checkRows();
        checkIndex();
        checkAppend();
        checkNames();
        checkRowChecks();
        checkWords();
        checkText();
        checkHighlights();
        for (String arg : args) checkFile(Path.of(arg));
        System.out.println("Rules csv: " + checks + " checks passed");
    }

    private static void checkNames() {
        String file = HEADER + "n1,X,$global.sg_met score:5,$sg_fee = 500 0,\"Pay $500, $playerName. $HeOrShe waits, $sg_fee$global.sg_met.\",\"go:Ask $market.sg_berthFee.\",$ alone $_x $9\n";
        require(RuleNames.scan(bytes(file)).equals(Set.of("$global.sg_met", "$sg_fee", "$playerName", "$HeOrShe", "$market.sg_berthFee", "$_x")), "names of a file");
        require(RuleNames.end("$playerName.", 0) == 11, "sentence dot is not part of a name");
        require(RuleNames.end("$global.sg_met, then", 0) == 14, "memory and key");
        require(RuleNames.end("a $ b", 2) == 3 && RuleNames.end("$500", 0) == 1, "no name behind the $");
        require(RuleNames.end("$a.b.", 0) == 4 && RuleNames.end("$a..b", 0) == 2, "dots only between parts");
    }

    private static void checkParse() {
        String file = "\ufeff" + HEADER
                + "# comment row,\"with, comma\"\n"
                + "\n"
                + "a1,OpenInteractionDialog,,\"AddText \"\"Hi\"\"\",\"Line one\nLine two\",\"opt1:Go\n0:opt2:Stay\",\n"
                + "a2,X,,,It\u2019s fine,,\n"
                + "a3,X,,,\u201cquoted\u201d,,\n"
                + "a1,Y,,,duplicate,,\n";
        RulesCsv csv = RulesCsv.parse(bytes(file));
        require(csv.header().equals(List.of("id", "trigger", "conditions", "script", "text", "options", "notes")), "header with bom");
        require(csv.rows().size() == 5, "comment kept, empty line skipped");
        require(csv.rows().get(0).comment(), "comment row");
        RulesCsv.Row a1 = csv.row("a1");
        require(a1.value(csv.column("script")).equals("AddText \"Hi\""), "doubled quotes");
        require(a1.value(csv.column("text")).equals("Line one\nLine two"), "multi line cell");
        require(a1.value(csv.column("trigger")).equals("OpenInteractionDialog"), "first row with an id wins");
        require(csv.row("a2").value(csv.column("text")).equals("It's fine"), "curly single reads as '");
        require(csv.row("a3").value(csv.column("text")).equals("quoted"), "curly doubles act as quotes");

        RulesCsv crlf = RulesCsv.parse(bytes(file.replace("\n", "\r\n")));
        require(crlf.row("a1").value(crlf.column("text")).equals("Line one\nLine two"), "crlf dropped from values");
        require(crlf.rows().size() == 5, "crlf rows");
    }

    private static void checkWrite() {
        String file = HEADER + "a1,X,,,\"Old text\",,\nb1,Y,,,Keep me,,note\nc1,Z\n";
        RulesCsv csv = RulesCsv.parse(bytes(file));
        byte[] out = csv.write(Map.of(csv.row("a1"), Map.of(csv.column("text"), "New \"quoted\" text")));
        String written = string(out);
        require(written.equals(HEADER + "a1,X,,,\"New \"\"quoted\"\" text\",,\nb1,Y,,,Keep me,,note\nc1,Z\n"), "only the cell changes");
        require(RulesCsv.parse(out).row("a1").value(4).equals("New \"quoted\" text"), "reads back");

        out = csv.write(Map.of(csv.row("c1"), Map.of(csv.column("notes"), "n")));
        require(string(out).endsWith("c1,Z,,,,,\"n\"\n"), "short row gets its missing columns");

        out = csv.write(Map.of(csv.row("a1"), Map.of(csv.column("text"), "\u201ccurly\u201d")));
        require(RulesCsv.parse(out).row("a1").value(4).equals("\"curly\""), "curly doubles straightened");

        RulesCsv crlf = RulesCsv.parse(bytes(file.replace("\n", "\r\n")));
        out = crlf.write(Map.of(crlf.row("a1"), Map.of(crlf.column("text"), "two\nlines")));
        require(string(out).contains("\"two\r\nlines\""), "crlf file keeps crlf");
        require(string(out).contains("b1,Y,,,Keep me,,note\r\n"), "crlf rest untouched");

        out = csv.write(Map.of(csv.row("a1"), Map.of(csv.column("text"), "")));
        require(string(out).startsWith(HEADER + "a1,X,,,,,\n"), "empty value writes an empty cell");
        require(csv.write(Map.of()).length == file.length(), "no changes, same bytes");
    }

    private static void checkVariants() {
        String cell = "First\nOR\nSecond\nOR\nThird\n\n";
        List<RowEdits.Piece> pieces = RowEdits.variants(cell);
        require(pieces.size() == 3 && pieces.get(1).text().equals("Second"), "variants split");
        require(RowEdits.replaceVariant(cell, 1, "Second", "Two  ").equals("First\nOR\nTwo\nOR\nThird\n\n"), "variant replaced");
        require(RowEdits.replaceVariant(cell, 0, "First", "").equals("Second\nOR\nThird\n\n"), "first variant removed");
        require(RowEdits.replaceVariant(cell, 2, "Third", "").equals("First\nOR\nSecond\n\n"), "last variant removed");
        require(RowEdits.replaceVariant("Only", 0, "Only", "").isEmpty(), "single variant emptied");
        require(RowEdits.replaceVariant("It\u2019s", 0, "It's", "Its").equals("Its"), "curly quote matches straight");
        editFails(() -> RowEdits.replaceVariant(cell, 1, "Changed", "x"), "stale text rejected");
        editFails(() -> RowEdits.replaceVariant(cell, 5, "Second", "x"), "missing variant rejected");
        require(RowEdits.addVariant(cell, 3, "Fourth \n").equals("First\nOR\nSecond\nOR\nThird\nOR\nFourth\n\n"), "variant added before the trailing breaks");
        require(RowEdits.variants(RowEdits.addVariant("Only", 1, "More")).size() == 2, "variant added to a single text");
        editFails(() -> RowEdits.addVariant(cell, 2, "x"), "variant count changed, add rejected");
        editFails(() -> RowEdits.addVariant("", 1, "x"), "no variant added to an empty cell");
        editFails(() -> RowEdits.addVariant(cell, 3, " "), "empty variant rejected");
    }

    private static void checkOptions() {
        String cell = "\n opt1:Go there\n#hidden:x\n10:opt2:Stay\n";
        List<RowEdits.OptionLine> options = RowEdits.options(cell);
        require(options.size() == 2 && options.get(0).id().equals("opt1"), "option ids, comment line skipped");
        require(options.get(1).id().equals("opt2") && options.get(1).text().equals("Stay"), "ordered option");
        require(RowEdits.replaceOptionText(cell, "opt2", "Stay", "Leave").equals("\n opt1:Go there\n#hidden:x\n10:opt2:Leave\n"), "ordered label replaced");
        require(RowEdits.replaceOptionText(cell, "opt1", "Go there", "Go").equals("\n opt1:Go\n#hidden:x\n10:opt2:Stay\n"), "label replaced");
        editFails(() -> RowEdits.replaceOptionText(cell, "opt1", "Go there", "a:b"), "colon rejected");
        editFails(() -> RowEdits.replaceOptionText(cell, "opt1", "Go there", "a\nb"), "newline rejected");
        editFails(() -> RowEdits.replaceOptionText(cell, "opt1", "Nope", "x"), "stale label rejected");

        List<RowEdits.OptionRow> rows = RowEdits.optionRows(cell);
        require(rows.size() == 3 && rows.get(0).id().equals("opt1") && rows.get(0).order().isEmpty() && rows.get(0).text().equals("Go there"), "option row without order");
        require("#hidden:x".equals(rows.get(1).raw()) && rows.get(2).order().equals("10") && rows.get(2).id().equals("opt2") && rows.get(2).text().equals("Stay"), "comment line kept, ordered row");
        require(RowEdits.optionsCell(rows).equals("opt1:Go there\n#hidden:x\n10:opt2:Stay"), "cell from rows, kept lines in place");
        List<RowEdits.OptionRow> edited = new ArrayList<>(List.of(new RowEdits.OptionRow("", "a", "Go", null), new RowEdits.OptionRow("", "", "", null), new RowEdits.OptionRow("2", "b", "Stay: here", null)));
        require(RowEdits.optionsCell(edited).equals("a:Go\n2:b:Stay: here"), "a row without id and label is left out");
        require(RowEdits.optionRows("1:b:Stay: here").get(0).text().equals("Stay: here") && RowEdits.optionRows("lone").get(0).id().equals("lone"), "rows the loader refuses keep their text");
        require(RowEdits.optionRows("").isEmpty() && RowEdits.optionRows(" \n").isEmpty() && RowEdits.optionsCell(List.of()).isEmpty(), "empty options cell");
        require(RowEdits.replaceCell("$a == 1\r\n", "$a == 1\n", "$a == 2", "conditions").equals("$a == 2"), "whole cell replaced");
        editFails(() -> RowEdits.replaceCell("$a == 3", "$a == 1", "$a == 2", "conditions"), "stale cell rejected");
    }

    private static void checkScript() {
        List<ScriptTokens.Token> tokens = ScriptTokens.tokenize("AddText \"Say \\\"hi\\\"\\nnow\" bad");
        require(tokens.size() == 3 && tokens.get(1).string().equals("Say \"hi\"\nnow"), "quoted token with escapes");
        require(tokens.get(2).string().equals("bad"), "plain token after quotes");
        require(!ScriptTokens.tokenize("AddText \"$x\"").get(1).variable(), "quoted $ is a literal");
        require(ScriptTokens.tokenize("$a = -1").size() == 3, "minus before digit stays in the number");
        require(ScriptTokens.quote("a\"b\\c\nd").equals("\"a\\\"b\\\\c\\nd\""), "quote escapes");

        String cell = "  SetShortcut x \"ESCAPE\"\n# AddText \"Hi\"\nAddText \"Hi\" good\nSetOptionColor opt1 bad\n";
        String out = RowEdits.replaceArg(cell, "AddText", "Hi", 0, "Hi", ScriptTokens.quote("Hello \"you\""));
        require(out.equals("  SetShortcut x \"ESCAPE\"\n# AddText \"Hi\"\nAddText \"Hello \\\"you\\\"\" good\nSetOptionColor opt1 bad\n"), "AddText argument replaced");
        require(RowEdits.colorOf(cell, "opt1").equals("bad"), "colour read");
        require(RowEdits.setOptionColor(cell, "opt1", "story").endsWith("SetOptionColor opt1 story\n"), "colour changed");
        require(RowEdits.setOptionColor(cell, "opt1", null).equals("  SetShortcut x \"ESCAPE\"\n# AddText \"Hi\"\nAddText \"Hi\" good\n"), "colour line removed");
        require(RowEdits.setOptionColor(cell, "opt2", "255,0,0,255").equals(cell.stripTrailing() + "\nSetOptionColor opt2 255,0,0,255\n"), "colour line added");
        require(RowEdits.setOptionColor("", "opt2", "my colour").equals("SetOptionColor opt2 \"my colour\""), "colour added to empty cell");
        require(RowEdits.setOptionColor("SetOptionColor opt1 bad", "opt1", null).isEmpty(), "only line removed");
        require(RowEdits.hasHighlights("AddText x\nSetTextHighlights a b"), "highlights found");
        require(!RowEdits.hasHighlights("# SetTextHighlights a b"), "commented highlights ignored");
        editFails(() -> RowEdits.replaceArg(cell, "AddText", "Bye", 0, "Bye", "\"x\""), "missing line rejected");
    }

    private static void checkReview() {
        String note = RowEdits.addReview("", List.of("text"), "");
        require(note.equals(RowEdits.REVIEW + " text"), "new note");
        String merged = RowEdits.addReview("keep this\n" + note, List.of("text", "option opt1 label"), "");
        require(merged.equals("keep this\n" + RowEdits.REVIEW + " text, option opt1 label"), "note merged");
        String script = RowEdits.addReview("AddText \"x\"\n", List.of("AddText"), "# ");
        require(script.equals("AddText \"x\"\n# " + RowEdits.REVIEW + " AddText"), "script comment added");
        require(RowEdits.script(script).size() == 1, "script comment is skipped by the loader");
    }

    private static void checkRows() {
        String file = "\ufeff" + HEADER
                + "# a1,comment\n"
                + "a1,X,,,\"two\nlines, a2,\",,\n"
                + "\r\n"
                + "\"a2\",Y,,,\"say \"\"a3,\"\"\nmore\",,\n"
                + "a3,Z,,,\u201ccurly, cell\na1,\u201d,,\n"
                + "a10,Z,,,last";
        RulesCsv all = RulesCsv.parse(bytes(file));
        RulesCsv part = RulesCsv.rows(bytes(file), Set.of("a2", "a3", "missing"));
        require(part.header().equals(all.header()), "partial read keeps the header");
        RulesCsv held = RulesCsv.rowsWith(bytes(file), List.of("z", "CURLY"));
        require(held.rows().size() == 1 && held.row("a3") != null && held.row("a3").value(4).equals("curly, cell\na1,"), "rows that hold every needle, any case");
        require(RulesCsv.rowsWith(bytes(file), List.of("a1")).rows().size() == 4, "a needle matches anywhere in a row, comment rows too");
        require(RulesCsv.rowsWith(bytes(file), List.of("nowhere")).rows().isEmpty(), "no row holds the needle");
        require(RulesCsv.rowsWith(bytes(file), List.of("a1"), List.of(), 2).rows().size() == 2, "a needle read stops at its limit");
        RulesCsv either = RulesCsv.rowsWith(bytes(file), List.of("a"), List.of("curly", "LAST"), 9);
        require(either.rows().size() == 2 && either.row("a3") != null && either.row("a10") != null, "rows that hold one of the other needles");
        List<String[]> heads = RulesCsv.heads(bytes(file));
        require(heads.size() == 3 && heads.get(0)[0].equals("a1") && heads.get(0)[1].equals("X") && heads.get(2)[0].equals("a10") && heads.get(2)[1].equals("Z"),
                "heads of the rows with plain first cells, no comment rows");
        require(part.rows().size() == 2 && part.row("a1") == null, "only the named rows");
        require(part.row("a2").value(4).equals("say \"a3,\"\nmore") && part.row("a3").value(4).equals("curly, cell\na1,"), "named rows read whole");
        require(part.line(part.row("a2")) == 6 && part.line(part.row("a3")) == 8, "lines count cell line breaks");
        require(all.line(all.row("a2")) == 6 && all.line(all.row("a1")) == 3, "full read gives the same lines");
        RulesCsv odd = RulesCsv.rows(bytes(HEADER + "\"say \"\"hi\"\", you\",X,,,quoted id,,\n\u2019s,X,,,curly id,,\n"), Set.of("say \"hi\", you", "'s"));
        require(odd.rows().size() == 2 && odd.line(odd.row("'s")) == 3, "ids with quotes and commas");
        RulesCsv last = RulesCsv.rows(bytes(file), Set.of("a10"));
        require(last.rows().size() == 1 && last.row("a10").value(4).equals("last") && last.line(last.row("a10")) == 10, "last row without a line break");
        RulesCsv crlf = RulesCsv.rows(bytes(file.replace("\n", "\r\n")), Set.of("a1"));
        require(crlf.row("a1").value(4).equals("two\nlines, a2,") && crlf.line(crlf.row("a1")) == 3, "crlf partial read");
        try {
            part.write(Map.of());
            throw new AssertionError("partial read must not write");
        } catch (IllegalStateException expected) {
            checks++;
        }
        try {
            RulesCsv.rows(bytes(HEADER + "a1,X,,,\"open\n"), Set.of("a1"));
            throw new AssertionError("mismatched quotes must fail");
        } catch (IllegalStateException expected) {
            checks++;
        }
    }

    // files in merge order: mod a, mod b, the game
    private static void checkIndex() {
        String path = "data/campaign/rules.csv";
        String other = "data/campaign/rules/more.csv";
        RulesCsv a = RulesCsv.parse(bytes(HEADER + "shared,X,,,from a,,\nonlyA,X,,,a,,\n"));
        RulesCsv b = RulesCsv.parse(bytes(HEADER + "shared,X,,,from b,,\nonlyB,X,,,b,,\n\"#off\",X,,,b,,\n"));
        RulesCsv game = RulesCsv.parse(bytes(HEADER + "shared,X,,,from game,,\nvanilla,X,,,game,,\n"));
        RulesCsv more = RulesCsv.parse(bytes(HEADER + "shared,Y,,,from more,,\n"));
        List<RulesIndex.File> files = List.of(new RulesIndex.File(path, false, a), new RulesIndex.File(path, false, b),
                new RulesIndex.File(path, false, game), new RulesIndex.File(other, false, more));

        RulesIndex.Pick pick = RulesIndex.pick(files, "shared", "X", List.of("from a"));
        require(pick.loaded().file() == 0, "first mod in load order wins");
        require(pick.dropped().size() == 2 && pick.dropped().get(0).file() == 1 && pick.dropped().get(1).file() == 2, "later copies are dropped");
        require(RulesIndex.pick(files, "shared", "Y", null).loaded().file() == 3, "the trigger picks the path");
        require(RulesIndex.pick(files, "shared", "Y", null).dropped().isEmpty(), "another path's row is not a copy");
        require(RulesIndex.pick(files, "shared", null, List.of("from more")).loaded().file() == 3, "text picks the path without a trigger");
        require(RulesIndex.pick(files, "shared", null, null).loaded().file() == 0, "first path without a trigger or text");
        require(RulesIndex.pick(files, "vanilla", "X", null).loaded().file() == 2, "game row when no mod has it");
        require(RulesIndex.pick(files, "onlyB", "X", null).loaded().file() == 1, "row of the second mod");
        require(RulesIndex.pick(files, "nope", "X", null) == null, "unknown id");
        require(RulesIndex.pick(files, "#off", "X", null) == null, "ids behind # are not loaded");

        List<RulesIndex.File> replaced = List.of(new RulesIndex.File(path, false, a), new RulesIndex.File(path, true, b),
                new RulesIndex.File(path, false, game));
        pick = RulesIndex.pick(replaced, "shared", "X", null);
        require(pick.loaded().file() == 1 && pick.dropped().size() == 2, "a replacing mod is read alone");
        require(RulesIndex.pick(replaced, "vanilla", "X", null) == null && RulesIndex.pick(replaced, "onlyA", "X", null) == null, "rows of replaced files are not loaded");

        require(RulesIndex.matches("X ", "One\nOR\nTwo\n", "X", List.of("One", "Two")), "file matches the loaded rule");
        require(!RulesIndex.matches("X", "One", "X", List.of("Other")), "changed text");
        require(!RulesIndex.matches("X", "One", "Y", List.of("One")), "changed trigger");
        require(RulesIndex.matches("X", "", "X", List.of("")), "empty text");
    }

    private static void checkAppend() {
        List<String> header = List.of("id", "trigger", "conditions", "script", "text", "options", "notes");
        require(string(RulesCsv.blank(header)).equals(HEADER), "new file holds the header");
        RulesCsv csv = RulesCsv.parse(bytes(HEADER + "a1,X,,,one,,"));
        byte[] out = csv.append(Map.of("id", "b1", "trigger", "Y", "text", "say \"hi\",\ntwo", "notes", "override of Vanilla row, copied 0.98.5a-RC9"));
        require(string(out).equals(HEADER + "a1,X,,,one,,\n\"b1\",\"Y\",,,\"say \"\"hi\"\",\ntwo\",,\"override of Vanilla row, copied 0.98.5a-RC9\"\n"), "row added after a missing line break");
        RulesCsv after = RulesCsv.parse(out);
        require(after.rows().size() == 2 && after.row("b1").value(4).equals("say \"hi\",\ntwo") && after.line(after.row("b1")) == 3, "added row reads back");
        RulesCsv crlf = RulesCsv.parse(bytes((HEADER + "a1,X,,,one,,\n").replace("\n", "\r\n")));
        require(string(crlf.append(Map.of("id", "b1", "text", "t"))).endsWith("a1,X,,,one,,\r\n\"b1\",,,,\"t\",,\r\n"), "crlf file gets a crlf row");
        RulesCsv empty = RulesCsv.parse(RulesCsv.blank(header));
        require(RulesCsv.parse(empty.append(Map.of("id", "b1"))).row("b1") != null, "row added to a new file");
        try {
            RulesCsv.parse(bytes("id,trigger,text\na1,X,one\n")).append(Map.of("id", "b1", "script", "AddText x"));
            throw new AssertionError("a value for a missing column must fail");
        } catch (IllegalStateException expected) {
            checks++;
        }

        RulesCsv three = RulesCsv.parse(bytes(HEADER + "a1,X,,,\"one\ntwo\",,\n\n#note,,\na2,X,,,two,,\na3,X,,,three,,"));
        byte[] behind = three.insert(three.row("a1"), Map.of("id", "n1", "trigger", "DialogOptionSelected", "conditions", "$option == a"));
        require(string(behind).equals(HEADER + "a1,X,,,\"one\ntwo\",,\n\"n1\",\"DialogOptionSelected\",\"$option == a\",,,,\n\n#note,,\na2,X,,,two,,\na3,X,,,three,,"), "row added behind a row with a cell of two lines");
        RulesCsv read = RulesCsv.parse(behind);
        require(read.rows().size() == 5 && read.line(read.row("n1")) == 4 && read.row("a2").value(4).equals("two"), "row added in the middle reads back");
        require(string(three.insert(three.row("a3"), Map.of("id", "n2"))).endsWith("a3,X,,,three,,\n\"n2\",,,,,,\n"), "row added behind the last row without a line break");
        require(string(three.insert(null, Map.of("id", "n2"))).equals(string(three.append(Map.of("id", "n2")))), "no row to add behind means the end");
        RulesCsv crlfRows = RulesCsv.parse(bytes((HEADER + "a1,X,,,one,,\na2,X,,,two,,\n").replace("\n", "\r\n")));
        require(string(crlfRows.insert(crlfRows.row("a1"), Map.of("id", "n1"))).equals((HEADER + "a1,X,,,one,,\n\"n1\",,,,,,\na2,X,,,two,,\n").replace("\n", "\r\n")), "crlf file, row in the middle");
        try {
            three.insert(crlfRows.row("a1"), Map.of("id", "n1"));
            throw new AssertionError("a row of another file must fail");
        } catch (IllegalStateException expected) {
            checks++;
        }

        RuleFiles.RuleFile game = new RuleFiles.RuleFile(Path.of("data/campaign/rules.csv"), "Vanilla", "data/campaign/rules.csv", true, false, null, Integer.MAX_VALUE);
        RuleFiles.RuleFile first = new RuleFiles.RuleFile(Path.of("a/rules.csv"), "A", "data/campaign/rules.csv", false, false, "a", 0);
        RuleFiles.RuleFile second = new RuleFiles.RuleFile(Path.of("b/rules.csv"), "B", "data/campaign/rules.csv", false, false, "b", 1);
        RuleFiles.RuleFile replacing = new RuleFiles.RuleFile(Path.of("b/rules.csv"), "B", "data/campaign/rules.csv", false, true, "b", 1);
        require(RuleFiles.copyBlock(game, second) == null, "a copy of a game row loads");
        require(RuleFiles.copyBlock(second, first) == null, "a copy in an earlier mod loads");
        require("A loads before B, a copy would not load".equals(RuleFiles.copyBlock(first, second)), "a copy in a later mod does not load");
        require("B replaces rules.csv, a copy would not load".equals(RuleFiles.copyBlock(replacing, first)), "a copy beside a replacing mod does not load");
    }

    // every id read alone must give the row and line of the full read
    private static void checkRowChecks() {
        require(RowChecks.row("$option == a\n\n#note\n!$b score:5\nCmd $x 1\n!Cmd \"a b\"\n$n >= -2", "$a = true 0\n$n++\nunset $a\nAddText \"x == y\"",
                "a:Go\n#x\n10:b:Stay") == null, "a row the loader reads has no problem");
        bad(RowChecks.lines("Conditions", "$option == a\n$x = 1", false), "Conditions line 2: = sets", "= in conditions");
        bad(RowChecks.lines("Conditions", "$a\n=", false), "Conditions line 2: an operator needs", "lone = in conditions");
        bad(RowChecks.lines("Script", "$x == 1", true), "Script line 1: == compares", "== in script");
        bad(RowChecks.lines("Conditions", "$a\n \n$b", false), "Conditions line 2: a line of only spaces", "line of only spaces");
        bad(RowChecks.lines("Conditions", "$a == 1 != 2", false), "Conditions line 1: more than one", "two operators");
        bad(RowChecks.lines("Script", "$a = b = c", true), "Script line 1: more than one", "two = in script");
        bad(RowChecks.lines("Conditions", "Cmd == 1", false), "Conditions line 1: an operator needs", "operator on a command");
        bad(RowChecks.lines("Conditions", "$a ==", false), "Conditions line 1: nothing after the ==", "missing second value");
        bad(RowChecks.lines("Conditions", "!", false), "Conditions line 1: nothing after the !", "lone !");
        bad(RowChecks.lines("Conditions", "$a score:x", false), "Conditions line 1: score:", "score without a number");
        bad(RowChecks.lines("Conditions", "score:2", false), "Conditions line 1: only a score", "score alone");
        bad(RowChecks.lines("Script", "AddText \"open", true), "Script line 1: a quote", "open quote");
        bad(RowChecks.lines("Script", "AddText a\\", true), "Script line 1: a \\", "escape at the end");
        require(RowChecks.lines("Script", "$a += 1\n$b - 2", true) == null, "operators the game does not know are plain tokens");
        bad(RowChecks.options("a:Go\n$b:Stay"), "Option 2: an id can not start with $", "$ option id");
        bad(RowChecks.options("a:Go: now"), "Option 1: a label can not hold a colon", "colon in a label");
        bad(RowChecks.options("1:a:Go:now"), "Option 1: a label can not hold a colon", "colon in an ordered label");
        bad(RowChecks.options("a:Go\n \nb:Stay"), "Option 2: needs an id", "option line of only spaces");
        bad(RowChecks.options("just text"), "Option 1: needs an id", "option without a colon");
        require(RowChecks.options("") == null && RowChecks.lines("Script", "", true) == null, "empty cells have no problem");

        List<RowChecks.Call> calls = RowChecks.commands("$option == a\n\n#Note x\n!Cmd \"a b\" score:5\nOther $x 1\n!$b\n$n >= -2\nunset $a\nBroken \"open");
        require(calls.size() == 3 && calls.get(0).equals(new RowChecks.Call(4, "Cmd")) && calls.get(1).equals(new RowChecks.Call(5, "Other"))
                && calls.get(2).equals(new RowChecks.Call(8, "unset")), "commands of a cell with their lines");
        require(RowChecks.commands("").isEmpty() && RowChecks.commands("$a = Cmd").isEmpty(), "no command in an assignment");
    }

    private static void checkText() {
        require(TextChecks.text("He nods. \"Yes,\" he says.\nOR\n\"No.\"", -1) == null, "closed quotes in each variant pass");
        bad(TextChecks.text("Sits on the pad  assigned.", -1), "Two spaces after \"pad\".", "double space names the word before");
        require(TextChecks.text("Ends here.  ", -1) == null, "trailing spaces are not a double space");
        bad(TextChecks.text("He says, \"Yes.", -1), "Odd number of quotes", "open quote");
        bad(TextChecks.text("\"Yes.\"\nOR\n\"No.", -1), "Variant 2: odd number", "open quote in a variant");
        require(TextChecks.text("Done.\n\"Typing now", 17) == null, "the quote being typed is not counted");
        bad(TextChecks.text("\"Open\nNext line", 15), "Odd number of quotes", "an open quote above the caret's line counts");
        bad(TextChecks.text("Short.\n" + "a".repeat(TextChecks.LONG + 1), -1), "Paragraph 2 has " + (TextChecks.LONG + 1) + " characters", "long paragraph");
        require(TextChecks.text("a".repeat(TextChecks.LONG), -1) == null, "a paragraph at the limit passes");
    }

    private static void checkHighlights() {
        String rule = "SetTextHighlightColors bad h\nSetTextHighlights \"$playerName\" credits\nAddText \"More.\"\nSetTextHighlights more";
        RowHighlights.Highlights text = RowHighlights.of(rule, null, null);
        require(text.locked() == null && text.words().equals(List.of("$playerName", "credits")) && text.colours().equals(List.of("bad", "h")), "rule text highlights read");
        RowHighlights.Highlights added = RowHighlights.of(rule, "AddText", "More.");
        require(added.locked() == null && added.words().equals(List.of("more")) && added.colours().isEmpty(), "AddText highlights read");
        same(RowHighlights.set(rule, null, null, text, List.of("$playerName", "Ludd"), Arrays.asList(null, "good")),
                "SetTextHighlightColors h good\nSetTextHighlights \"$playerName\" Ludd\nAddText \"More.\"\nSetTextHighlights more", "words keep their token, new ones are added");
        same(RowHighlights.set(rule, null, null, text, List.of(), List.of()), "AddText \"More.\"\nSetTextHighlights more", "no highlights drop both lines");
        same(RowHighlights.set(rule, null, null, text, List.of("credits"), Arrays.asList((String) null)),
                "SetTextHighlights credits\nAddText \"More.\"\nSetTextHighlights more", "default colours drop the colour line");
        same(RowHighlights.set(rule, "AddText", "More.", added, List.of("More"), List.of("story")),
                "SetTextHighlightColors bad h\nSetTextHighlights \"$playerName\" credits\nAddText \"More.\"\nSetTextHighlightColors story\nSetTextHighlights More", "colour line goes before the words");
        String plain = "AddText \"A b.\"\nFireAll X";
        same(RowHighlights.set(plain, "AddText", "A b.", RowHighlights.of(plain, "AddText", "A b."), List.of("b"), Arrays.asList((String) null)),
                "AddText \"A b.\"\nSetTextHighlights b\nFireAll X", "new lines go under their AddText");
        same(RowHighlights.set("FireAll X", null, null, RowHighlights.of("FireAll X", null, null), List.of("$heOrShe", "two words"), Arrays.asList(null, null)),
                "SetTextHighlights \"$heOrShe\" \"two words\"\nFireAll X", "rule text lines go on top, new $ words quoted");
        same(RowHighlights.set("", null, null, RowHighlights.of("", null, null), List.of("a"), List.of("good")), "SetTextHighlightColors good\nSetTextHighlights a", "empty script");
        same(RowHighlights.set("Highlight a", null, null, RowHighlights.of("Highlight a", null, null), List.of("b"), Arrays.asList((String) null)), "Highlight b", "Highlight keeps its name");
        require(RowHighlights.of("FireAll X\nSetTextHighlights a", null, null).words().isEmpty(), "lines after a paragraph command belong to it");
        require(RowHighlights.of("$global.x = 1\nunset $y\nSetTextHighlights a", null, null).words().equals(List.of("a")), "memory lines add no paragraph");
        require(RowHighlights.of("SetTextHighlights a\nSetTextHighlights b", null, null).locked() != null, "two highlight lines are locked");
        require(RowHighlights.of("SetTextHighlights a\nSetTextHighlightColors bad", null, null).locked() != null, "colour line after the words is locked");
        require(RowHighlights.of("AddText x", "AddText", "y").locked() != null, "missing AddText line is locked");
        try {
            RowHighlights.set(rule, null, null, added, List.of("a"), Arrays.asList((String) null));
            require(false, "changed highlights are refused");
        } catch (RowEdits.EditException expected) {
            require(true, "changed highlights are refused");
        }
        require(Arrays.equals(RowHighlights.place("Ludd and Luddic Ludd", List.of("Ludd", "Ludd")), new int[]{0, 16}), "place takes whole words in order");
        require(Arrays.equals(RowHighlights.place("Luddic only", List.of("Ludd")), new int[]{-1}), "part of a word is no match");
        require(Arrays.equals(RowHighlights.place("costs 1,000 credits.", List.of("1,000", "credits")), new int[]{6, 12}), "numbers and a full stop after");
        require(Arrays.equals(RowHighlights.place("x a, b", List.of("b", "a", "x")), new int[]{5, -1, -1}), "a word before the last match is lost, and all after it");
        require(Arrays.equals(RowHighlights.place("line\nnext", List.of("next")), new int[]{5}), "a line break ends a word");
    }

    private static void same(String actual, String expected, String message) {
        require(expected.equals(actual), message + " (" + actual.replace("\n", "|") + ")");
    }

    private static void bad(String problem, String start, String message) {
        require(problem != null && problem.startsWith(start), message + (problem == null ? "" : " (" + problem + ")"));
    }

    // the game loads its own files, so no row of them may have a problem
    private static void checkLoads(Path path, RulesCsv csv) {
        int id = csv.column("id");
        int conditions = csv.column("conditions");
        int script = csv.column("script");
        int options = csv.column("options");
        int rows = 0;
        for (RulesCsv.Row row : csv.rows()) {
            String rowId = row.value(id);
            if (row.comment() || rowId == null || rowId.trim().isEmpty()) continue;
            String problem = RowChecks.row(cell(row, conditions), cell(row, script), cell(row, options));
            if (problem != null) throw new IllegalStateException(path + " row " + rowId + ": " + problem);
            rows++;
        }
        require(rows > 0, path + " rows pass the loader checks");
    }

    private static String cell(RulesCsv.Row row, int column) {
        String value = column < 0 ? null : row.value(column);
        return value == null ? "" : value;
    }

    private static void checkRowsOfFile(Path path, byte[] original, RulesCsv csv) {
        Set<String> ids = new HashSet<>();
        List<RulesCsv.Row> rows = new ArrayList<>();
        for (RulesCsv.Row row : csv.rows()) {
            String id = row.value(0);
            if (row.comment() || id == null || id.isEmpty() || id.startsWith("#") || csv.row(id) != row) continue;
            rows.add(row);
            if (rows.size() % 7 == 0) ids.add(id);
        }
        long start = System.nanoTime();
        RulesCsv part = RulesCsv.rows(original, ids);
        long partMs = (System.nanoTime() - start) / 1_000_000;
        int same = 0;
        for (RulesCsv.Row row : rows) {
            String id = row.value(0);
            RulesCsv.Row found = part.row(id);
            if (!ids.contains(id)) continue;
            require(found != null && part.line(found) == csv.line(row), path + " row " + id + " line");
            for (int c = 0; c < row.cells().size(); c++) require(row.value(c).equals(found.value(c)), path + " row " + id + " cell " + c);
            same++;
        }
        require(same == ids.size(), path + " partial read finds every id");
        System.out.println(path + ": " + ids.size() + " of " + rows.size() + " rows read alone in " + partMs + " ms");
    }

    // edits spread over the file must leave every other row as it was; each write re-reads the whole file
    private static void checkFile(Path path) throws Exception {
        byte[] original = Files.readAllBytes(path);
        long start = System.nanoTime();
        RulesCsv csv = RulesCsv.parse(original);
        long parseMs = (System.nanoTime() - start) / 1_000_000;
        require(csv.write(Map.of()).length == original.length, path + " round trips");
        int notes = csv.column("notes");
        List<RulesCsv.Row> rows = csv.rows();
        int edited = 0;
        for (int i = 0; i < rows.size(); i += Math.max(1, rows.size() / 8)) {
            RulesCsv.Row row = rows.get(i);
            if (row.comment() || row.value(0) == null || csv.row(row.value(0)) != row) continue;
            csv.write(Map.of(row, Map.of(notes, RowEdits.addReview(row.value(notes), List.of("text"), ""))));
            edited++;
        }
        require(edited > 0, path + " has rows to edit");
        checkRowsOfFile(path, original, csv);
        checkRowsWith(path, original, csv);
        checkHeads(path, original);
        checkLoads(path, csv);
        checkCells(path, original, csv);
        checkHighlightsOf(path, csv);
        System.out.println(path + ": " + rows.size() + " rows, parsed in " + parseMs + " ms, " + edited + " edits verified");
    }

    // every highlight group the editor can edit writes back as it was when nothing changes
    private static void checkHighlightsOf(Path path, RulesCsv csv) {
        int script = csv.column("script");
        int groups = 0;
        for (RulesCsv.Row row : csv.rows()) {
            String cell = row.comment() ? null : row.value(script);
            if (cell == null || !RowEdits.hasHighlights(cell)) continue;
            List<String[]> owners = new ArrayList<>();
            owners.add(new String[]{null, null});
            for (RowEdits.ScriptLine line : RowEdits.script(cell)) {
                if ((line.command().equals("AddText") || line.command().equals("AddTextSmall")) && line.arg(0) != null) owners.add(new String[]{line.command(), line.arg(0)});
            }
            for (String[] owner : owners) {
                RowHighlights.Highlights highlights = RowHighlights.of(cell, owner[0], owner[1]);
                if (highlights.locked() != null || highlights.words().isEmpty()) continue;
                List<String> colours = new ArrayList<>();
                for (int i = 0; i < highlights.words().size(); i++) colours.add(i < highlights.colours().size() ? highlights.colours().get(i) : null);
                require(cell.equals(RowHighlights.set(cell, owner[0], owner[1], highlights, highlights.words(), colours)), path + " " + row.value(0) + " highlights write back unchanged");
                groups++;
            }
        }
        System.out.println(path + ": " + groups + " highlight groups write back unchanged");
    }

    // the read of single columns gives the cells of a full read, row by row
    private static void checkCells(Path path, byte[] original, RulesCsv csv) {
        String[] names = {"conditions", "script", "options", "nosuchcolumn"};
        long start = System.nanoTime();
        List<String[]> cells = RulesCsv.cells(original, names);
        long ms = (System.nanoTime() - start) / 1_000_000;
        int at = 0;
        for (RulesCsv.Row row : csv.rows()) {
            if (row.comment()) continue;
            require(at < cells.size(), path + " cells has row " + row.value(0));
            for (int i = 0; i < names.length; i++) {
                String expected = row.value(csv.column(names[i]));
                require(cells.get(at)[i].equals(expected == null ? "" : expected), path + " cells reads " + names[i] + " of " + row.value(0));
            }
            at++;
        }
        require(at == cells.size(), path + " cells has no extra rows");
        RuleFiles.Words words = RuleFiles.words(original);
        require(!words.commands().isEmpty() || !words.options().isEmpty(), path + " has commands or options");
        System.out.println(path + ": " + cells.size() + " rows by column in " + ms + " ms, " + words.commands().size() + " commands, " + words.options().size() + " options");
    }

    private static void checkWords() {
        byte[] file = bytes("\ufeff" + HEADER + "a1,T,\"$option == go\n!Cmd $x\nIsSeen score:5\",\"FireAll Menu\r\nAddText \"\"Hi, you\"\"\n$a = 1\",Text,\"go:Go \"\"now\"\"\n10:stay:Stay\n#x:y\",\n"
                + "#c1,T,Hidden,Hidden,,hidden:No,\n\r\nb1,T,,,\u201cq\u201d,\u2018go\u2019:Again\nc1,T");
        List<String[]> cells = RulesCsv.cells(file, "options", "script", "id", "missing");
        require(cells.size() == 3, "cells skip comment rows and empty lines");
        require(cells.get(0)[0].equals("go:Go \"now\"\n10:stay:Stay\n#x:y") && cells.get(0)[1].equals("FireAll Menu\nAddText \"Hi, you\"\n$a = 1"), "cells take quotes off and drop \\r");
        require(cells.get(0)[2].equals("a1") && cells.get(0)[3].isEmpty(), "cells in the order named, a missing column reads empty");
        require(cells.get(1)[0].equals("'go\u2019:Again") && cells.get(2)[0].isEmpty() && cells.get(2)[2].equals("c1"), "curly single reads as ', short last row");
        RuleFiles.Words words = RuleFiles.words(file);
        require(words.commands().equals(Set.of("Cmd", "IsSeen", "FireAll", "AddText")), "commands of conditions and script");
        require(words.options().keySet().equals(Set.of("go", "stay", "'go\u2019")) && words.options().get("go").equals("Go \"now\""), "options with their first label");

        require(place(RowWords.Cell.SCRIPT, "Fire|").equals("0 COMMAND") && place(RowWords.Cell.SCRIPT, "$a = 1\n  Add|Text x").equals("9 COMMAND"), "first word of a script line");
        require(place(RowWords.Cell.SCRIPT, "FireBest Open|").equals("9 TRIGGER") && place(RowWords.Cell.SCRIPT, "FireAll |").equals("8 TRIGGER"), "trigger behind FireBest and FireAll");
        require(place(RowWords.Cell.SCRIPT, "SetEnabled go|").equals("11 OPTION") && place(RowWords.Cell.SCRIPT, "$option = go|").equals("10 OPTION"), "option id in a script");
        require(place(RowWords.Cell.SCRIPT, "SetEnabled go fa|") == null && place(RowWords.Cell.SCRIPT, "AddText \"Fire|") == null, "no list for other values or inside a quote");
        require(place(RowWords.Cell.SCRIPT, "$a|") == null && place(RowWords.Cell.SCRIPT, "#Fire|") == null && place(RowWords.Cell.SCRIPT, "# Fire|") == null, "no list in a $name or a comment line");
        require(place(RowWords.Cell.CONDITIONS, "!Is|").equals("1 COMMAND") && place(RowWords.Cell.CONDITIONS, "! Is|").equals("2 COMMAND"), "command behind a !");
        require(place(RowWords.Cell.CONDITIONS, "$option == g|").equals("11 OPTION") && place(RowWords.Cell.CONDITIONS, "$option != |").equals("11 OPTION"), "option id in conditions");
        require(place(RowWords.Cell.CONDITIONS, "$x == g|") == null && place(RowWords.Cell.CONDITIONS, "FireBest O|") == null, "conditions take no trigger");
        require(place(RowWords.Cell.TRIGGER, "Open|").equals("0 TRIGGER") && place(RowWords.Cell.TRIGGER, "Open I|") == null, "trigger field");
    }

    // the caret stands at the |
    private static String place(RowWords.Cell cell, String text) {
        int caret = text.indexOf('|');
        RowWords.Place place = RowWords.at(cell, text.replace("|", ""), caret);
        return place == null ? null : place.from() + " " + place.kind();
    }

    // the read by needle finds every row a full read has for a trigger, and reads those rows the same
    private static void checkRowsWith(Path path, byte[] original, RulesCsv csv) {
        int trigger = csv.column("trigger");
        Set<String> triggers = new HashSet<>();
        for (int i = 0; i < csv.rows().size() && triggers.size() < 6; i += Math.max(1, csv.rows().size() / 40)) {
            RulesCsv.Row row = csv.rows().get(i);
            if (!row.comment() && row.value(trigger) != null && !row.value(trigger).trim().isEmpty()) triggers.add(row.value(trigger).trim());
        }
        require(!triggers.isEmpty(), path + " has triggers");
        for (String name : triggers) {
            long start = System.nanoTime();
            RulesCsv part = RulesCsv.rowsWith(original, List.of(name));
            long ms = (System.nanoTime() - start) / 1_000_000;
            List<List<String>> expected = new ArrayList<>();
            for (RulesCsv.Row row : csv.rows()) {
                if (!row.comment() && row.value(trigger) != null && row.value(trigger).trim().equals(name)) expected.add(values(row));
            }
            List<List<String>> found = new ArrayList<>();
            for (RulesCsv.Row row : part.rows()) {
                if (!row.comment() && row.value(trigger) != null && row.value(trigger).trim().equals(name)) found.add(values(row));
            }
            require(found.equals(expected), path + " rows on " + name + " by needle match the full read");
            System.out.println(path + ": " + expected.size() + " rows on " + name + " of " + part.rows().size() + " read, " + ms + " ms");
        }
    }

    // the two cell read gives id and trigger of every row a full read has, quoted cells aside
    private static void checkHeads(Path path, byte[] original) {
        RulesCsv csv = RulesCsv.parse(original);
        int id = csv.column("id");
        int trigger = csv.column("trigger");
        List<String> expected = new ArrayList<>();
        for (RulesCsv.Row row : csv.rows()) {
            String rowId = row.value(id);
            String rowTrigger = row.value(trigger);
            if (row.comment() || rowId == null || rowTrigger == null || rowId.trim().isEmpty() || rowTrigger.trim().isEmpty()) continue;
            if (plain(rowId) && plain(rowTrigger)) expected.add(rowId.trim() + " " + rowTrigger.trim());
        }
        long start = System.nanoTime();
        List<String[]> heads = RulesCsv.heads(original);
        long ms = (System.nanoTime() - start) / 1_000_000;
        List<String> found = new ArrayList<>();
        for (String[] head : heads) found.add(head[0] + " " + head[1]);
        require(found.equals(expected), path + " heads match the full read");
        System.out.println(path + ": " + found.size() + " heads, " + ms + " ms");
    }

    private static boolean plain(String cell) {
        return cell.chars().allMatch(c -> c > 0 && c < 128 && c != '"' && c != ',' && c != '\n');
    }

    private static List<String> values(RulesCsv.Row row) {
        List<String> values = new ArrayList<>();
        for (int i = 0; i < row.cells().size(); i++) values.add(row.value(i));
        return values;
    }

    private static void editFails(Runnable action, String message) {
        try {
            action.run();
        } catch (RowEdits.EditException expected) {
            checks++;
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String string(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
