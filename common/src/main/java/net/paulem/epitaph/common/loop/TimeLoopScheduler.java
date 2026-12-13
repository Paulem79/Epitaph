package net.paulem.epitaph.common.loop;

import net.paulem.epitaph.common.EpitaphConfig;
import net.paulem.epitaph.common.EpitaphSettings;
import net.paulem.epitaph.common.timeline.Timeline;
import net.paulem.epitaph.common.wrapper.LoggerWrapper;

import java.util.ArrayList;
import java.util.List;

public final class TimeLoopScheduler<P, E> implements Runnable {
    private enum Phase {
        STOPPED, RECORDING, RESETTING
    }

    private static final int COUNTDOWN_SECONDS = 5;

    private final LoopContext<P, E> context;
    private final LoggerWrapper logger;
    private final EpitaphConfig config;
    private final DirtyBlocks dirty = new DirtyBlocks();
    private final Recorder<P, E> recorder;
    private final EchoStore store;

    private final List<Timeline> completed = new ArrayList<>();
    private final List<EchoPlayback<P, E>> playbacks = new ArrayList<>();
    private final List<Timeline> finishedThisLoop = new ArrayList<>();

    private Phase phase = Phase.STOPPED;
    private int loop = 1;
    private int loopTick;
    private boolean stoppedByCommand;
    private long lastErrorLog;

    public TimeLoopScheduler(LoopContext<P, E> context, LoggerWrapper logger) {
        this(context, logger, new EpitaphConfig(null, logger), null);
    }

    public TimeLoopScheduler(LoopContext<P, E> context, LoggerWrapper logger, EpitaphConfig config, EchoStore store) {
        this.context = context;
        this.logger = logger;
        this.config = config;
        this.recorder = new Recorder<>(context, dirty);
        this.store = store;

        if (store != null) {
            completed.addAll(store.load(context));
            loop = store.loadLoop();
            if (!completed.isEmpty()) {
                logger.info("Loaded " + completed.size() + " echo(es), the time loop resumes at loop " + loop);
            }
        }
    }

    public Recorder<P, E> recorder() {
        return recorder;
    }

    public EpitaphConfig config() {
        return config;
    }

    public boolean isRunning() {
        return phase != Phase.STOPPED;
    }

    public void start() {
        stoppedByCommand = false;
        if (isRunning()) {
            return;
        }
        beginLoop();
    }

    public void stop() {
        stoppedByCommand = true;
        if (!isRunning()) {
            return;
        }
        playbacks.forEach(EchoPlayback::despawn);
        playbacks.clear();
        recorder.finish();
        dirty.restore(context::restoreBlock, Long.MAX_VALUE);
        phase = Phase.STOPPED;
    }

    /** stop() + keep this loop, save */
    public void shutdown() {
        if (isRunning()) {
            playbacks.forEach(EchoPlayback::despawn);
            playbacks.clear();
            finishedThisLoop.addAll(recorder.finish());
            dirty.restore(context::restoreBlock, Long.MAX_VALUE);
            boolean recorded = completeFinished();
            phase = Phase.STOPPED;
            if (recorded) {
                loop++;
            }
        }
        if (store != null) {
            store.saveLoop(loop);
        }
    }

    public void clear() {
        boolean wasRunning = isRunning();
        boolean wasStoppedByCommand = stoppedByCommand;
        stop();
        completed.clear();
        finishedThisLoop.clear();
        loop = 1;
        if (store != null) {
            store.clear();
        }
        if (wasRunning) {
            start();
        } else {
            stoppedByCommand = wasStoppedByCommand;
        }
    }

    public String status() {
        if (!isRunning()) {
            return "stopped, " + completed.size() + " iteration(s) kept";
        }
        return "iteration " + loop + ", " + (EpitaphSettings.LOOP_TICKS - loopTick) / EpitaphSettings.TICKS_PER_SECOND
                + " s left, " + playbacks.size() + " iteration(s)";
    }

    @Override
    public void run() {
        tick();
    }

    public void tick() {
        try {
            switch (phase) {
                case RECORDING -> tickRecording();
                case RESETTING -> tickResetting();
                case STOPPED -> {
                    // Auto start, unless stopped by op
                    if (!stoppedByCommand && !context.players().isEmpty()) {
                        logger.info("A player is here, the time loop starts");
                        start();
                    }
                }
            }
        } catch (RuntimeException e) {
            // One bad echo must not crash the server
            long now = System.currentTimeMillis();
            if (now - lastErrorLog > 5000) {
                lastErrorLog = now;
                logger.error("Time loop error in phase " + phase + ": " + e);
                e.printStackTrace();
            }
        }
    }

    private void tickRecording() {
        for (EchoPlayback<P, E> playback : playbacks) {
            try {
                playback.tick(loopTick);
            } catch (RuntimeException e) {
                logger.error("Echo of " + playback.timeline().ownerName() + " failed at tick " + loopTick + ": " + e);
                e.printStackTrace();
            }
        }

        recorder.tick(loopTick);
        finishedThisLoop.addAll(recorder.collectLeft());

        if (loopTick % EpitaphSettings.TICKS_PER_SECOND == 0) {
            int secondsLeft = (EpitaphSettings.LOOP_TICKS - loopTick) / EpitaphSettings.TICKS_PER_SECOND;
            context.actionBar(secondsLeft, loop, completed.size());
            if (secondsLeft <= COUNTDOWN_SECONDS) {
                context.countdown(secondsLeft);
            }
        }

        if (++loopTick >= EpitaphSettings.LOOP_TICKS) {
            endLoop();
        }
    }

    private void endLoop() {
        playbacks.forEach(EchoPlayback::despawn);
        playbacks.clear();

        finishedThisLoop.addAll(recorder.finish());
        int bursts = finishedThisLoop.stream().mapToInt(t -> t.voice().size()).sum();
        logger.info("Loop " + loop + " is over, restoring " + dirty.size() + " block(s), recorded " + bursts + " voice burst(s)");
        phase = Phase.RESETTING;
    }

    private void tickResetting() {
        long deadline = System.nanoTime() + EpitaphSettings.RESET_BUDGET_NANOS;
        if (!dirty.restore(context::restoreBlock, deadline)) {
            return;
        }

        completeFinished();
        loop++;
        if (store != null) {
            store.saveLoop(loop);
        }
        beginLoop();
    }

    private boolean completeFinished() {
        boolean any = false;
        for (Timeline timeline : finishedThisLoop) {
            if (timeline.hasPresentFrame()) {
                completed.add(timeline);
                if (store != null) {
                    store.save(timeline, context);
                }
                any = true;
            }
        }
        finishedThisLoop.clear();
        trimEchoes();
        return any;
    }

    private void beginLoop() {
        loopTick = 0;
        recorder.startLoop(loop, System.nanoTime());

        playbacks.clear();
        for (Timeline timeline : completed) {
            playbacks.add(new EchoPlayback<>(context, dirty, timeline, config));
        }

        phase = Phase.RECORDING;
        logger.info("Loop " + loop + " starts with " + playbacks.size() + " echo(es)");
        context.announceLoop(loop);
    }

    private void trimEchoes() {
        int max = EpitaphSettings.MAX_ECHOES_PER_PLAYER;
        if (max <= 0) {
            return;
        }
        for (var iterator = completed.iterator(); iterator.hasNext(); ) {
            Timeline timeline = iterator.next();
            long count = completed.stream().filter(t -> t.owner().equals(timeline.owner())).count();
            if (count > max) {
                iterator.remove();
                if (store != null) {
                    store.delete(timeline);
                }
            }
        }
    }
}
