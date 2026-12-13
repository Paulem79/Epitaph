package net.paulem.epitaph.common.loop;

import net.paulem.epitaph.common.timeline.BlockPos;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

public final class DirtyBlocks {
    private final Map<BlockPos, Object> original = new LinkedHashMap<>();

    /** First state only */
    public void record(BlockPos pos, Object snapshot) {
        original.putIfAbsent(pos, snapshot);
    }

    public boolean isEmpty() {
        return original.isEmpty();
    }

    public int size() {
        return original.size();
    }

    /** True when done */
    public boolean restore(BiConsumer<BlockPos, Object> restorer, long deadlineNanos) {
        Iterator<Map.Entry<BlockPos, Object>> iterator = original.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockPos, Object> entry = iterator.next();
            restorer.accept(entry.getKey(), entry.getValue());
            iterator.remove();

            if (System.nanoTime() >= deadlineNanos) {
                break;
            }
        }
        return original.isEmpty();
    }
}
