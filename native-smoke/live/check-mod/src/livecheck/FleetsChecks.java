package livecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Factions;

import java.util.ArrayList;
import java.util.List;

// campaign time with many extra fleets and no dialog, so the profile shows what the memory hooks cost outside dialogs
public final class FleetsChecks {

    private static final int FLEETS = 150;
    private static final float DAYS = 20f;

    private static final List<CampaignFleetAPI> spawned = new ArrayList<>();
    private static long start;

    private FleetsChecks() {
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            CampaignFleetAPI player = Global.getSector().getPlayerFleet();
            LocationAPI where = player.getContainingLocation();
            String[] factions = {Factions.INDEPENDENT, Factions.PIRATES, Factions.HEGEMONY, Factions.TRITACHYON};
            for (int i = 0; i < FLEETS; i++) {
                CampaignFleetAPI fleet = Global.getFactory().createEmptyFleet(factions[i % factions.length], "Load fleet " + i, true);
                for (int s = 0; s < 3; s++) fleet.getFleetData().addFleetMember(Global.getFactory().createFleetMember(FleetMemberType.SHIP, "lasher_CS"));
                float angle = (float) (i * 2 * Math.PI / FLEETS);
                where.spawnFleet(player, (float) Math.cos(angle) * 3000f, (float) Math.sin(angle) * 3000f, fleet);
                fleet.addAssignment(FleetAssignment.PATROL_SYSTEM, player, 1000f);
                spawned.add(fleet);
            }
            c.note("spawned " + FLEETS + " fleets in " + where.getName() + ", " + where.getFleets().size() + " fleets there now");
            start = System.nanoTime();
            c.days(DAYS);
        });
        steps.add(c -> {
            double seconds = (System.nanoTime() - start) / 1e9;
            c.note(DAYS + " days with the extra fleets took " + String.format("%.1f", seconds) + " s, " + String.format("%.2f", DAYS / seconds) + " days per second");
            int alive = 0;
            for (CampaignFleetAPI fleet : spawned) {
                if (fleet.isAlive()) alive++;
                fleet.despawn();
            }
            c.expect(alive > 0, "the extra fleets ran through the days (" + alive + " alive)");
            spawned.clear();
        });
        return steps;
    }
}
