package dialogueeditor.editor;

import dialogueeditor.rules.RowEdits;
import dialogueeditor.rules.RowWords;
import dialogueeditor.rules.RuleFiles;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

// the commands, triggers and option ids the fields of a row list besides $names; all of them come from the rules files, read on the first list
final class RuleWords {

    interface Finder {

        Place at(CharSequence text, int cursor);
    }

    record Place(int from, List<Tokens.Token> words) {

    }

    private final Supplier<List<RowEdits.OptionRow>> own;
    private List<Tokens.Token> commands;
    private List<Tokens.Token> triggers;
    private List<Tokens.Token> options;

    // own are the option lines of the row as the form holds them
    RuleWords(Supplier<List<RowEdits.OptionRow>> own) {
        this.own = own;
    }

    Finder in(RowWords.Cell cell) {
        return (text, cursor) -> {
            RowWords.Place place = RowWords.at(cell, text, cursor);
            if (place == null) return null;
            return new Place(place.from(), switch (place.kind()) {
                case COMMAND -> commands();
                case TRIGGER -> triggers();
                case OPTION -> options();
            });
        };
    }

    // every command a rules file of the game or an enabled mod runs; a command no file runs yet is not listed
    static Set<String> commandNames() {
        Set<String> names = new TreeSet<>();
        for (RuleFiles.Words file : RuleFiles.words()) names.addAll(file.commands());
        return names;
    }

    private List<Tokens.Token> commands() {
        if (commands != null) return commands;
        commands = new ArrayList<>();
        for (String name : commandNames()) commands.add(new Tokens.Token(name, "", "command", 0));
        return commands;
    }

    private List<Tokens.Token> triggers() {
        if (triggers != null) return triggers;
        triggers = new ArrayList<>();
        for (Map.Entry<String, Integer> trigger : RuleFiles.triggers().entrySet()) {
            triggers.add(new Tokens.Token(trigger.getKey(), trigger.getValue() + (trigger.getValue() == 1 ? " row" : " rows"), "trigger", 0));
        }
        return triggers;
    }

    // the options of the row first, then every option a row of a rules file adds, with its label
    private List<Tokens.Token> options() {
        if (options == null) {
            options = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (RuleFiles.Words file : RuleFiles.words()) {
                for (Map.Entry<String, String> option : file.options().entrySet()) {
                    if (seen.add(option.getKey())) options.add(new Tokens.Token(option.getKey(), option.getValue(), "option", 1));
                }
            }
        }
        List<Tokens.Token> all = new ArrayList<>();
        Set<String> mine = new HashSet<>();
        for (RowEdits.OptionRow option : own.get()) {
            if (!option.id().isEmpty() && mine.add(option.id())) all.add(new Tokens.Token(option.id(), option.text(), "this row", 0));
        }
        for (Tokens.Token option : options) {
            if (!mine.contains(option.name())) all.add(option);
        }
        return all;
    }
}
