package net.paulem.epitaph.paper.loop;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.paulem.epitaph.common.loop.Recorder;
import net.paulem.epitaph.common.timeline.BlockPos;
import net.paulem.epitaph.common.timeline.TimelineAction;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PaperRecorderListener implements Listener {
    private final Plugin plugin;
    private final Recorder<Player, Mannequin> recorder;

    public PaperRecorderListener(Plugin plugin, Recorder<Player, Mannequin> recorder) {
        this.plugin = plugin;
        this.recorder = recorder;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        Block block = event.getBlock();
        BlockPos pos = new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());

        // Vanilla: no loot in creative or if cancelled
        boolean drops = event.isDropItems() && player.getGameMode() != GameMode.CREATIVE;
        recorder.blockBreak(player.getUniqueId(), pos, block.getState(), player.getInventory().getItemInMainHand().clone(), drops);

        // Dependent blocks (e.g. wall torch)
        List<BlockPos> neighbours = new ArrayList<>(PaperLoopContext.around(block));
        neighbours.remove(pos);
        recorder.watch(player.getUniqueId(), neighbours);
    }

    /** Fires before change: compare at tick end */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        Action action = event.getAction();
        List<BlockPos> watched = new ArrayList<>();

        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block clicked = event.getClickedBlock();
            watched.addAll(PaperLoopContext.around(clicked));
            watched.addAll(PaperLoopContext.around(clicked.getRelative(event.getBlockFace())));
        } else if (action == Action.RIGHT_CLICK_AIR) {
            // Bucket: targeted liquid
            Block target = player.getTargetBlockExact(5, FluidCollisionMode.SOURCE_ONLY);
            if (target != null) {
                watched.addAll(PaperLoopContext.around(target));
            }
        }

        if (!watched.isEmpty()) {
            recorder.watch(player.getUniqueId(), watched);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        Item item = event.getItemDrop();
        Vector velocity = item.getVelocity();

        recorder.action(event.getPlayer().getUniqueId(), new TimelineAction.ItemDrop(
                item.getItemStack().clone(),
                item.getX(), item.getY(), item.getZ(),
                velocity.getX(), velocity.getY(), velocity.getZ()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        ItemStack stack = event.getItem().getItemStack();
        int picked = stack.getAmount() - event.getRemaining();
        if (picked > 0) {
            recorder.action(player.getUniqueId(), new TimelineAction.ItemPickup(stack.asQuantity(picked), picked));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() == PlayerAnimationType.ARM_SWING) {
            recorder.action(event.getPlayer().getUniqueId(), new TimelineAction.Swing(false));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player && event.getFinalDamage() > 0) {
            recorder.action(player.getUniqueId(), new TimelineAction.Hurt());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        List<Object> drops = new ArrayList<>();
        for (ItemStack drop : event.getDrops()) {
            drops.add(drop.clone());
        }
        recorder.action(event.getPlayer().getUniqueId(), new TimelineAction.Death(drops));
        announce(event.getPlayer(), event.deathMessage());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdvancement(PlayerAdvancementDoneEvent event) {
        announce(event.getPlayer(), event.message());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        String[] parts = event.getMessage().split(" ", 2);
        if (parts.length < 2 || parts[1].isBlank()) {
            return;
        }
        String command = parts[0].substring(1).toLowerCase(Locale.ROOT);
        if (command.startsWith("minecraft:")) {
            command = command.substring("minecraft:".length());
        }
        String key = switch (command) {
            case "me" -> "chat.type.emote";
            case "say" -> "chat.type.announcement";
            default -> null;
        };
        Player player = event.getPlayer();
        if (key != null && player.hasPermission("minecraft.command." + command)) {
            announce(player, Component.translatable(key, player.displayName(), Component.text(parts[1])));
        }
    }

    private void announce(Player player, Component message) {
        if (message != null) {
            recorder.action(player.getUniqueId(), new TimelineAction.Announcement(message));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        String message = PlainTextComponentSerializer.plainText().serialize(event.message());
        // Async chat, sync recorder
        Bukkit.getScheduler().runTask(plugin, () ->
                recorder.action(event.getPlayer().getUniqueId(), new TimelineAction.Chat(message)));
    }
}
