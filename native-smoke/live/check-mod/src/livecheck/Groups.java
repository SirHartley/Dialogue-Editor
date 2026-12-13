package livecheck;

import java.util.ArrayList;
import java.util.List;

public final class Groups {
    private Groups() {
    }

    // comma separated groups run one after the other in one game, far faster than one boot per group.
    // the runner script reads the case labels below to check group names before it starts the game
    public static List<Step> get(String group) {
        List<Step> all = new ArrayList<>();
        for (String one : group.split(",")) {
            switch (one) {
                case "editor":
                    all.addAll(EditorChecks.steps());
                    break;
                case "comm":
                    all.addAll(CommChecks.steps());
                    break;
                case "refuse":
                    all.addAll(RefuseChecks.steps());
                    break;
                case "forum":
                    all.addAll(ForumShots.steps());
                    break;
                case "tall":
                    all.addAll(TallChecks.steps());
                    break;
                case "width":
                    all.addAll(WidthChecks.steps());
                    break;
                case "perf":
                    all.addAll(PerfChecks.steps());
                    break;
                case "index":
                    all.addAll(IndexChecks.steps());
                    break;
                case "warning":
                    all.addAll(WarningChecks.steps());
                    break;
                case "locks":
                    all.addAll(LocksChecks.steps());
                    break;
                case "tokens":
                    all.addAll(TokenChecks.steps());
                    break;
                case "trace":
                    all.addAll(TraceChecks.steps());
                    break;
                case "memory":
                    all.addAll(MemoryChecks.steps());
                    break;
                case "find":
                    all.addAll(FindChecks.steps());
                    break;
                case "trigger":
                    all.addAll(TriggerChecks.steps());
                    break;
                case "reload":
                    all.addAll(ReloadChecks.steps());
                    break;
                case "variants":
                    all.addAll(VariantChecks.steps());
                    break;
                case "scroll":
                    all.addAll(ScrollChecks.steps());
                    break;
                case "advanced":
                    all.addAll(AdvancedChecks.steps());
                    break;
                case "words":
                    all.addAll(WordsChecks.steps());
                    break;
                case "journal":
                    all.addAll(JournalChecks.write());
                    break;
                case "restore":
                    all.addAll(JournalChecks.restore());
                    break;
                case "reloadfile":
                    all.addAll(JournalChecks.reloadFile());
                    break;
                case "highlights":
                    all.addAll(HighlightChecks.steps());
                    break;
                case "code":
                    all.addAll(CodeChecks.steps());
                    break;
                case "textchecks":
                    all.addAll(TextWarnChecks.steps());
                    break;
                case "advvanilla":
                    all.addAll(AdvancedVanillaChecks.steps());
                    break;
                case "vanillasave":
                    all.addAll(VanillaSaveChecks.steps());
                    break;
                case "fleets":
                    all.addAll(FleetsChecks.steps());
                    break;
                case "keys":
                    all.addAll(KeysChecks.steps());
                    break;
                case "live":
                    all.addAll(LiveChecks.steps());
                    break;
                default:
                    throw new IllegalArgumentException("Unknown group " + one);
            }
        }
        return all;
    }
}
