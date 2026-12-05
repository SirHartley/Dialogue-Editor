package com.fs.starfarer.api.impl.campaign.rulecmd;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemKeys;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.util.Misc;

import java.util.List;
import java.util.Map;

// a mod's own command class for the Advanced view's unknown command check
public class DECheckCmd extends BaseCommandPlugin {

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (memoryMap != null && memoryMap.get(MemKeys.LOCAL) != null) memoryMap.get(MemKeys.LOCAL).set("$de_cmd_ran", true, 0f);
        return true;
    }
}
