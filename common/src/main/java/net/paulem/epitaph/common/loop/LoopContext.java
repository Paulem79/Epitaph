package net.paulem.epitaph.common.loop;

import net.paulem.epitaph.common.timeline.BlockPos;
import net.paulem.epitaph.common.timeline.Equipment;
import net.paulem.epitaph.common.timeline.Frame;
import net.paulem.epitaph.common.timeline.Timeline;
import net.paulem.epitaph.common.timeline.TimelineAction;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface LoopContext<P, E> {
    Collection<P> players();

    UUID uuid(P player);

    String name(P player);

    Object profile(P player);

    Frame capture(P player, Equipment lastEquipment);

    boolean isLoaded(Frame frame);

    E spawnEcho(Timeline timeline, Frame frame);

    boolean isAlive(E echo);

    void applyFrame(E echo, Frame frame);

    /** Null echo: chat, announcements. Returns drops */
    List<Object> perform(E echo, Timeline timeline, TimelineAction action);

    void die(E echo);

    void vanish(E echo);

    void despawn(E echo);

    Object entityOf(E echo);

    List<Object> itemsInReach(E echo, double margin);

    boolean isGone(Object item);

    boolean sameItem(Object item, Object stack);

    int count(Object item);

    boolean canPickUp(Object item);

    void take(E echo, Object item, int amount);

    Object snapshotBlock(BlockPos pos);

    boolean sameState(BlockPos pos, Object snapshot);

    void restoreBlock(BlockPos pos, Object snapshot);

    String encodeItem(Object stack);

    Object decodeItem(String encoded);

    String encodeBlock(Object snapshot);

    Object decodeBlock(BlockPos pos, String encoded);

    String encodeText(Object message);

    Object decodeText(String encoded);

    String encodeProfile(Object profile);

    Object decodeProfile(String encoded);

    void announceLoop(int loop);

    void actionBar(int secondsLeft, int loop, int echoes);

    void countdown(int secondsLeft);
}
