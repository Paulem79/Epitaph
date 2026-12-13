package net.paulem.epitaph.paper;

import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import net.paulem.epitaph.common.voice.EpitaphVoicechatPlugin;
import org.bukkit.plugin.Plugin;

/** Separate class: optional Simple Voice Chat API */
final class PaperVoicechatHook {
    private PaperVoicechatHook() {
    }

    static boolean register(Plugin plugin) {
        BukkitVoicechatService service = plugin.getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (service == null) {
            return false;
        }
        service.registerPlugin(new EpitaphVoicechatPlugin());
        return true;
    }
}
