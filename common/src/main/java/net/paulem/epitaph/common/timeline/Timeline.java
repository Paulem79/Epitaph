package net.paulem.epitaph.common.timeline;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Timeline {
    private final UUID owner;
    private final String ownerName;
    private final Object profile;
    private final int loop;
    private final int startTick;
    private final List<Frame> frames = new ArrayList<>();
    private final List<VoiceBurst> voice = new ArrayList<>();

    public Timeline(UUID owner, String ownerName, Object profile, int loop, int startTick) {
        this.owner = owner;
        this.ownerName = ownerName;
        this.profile = profile;
        this.loop = loop;
        this.startTick = startTick;
    }

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public Object profile() {
        return profile;
    }

    /** 1-based */
    public int loop() {
        return loop;
    }

    public int startTick() {
        return startTick;
    }

    public List<Frame> frames() {
        return frames;
    }

    public List<VoiceBurst> voice() {
        return voice;
    }

    public boolean hasPresentFrame() {
        return frames.stream().anyMatch(Frame::present);
    }
}
