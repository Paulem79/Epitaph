package net.paulem.epitaph.common.loop;

import net.paulem.epitaph.common.EpitaphConfig;
import net.paulem.epitaph.common.EpitaphSettings;
import net.paulem.epitaph.common.timeline.BlockPos;
import net.paulem.epitaph.common.timeline.Frame;
import net.paulem.epitaph.common.timeline.Timeline;
import net.paulem.epitaph.common.timeline.TimelineAction;
import net.paulem.epitaph.common.timeline.VoiceBurst;
import net.paulem.epitaph.common.voice.EpitaphVoice;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EchoPlayback<P, E> {
    private final LoopContext<P, E> context;
    private final DirtyBlocks dirty;
    private final Timeline timeline;
    private final EpitaphConfig config;
    /** Own drops */
    private final Set<Object> ownDrops = new LinkedHashSet<>();
    /** Dead echo -> ticks since death */
    private final Map<E, Integer> corpses = new LinkedHashMap<>();
    private E echo;

    public EchoPlayback(LoopContext<P, E> context, DirtyBlocks dirty, Timeline timeline, EpitaphConfig config) {
        this.context = context;
        this.dirty = dirty;
        this.timeline = timeline;
        this.config = config;
    }

    public Timeline timeline() {
        return timeline;
    }

    public void tick(int loopTick) {
        tickCorpses();

        int index = loopTick - timeline.startTick();
        if (index < 0) {
            return;
        }
        if (index >= timeline.frames().size()) {
            despawnEcho();
            return;
        }

        Frame frame = timeline.frames().get(index);
        // Death tick still plays
        if (!frame.present() && !dies(frame)) {
            despawnEcho();
            return;
        }

        // Unloaded with chunk, respawns later
        if (echo != null && !context.isAlive(echo)) {
            despawnEcho();
        }
        if (!context.isLoaded(frame)) {
            // Chat always shows
            despawnEcho();
            performSeenByEveryone(frame.actions());
            return;
        }

        if (echo == null) {
            echo = context.spawnEcho(timeline, frame);
        }
        context.applyFrame(echo, frame);

        List<TimelineAction> actions = frame.actions();
        for (int i = 0; i < actions.size(); i++) {
            perform(actions.get(i));
            if (echo == null) {
                performSeenByEveryone(actions.subList(i + 1, actions.size()));
                return;
            }
        }
        if (config.strayPickup()) {
            pickUpStrays();
        }

        for (VoiceBurst burst : timeline.voice()) {
            if (burst.startTick() == loopTick) {
                EpitaphVoice.bridge().play(timeline.owner(), context.entityOf(echo), burst);
            }
        }
    }

    private void performSeenByEveryone(List<TimelineAction> actions) {
        for (TimelineAction action : actions) {
            if (action instanceof TimelineAction.Chat || action instanceof TimelineAction.Announcement) {
                context.perform(null, timeline, action);
            }
        }
    }

    private static boolean dies(Frame frame) {
        for (TimelineAction action : frame.actions()) {
            if (action instanceof TimelineAction.Death) {
                return true;
            }
        }
        return false;
    }

    public void despawn() {
        despawnEcho();
        corpses.keySet().forEach(context::despawn);
        corpses.clear();
    }

    private void despawnEcho() {
        if (echo == null) {
            return;
        }
        EpitaphVoice.bridge().stop(context.entityOf(echo));
        context.despawn(echo);
        echo = null;
    }

    private void die() {
        EpitaphVoice.bridge().stop(context.entityOf(echo));
        context.die(echo);
        corpses.put(echo, 0);
        echo = null;
    }

    private void tickCorpses() {
        corpses.entrySet().removeIf(corpse -> {
            int age = corpse.getValue() + 1;
            if (age < EpitaphSettings.DEATH_TICKS) {
                corpse.setValue(age);
                return false;
            }
            context.vanish(corpse.getKey());
            return true;
        });
    }

    private void perform(TimelineAction action) {
        switch (action) {
            case TimelineAction.BlockBreak breakAction -> {
                if (!context.sameState(breakAction.pos(), breakAction.before())) {
                    return;
                }
                track(breakAction.pos());
            }
            case TimelineAction.BlockChange change -> {
                if (!context.sameState(change.pos(), change.before())) {
                    return;
                }
                track(change.pos());
            }
            case TimelineAction.ItemPickup pickup -> {
                pickUp(pickup);
                return;
            }
            default -> {
            }
        }
        ownDrops.addAll(context.perform(echo, timeline, action));
        if (action instanceof TimelineAction.Death) {
            die();
        }
    }

    private void pickUp(TimelineAction.ItemPickup pickup) {
        ownDrops.removeIf(context::isGone);

        int left = pickup.count();
        for (Object item : ownDrops) {
            if (left <= 0) {
                return;
            }
            if (context.sameItem(item, pickup.stack())) {
                left -= take(item, left);
            }
        }
        for (Object item : context.itemsInReach(echo, EpitaphSettings.RECORDED_PICKUP_MARGIN)) {
            if (left <= 0) {
                return;
            }
            if (!context.isGone(item) && context.sameItem(item, pickup.stack())) {
                left -= take(item, left);
            }
        }
    }

    private void pickUpStrays() {
        for (Object item : context.itemsInReach(echo, 0)) {
            if (!ownDrops.contains(item) && !context.isGone(item) && context.canPickUp(item)) {
                take(item, context.count(item));
            }
        }
    }

    private int take(Object item, int max) {
        int amount = Math.min(max, context.count(item));
        if (amount > 0) {
            context.take(echo, item, amount);
        }
        return amount;
    }

    private void track(BlockPos pos) {
        dirty.record(pos, context.snapshotBlock(pos));
    }
}
