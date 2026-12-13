package net.paulem.epitaph.common.timeline;

import java.util.List;

public sealed interface TimelineAction {
    record Swing(boolean offHand) implements TimelineAction {
    }

    record BlockBreak(BlockPos pos, Object before, Object tool, boolean drops) implements TimelineAction {
    }

    record BlockChange(BlockPos pos, Object before, Object after) implements TimelineAction {
    }

    record ItemDrop(Object stack, double x, double y, double z, double vx, double vy, double vz) implements TimelineAction {
    }

    record ItemPickup(Object stack, int count) implements TimelineAction {
    }

    record Hurt() implements TimelineAction {
    }

    record Death(List<Object> drops) implements TimelineAction {
    }

    record Chat(String message) implements TimelineAction {
    }

    /** Player = first argument */
    record Announcement(Object message) implements TimelineAction {
    }
}
