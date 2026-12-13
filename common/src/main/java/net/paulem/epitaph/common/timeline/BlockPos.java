package net.paulem.epitaph.common.timeline;

import java.util.List;

public record BlockPos(String world, int x, int y, int z) {
    public BlockPos offset(int dx, int dy, int dz) {
        return new BlockPos(world, x + dx, y + dy, z + dz);
    }

    /** Self + 6 neighbours */
    public List<BlockPos> around() {
        return List.of(this, offset(0, 1, 0), offset(0, -1, 0),
                offset(1, 0, 0), offset(-1, 0, 0), offset(0, 0, 1), offset(0, 0, -1));
    }
}
