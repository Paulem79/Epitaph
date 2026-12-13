package net.paulem.epitaph.common;

import net.paulem.epitaph.common.timeline.Timeline;

public final class Texts {
    private Texts() {
    }

    public static String echoName(Timeline timeline) {
        return String.format(EpitaphSettings.ECHO_NAME_FORMAT, timeline.ownerName(), timeline.loop());
    }

    public static String chatLine(Timeline timeline, String message) {
        return "<" + echoName(timeline) + "> " + message;
    }

    /** m:ss */
    public static String clock(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
