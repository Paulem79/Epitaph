package net.paulem.epitaph.common.voice;

import net.paulem.epitaph.common.timeline.VoiceBurst;

import java.util.UUID;

/** No Simple Voice Chat types: safe to load */
public interface VoiceBridge {
    VoiceBridge NOOP = new VoiceBridge() {
        @Override
        public void play(UUID owner, Object entity, VoiceBurst burst) {
        }

        @Override
        public void stop(Object entity) {
        }
    };

    void play(UUID owner, Object entity, VoiceBurst burst);

    void stop(Object entity);
}
