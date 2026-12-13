package net.paulem.epitaph.paper;

import net.paulem.epitaph.common.EpitaphCommand;
import net.paulem.epitaph.common.Epitaph;
import net.paulem.epitaph.common.EpitaphConfig;
import net.paulem.epitaph.common.loop.EchoStore;
import net.paulem.epitaph.common.loop.TimeLoopScheduler;
import net.paulem.epitaph.common.voice.EpitaphVoice;
import net.paulem.epitaph.common.wrapper.LoggerWrapper;
import net.paulem.epitaph.paper.logger.PaperLoggerWrapper;
import net.paulem.epitaph.paper.loop.PaperLoopContext;
import net.paulem.epitaph.paper.loop.PaperRecorderListener;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public class PaperEpitaph extends JavaPlugin implements Epitaph<PaperEpitaph> {
    private static PaperEpitaph instance;
    private LoggerWrapper logger;
    private TimeLoopScheduler<Player, Mannequin> scheduler;

    @Override
    public void onEnable() {
        instance = this;
        logger = new PaperLoggerWrapper(getLogger());

        EpitaphConfig config = new EpitaphConfig(getDataFolder().toPath().resolve("config.properties"), logger);
        
        EchoStore store = new EchoStore(Bukkit.getWorlds().getFirst().getWorldFolder().toPath().resolve("epitaph"), logger);
        scheduler = new TimeLoopScheduler<>(new PaperLoopContext(), logger, config, store);
        Bukkit.getScheduler().runTaskTimer(this, scheduler, 0L, 1L);
        Bukkit.getPluginManager().registerEvents(new PaperRecorderListener(this, scheduler.recorder()), this);

        EpitaphVoice.setSink(scheduler.recorder()::voice);
        if (EpitaphVoice.isVoicechatAvailable() && PaperVoicechatHook.register(this)) {
            logger().info("Simple Voice Chat found, voices will be replayed");
        } else {
            logger().info("Simple Voice Chat not found, echoes will stay silent");
        }

        logger().info("Epitaph enabled!");
    }

    @Override
    public void onDisable() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
        logger().info("Epitaph disabled!");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String language = sender instanceof Player player ? player.locale().toString() : null;
        String answer = EpitaphCommand.run(scheduler, language,
                args.length == 0 ? "status" : args[0], args.length < 2 ? null : args[1]);
        if (answer == null) {
            return false;
        }
        sender.sendMessage(answer);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return EpitaphCommand.SUBCOMMANDS;
        }
        return args.length == 2 && args[0].equalsIgnoreCase("pickup") ? EpitaphCommand.SWITCHES : List.of();
    }

    @Override
    public PaperEpitaph get() {
        return instance;
    }

    @Override
    public LoggerWrapper logger() {
        return logger;
    }

    public static PaperEpitaph getInstance() {
        return instance;
    }
}
