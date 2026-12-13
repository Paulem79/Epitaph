package net.paulem.epitaph.common;

import net.paulem.epitaph.common.loop.TimeLoopScheduler;

import java.util.List;
import java.util.Locale;

public final class EpitaphCommand {
    public static final String NAME = "epitaph";
    public static final List<String> SUBCOMMANDS = List.of("start", "stop", "clear", "reset", "status", "pickup");
    public static final List<String> SWITCHES = List.of("on", "off");

    private EpitaphCommand() {
    }

    /** Returns the answer, or null on bad usage */
    public static String run(TimeLoopScheduler<?, ?> scheduler, String locale, String sub, String value) {
        return switch (sub.toLowerCase(Locale.ROOT)) {
            case "start" -> {
                scheduler.start();
                yield Messages.get(locale, "command.started");
            }
            case "stop" -> {
                scheduler.stop();
                yield Messages.get(locale, "command.stopped");
            }
            case "clear", "reset" -> {
                scheduler.clear();
                yield Messages.get(locale, "command.cleared");
            }
            case "status" -> Messages.get(locale, "command.status", scheduler.status());
            case "pickup" -> pickup(scheduler.config(), locale, value);
            default -> null;
        };
    }

    private static String pickup(EpitaphConfig config, String locale, String value) {
        if (value == null) {
            return Messages.get(locale, "command.pickup.state",
                    Messages.get(locale, config.strayPickup() ? "command.pickup.on" : "command.pickup.off"));
        }
        String choice = value.toLowerCase(Locale.ROOT);
        if (!SWITCHES.contains(choice)) {
            return null;
        }
        boolean on = choice.equals("on");
        config.setStrayPickup(on);
        return Messages.get(locale, on ? "command.pickup.enabled" : "command.pickup.disabled");
    }
}
