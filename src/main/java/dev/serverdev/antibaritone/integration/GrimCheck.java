package dev.serverdev.antibaritone.integration;

/**
 * The single external AntiCheat check AntiBaritone owns. One flag is recorded per accepted alert; the
 * verbose payload names every contributing detection family, so AntiCheat history keeps the evidence
 * without multiplying alerts or violation levels by the number of families.
 */
public record GrimCheck(String id, String name, String configName, String description) {

    public static final GrimCheck INSTANCE = new GrimCheck(
            "antibaritone",
            "AntiBaritone",
            "AntiBaritone",
            "Baritone/pathfinding automation: block, placement, traverse, pitch, heading, rotation-noise "
                    + "or path-aim geometry");

}