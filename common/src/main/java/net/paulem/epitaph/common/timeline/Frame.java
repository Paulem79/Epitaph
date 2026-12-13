package net.paulem.epitaph.common.timeline;

import java.util.List;

public record Frame(
        boolean present,
        String world,
        double x, double y, double z,
        float yaw, float pitch, float headYaw,
        EchoPose pose,
        Equipment equipment,
        List<TimelineAction> actions
) {
}
