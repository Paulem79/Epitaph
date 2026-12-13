package net.paulem.epitaph.common.timeline;

import java.util.ArrayList;
import java.util.List;

/** 20 ms Opus frames */
public record VoiceBurst(int startTick, List<byte[]> frames) {
    public VoiceBurst(int startTick) {
        this(startTick, new ArrayList<>());
    }
}
