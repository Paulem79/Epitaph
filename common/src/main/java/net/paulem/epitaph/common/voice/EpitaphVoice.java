package net.paulem.epitaph.common.voice;

import java.util.UUID;

public final class EpitaphVoice {
    private EpitaphVoice() {
    }

    /** Empty array = end of speech */
    public interface Sink {
        void accept(UUID player, byte[] opus, long nanoTime);
    }

    private static volatile Sink sink = (player, opus, nanoTime) -> {
    };
    private static volatile VoiceBridge bridge = VoiceBridge.NOOP;

    /** Avoids NoClassDefFoundError */
    public static boolean isVoicechatAvailable() {
        try {
            Class.forName("de.maxhenkel.voicechat.api.VoicechatPlugin");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    public static Sink sink() {
        return sink;
    }

    public static void setSink(Sink sink) {
        EpitaphVoice.sink = sink;
    }

    public static VoiceBridge bridge() {
        return bridge;
    }

    public static void setBridge(VoiceBridge bridge) {
        EpitaphVoice.bridge = bridge;
    }
}
