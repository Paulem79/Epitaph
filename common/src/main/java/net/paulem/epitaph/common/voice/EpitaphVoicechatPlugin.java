package net.paulem.epitaph.common.voice;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent;

/** Load only with Simple Voice Chat */
public class EpitaphVoicechatPlugin implements VoicechatPlugin {
    public static final String PLUGIN_ID = "epitaph";
    private static final System.Logger LOGGER = System.getLogger("epitaph-voice");

    @Override
    public String getPluginId() {
        return PLUGIN_ID;
    }

    @Override
    public void initialize(VoicechatApi api) {
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, this::onServerStarted);
        registration.registerEvent(VoicechatServerStoppedEvent.class, event -> {
            EpitaphVoice.setBridge(VoiceBridge.NOOP);
            EpitaphVoice.setSink((player, opus, nanoTime) -> {
            });
        });
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
    }

    private void onServerStarted(VoicechatServerStartedEvent event) {
        EpitaphVoice.setBridge(new VoicechatBridge(event.getVoicechat()));
    }

    private int microphonePackets;

    private void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (microphonePackets++ % 100 == 0) {
            LOGGER.log(System.Logger.Level.INFO, "Microphone packet #{0} (sender known: {1})", microphonePackets, sender != null);
        }
        if (sender == null) {
            return;
        }
        byte[] opus = event.getPacket().getOpusEncodedData();
        EpitaphVoice.sink().accept(sender.getPlayer().getUuid(), opus == null ? new byte[0] : opus, System.nanoTime());
    }
}
