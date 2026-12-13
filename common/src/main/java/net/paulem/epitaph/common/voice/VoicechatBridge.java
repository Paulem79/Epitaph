package net.paulem.epitaph.common.voice;

import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.audiochannel.AudioPlayer;
import de.maxhenkel.voicechat.api.audiochannel.EntityAudioChannel;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import net.paulem.epitaph.common.timeline.VoiceBurst;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

final class VoicechatBridge implements VoiceBridge {
    private static final System.Logger LOGGER = System.getLogger("epitaph-voice");

    private final VoicechatServerApi api;
    private final Map<Object, List<AudioPlayer>> playing = new ConcurrentHashMap<>();

    VoicechatBridge(VoicechatServerApi api) {
        this.api = api;
    }

    @Override
    public void play(UUID owner, Object entity, VoiceBurst burst) {
        EntityAudioChannel channel = api.createEntityAudioChannel(UUID.randomUUID(), api.fromEntity(entity));
        if (channel == null) {
            LOGGER.log(System.Logger.Level.WARNING, "Could not create an audio channel for the echo of {0}", owner);
            return;
        }
        LOGGER.log(System.Logger.Level.INFO, "Playing {0} voice frame(s) from the echo of {1}", burst.frames().size(), owner);

        OpusDecoder decoder = api.createDecoder();
        Iterator<byte[]> frames = burst.frames().iterator();
        Supplier<short[]> source = () -> {
            if (!frames.hasNext()) {
                decoder.close();
                return null;
            }
            return decoder.decode(frames.next());
        };

        AudioPlayer player = api.createAudioPlayer(channel, api.createEncoder(), source);
        playing.computeIfAbsent(entity, k -> new ArrayList<>()).add(player);
        player.startPlaying();
    }

    @Override
    public void stop(Object entity) {
        List<AudioPlayer> players = playing.remove(entity);
        if (players != null) {
            players.forEach(AudioPlayer::stopPlaying);
        }
    }
}
