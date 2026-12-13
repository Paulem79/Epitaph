package net.paulem.epitaph.common.voice;

import net.paulem.epitaph.common.timeline.VoiceBurst;

import java.util.List;

public final class VoiceSegmenter {
    private final List<VoiceBurst> bursts;
    private final long gapNanos;
    private VoiceBurst current;
    private long lastNanos;

    public VoiceSegmenter(List<VoiceBurst> bursts, long gapNanos) {
        this.bursts = bursts;
        this.gapNanos = gapNanos;
    }

    public void feed(byte[] opus, long nanoTime, int startTick) {
        if (opus == null || opus.length == 0) {
            current = null;
            return;
        }
        if (current == null || nanoTime - lastNanos > gapNanos) {
            current = new VoiceBurst(startTick);
            bursts.add(current);
        }
        current.frames().add(opus);
        lastNanos = nanoTime;
    }
}
