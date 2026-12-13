package net.paulem.epitaph.common;

public final class EpitaphSettings {
    private EpitaphSettings() {
    }

    public static final int TICKS_PER_SECOND = 20;

    public static final int LOOP_TICKS = TICKS_PER_SECOND * 60;
    public static final long RESET_BUDGET_NANOS = 15_000_000L;
    /** 0 = keep all */
    public static final int MAX_ECHOES_PER_PLAYER = 0;

    public static final long VOICE_BURST_GAP_MS = 100;
    public static final long NANOS_PER_TICK = 50_000_000L;

    public static final boolean DEFAULT_STRAY_PICKUP = true;
    public static final double RECORDED_PICKUP_MARGIN = 1.5;

    /** Like dead mobs */
    public static final int DEATH_TICKS = 20;

    public static final String ECHO_NAME_FORMAT = "%s #%d";
}
