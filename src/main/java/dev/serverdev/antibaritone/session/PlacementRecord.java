package dev.serverdev.antibaritone.session;

/**
 * One confirmed block placement, produced on the main thread from {@code BlockPlaceEvent} and
 * correlated with the last {@code USE_ITEM_ON} packet (which carries the crosshair hit vector).
 */
public record PlacementRecord(
        int againstX, int againstY, int againstZ,
        int placedX, int placedY, int placedZ,
        float cursorX, float cursorY, float cursorZ,
        boolean hasCursor,
        long rotationSeq, long positionSeq,
        long nano, int tick,
        boolean sneaking
) {
    public String placedKey() {
        return placedX + ":" + placedY + ":" + placedZ;
    }
}