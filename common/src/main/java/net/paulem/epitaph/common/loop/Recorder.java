package net.paulem.epitaph.common.loop;

import net.paulem.epitaph.common.EpitaphSettings;
import net.paulem.epitaph.common.timeline.BlockPos;
import net.paulem.epitaph.common.timeline.Equipment;
import net.paulem.epitaph.common.timeline.Frame;
import net.paulem.epitaph.common.timeline.Timeline;
import net.paulem.epitaph.common.timeline.TimelineAction;
import net.paulem.epitaph.common.voice.VoiceSegmenter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Tick thread only, except voice() */
public final class Recorder<P, E> {
    private final LoopContext<P, E> context;
    private final DirtyBlocks dirty;

    private final Map<UUID, Active> active = new HashMap<>();
    private final Queue<VoicePacket> voicePackets = new ConcurrentLinkedQueue<>();

    private int loop = 1;
    private long loopStartNanos;

    public Recorder(LoopContext<P, E> context, DirtyBlocks dirty) {
        this.context = context;
        this.dirty = dirty;
    }

    public void startLoop(int loop, long startNanos) {
        this.loop = loop;
        this.loopStartNanos = startNanos;
    }

    public void action(UUID player, TimelineAction action) {
        Active recording = active.get(player);
        if (recording != null) {
            recording.pending.add(action);
        }
    }

    public void blockBreak(UUID player, BlockPos pos, Object before, Object tool, boolean drops) {
        dirty.record(pos, before);
        action(player, new TimelineAction.BlockBreak(pos, before, tool, drops));
    }

    /** Recorded if changed by tick end */
    public void watch(UUID player, List<BlockPos> positions) {
        Active recording = active.get(player);
        if (recording == null) {
            return;
        }
        for (BlockPos pos : positions) {
            recording.watched.putIfAbsent(pos, context.snapshotBlock(pos));
        }
    }

    /** Thread-safe (voice chat threads) */
    public void voice(UUID player, byte[] opus, long nanoTime) {
        voicePackets.add(new VoicePacket(player, opus, nanoTime));
    }

    public void tick(int loopTick) {
        for (P player : context.players()) {
            UUID id = context.uuid(player);

            Active recording = active.computeIfAbsent(id, k -> new Active(
                    new Timeline(id, context.name(player), context.profile(player), loop, loopTick)));
            Frame frame = context.capture(player, recording.lastEquipment);
            if (frame.equipment() != null) {
                recording.lastEquipment = frame.equipment();
            }
            frame.actions().addAll(recording.pending);
            recording.pending.clear();
            recording.timeline.frames().add(frame);

            resolveWatched(recording, frame);
        }

        drainVoice(loopTick);
    }

    public List<Timeline> collectLeft() {
        Set<UUID> online = new HashSet<>();
        for (P player : context.players()) {
            online.add(context.uuid(player));
        }
        List<Timeline> left = new ArrayList<>();
        active.entrySet().removeIf(entry -> {
            if (online.contains(entry.getKey())) {
                return false;
            }
            left.add(entry.getValue().timeline);
            return true;
        });
        return left;
    }

    public List<Timeline> finish() {
        List<Timeline> result = new ArrayList<>();
        for (Active recording : active.values()) {
            result.add(recording.timeline);
        }
        active.clear();
        voicePackets.clear();
        return result;
    }

    private void resolveWatched(Active recording, Frame frame) {
        if (recording.watched.isEmpty()) {
            return;
        }
        recording.watched.forEach((pos, before) -> {
            if (!context.sameState(pos, before)) {
                dirty.record(pos, before);
                frame.actions().add(new TimelineAction.BlockChange(pos, before, context.snapshotBlock(pos)));
            }
        });
        recording.watched.clear();
    }

    private void drainVoice(int loopTick) {
        VoicePacket packet;
        while ((packet = voicePackets.poll()) != null) {
            Active recording = active.get(packet.player);
            if (recording == null) {
                continue;
            }
            int tick = (int) Math.max(0, (packet.nanoTime - loopStartNanos) / EpitaphSettings.NANOS_PER_TICK);
            recording.segmenter.feed(packet.opus, packet.nanoTime, Math.min(tick, loopTick));
        }
    }

    private record VoicePacket(UUID player, byte[] opus, long nanoTime) {
    }

    private static final class Active {
        private final Timeline timeline;
        private final List<TimelineAction> pending = new ArrayList<>();
        private final Map<BlockPos, Object> watched = new HashMap<>();
        private final VoiceSegmenter segmenter;
        private Equipment lastEquipment;

        private Active(Timeline timeline) {
            this.timeline = timeline;
            this.segmenter = new VoiceSegmenter(timeline.voice(), EpitaphSettings.VOICE_BURST_GAP_MS * 1_000_000L);
        }
    }
}
