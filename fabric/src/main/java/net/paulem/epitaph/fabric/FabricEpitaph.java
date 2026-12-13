package net.paulem.epitaph.fabric;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.paulem.epitaph.common.EpitaphCommand;
import net.paulem.epitaph.common.Epitaph;
import net.paulem.epitaph.common.EpitaphConfig;
import net.paulem.epitaph.common.loop.EchoStore;
import net.paulem.epitaph.common.loop.Recorder;
import net.paulem.epitaph.common.loop.TimeLoopScheduler;
import net.paulem.epitaph.common.timeline.TimelineAction;
import net.paulem.epitaph.common.voice.EpitaphVoice;
import net.paulem.epitaph.common.wrapper.LoggerWrapper;
import net.paulem.epitaph.fabric.compat.FabricCompat;
import net.paulem.epitaph.fabric.logger.FabricLoggerWrapper;
import net.paulem.epitaph.fabric.loop.FabricLoopContext;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class FabricEpitaph implements ModInitializer, Epitaph<FabricEpitaph> {
    public static final String MOD_ID = "epitaph";

    private static FabricEpitaph instance;
    private final LoggerWrapper loggerWrapper = new FabricLoggerWrapper(LoggerFactory.getLogger(MOD_ID));

    private TimeLoopScheduler<ServerPlayer, Mannequin> scheduler;
    private FabricLoopContext context;

    @Override
    public void onInitialize() {
        instance = this;
        logger().info("Initializing Epitaph");

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            EpitaphConfig config = new EpitaphConfig(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".properties"), logger());

            EchoStore store = new EchoStore(server.getWorldPath(LevelResource.ROOT).resolve(MOD_ID), logger());
            context = new FabricLoopContext(server);
            scheduler = new TimeLoopScheduler<>(context, logger(), config, store);
            EpitaphVoice.setSink(scheduler.recorder()::voice);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (scheduler != null) {
                scheduler.shutdown();
                scheduler = null;
                context = null;
            }
            logger().info("Epitaph disabled!");
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (scheduler != null) {
                context.removeLeftovers();
                scheduler.tick();
            }
        });

        registerCommand();
        registerRecorderEvents();
    }

    private Recorder<ServerPlayer, Mannequin> recorder() {
        return scheduler == null ? null : scheduler.recorder();
    }

    public void onPickup(ServerPlayer player, ItemStack picked) {
        Recorder<ServerPlayer, Mannequin> recorder = recorder();
        if (recorder != null) {
            recorder.action(player.getUUID(), new TimelineAction.ItemPickup(picked, picked.getCount()));
        }
    }

    private void registerCommand() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> root = FabricCompat.requireOp(Commands.literal(EpitaphCommand.NAME));
            for (String sub : EpitaphCommand.SUBCOMMANDS) {
                LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal(sub)
                        .executes(context -> run(context.getSource(), sub, null));
                if (sub.equals("pickup")) {
                    for (String value : EpitaphCommand.SWITCHES) {
                        node.then(Commands.literal(value).executes(context -> run(context.getSource(), sub, value)));
                    }
                }
                root.then(node);
            }
            dispatcher.register(root);
        });
    }

    private int run(CommandSourceStack source, String sub, String value) {
        String language = source.getEntity() instanceof ServerPlayer player ? player.clientInformation().language() : null;
        String answer = EpitaphCommand.run(scheduler, language, sub, value);
        boolean changes = !sub.equals("status") && (!sub.equals("pickup") || value != null);
        source.sendSuccess(() -> Component.literal(answer), changes);
        return 1;
    }

    private void registerRecorderEvents() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
                var blockPos = FabricLoopContext.fromMc(serverLevel, pos);
                Object before = context.snapshotBlock(blockPos);
                // Vanilla: no loot in creative or wrong tool
                boolean drops = !serverPlayer.isCreative() && serverPlayer.hasCorrectToolForDrops(state);
                recorder.blockBreak(serverPlayer.getUUID(), blockPos, before, serverPlayer.getMainHandItem().copy(), drops);

                // Dependent blocks (e.g. wall torch)
                List<net.paulem.epitaph.common.timeline.BlockPos> neighbours = new ArrayList<>(blockPos.around());
                neighbours.remove(blockPos);
                recorder.watch(serverPlayer.getUUID(), neighbours);
            }
            return true;
        });

        // Fires before change: compare at tick end
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
                List<net.paulem.epitaph.common.timeline.BlockPos> watched = new ArrayList<>(FabricLoopContext.fromMc(serverLevel, hit.getBlockPos()).around());
                watched.addAll(FabricLoopContext.fromMc(serverLevel, hit.getBlockPos().relative(hit.getDirection())).around());
                recorder.watch(serverPlayer.getUUID(), watched);
            }
            return InteractionResult.PASS;
        });

        // Bucket: targeted liquid
        UseItemCallback.EVENT.register((player, level, hand) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
                HitResult hit = serverPlayer.pick(5.0, 0f, true);
                if (hit instanceof BlockHitResult blockHit) {
                    recorder.watch(serverPlayer.getUUID(), FabricLoopContext.fromMc(serverLevel, blockHit.getBlockPos()).around());
                }
            }
            return InteractionResult.PASS;
        });

        // Player throws only, no block or death loot
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (context != null) {
                context.onEntityLoad(entity);
            }
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && entity instanceof ItemEntity item && item.getOwner() instanceof ServerPlayer thrower) {
                Vec3 motion = item.getDeltaMovement();
                recorder.action(thrower.getUUID(), new TimelineAction.ItemDrop(
                        item.getItem().copy(), item.getX(), item.getY(), item.getZ(), motion.x, motion.y, motion.z));
            }
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && entity instanceof ServerPlayer player && damageTaken > 0) {
                recorder.action(player.getUUID(), new TimelineAction.Hurt());
            }
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && entity instanceof ServerPlayer player) {
                List<Object> drops = new ArrayList<>();
                for (ItemStack stack : player.getInventory()) {
                    if (!stack.isEmpty()) {
                        drops.add(stack.copy());
                    }
                }
                recorder.action(player.getUUID(), new TimelineAction.Death(drops));
            }
            return true;
        });

        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null) {
                recorder.action(sender.getUUID(), new TimelineAction.Chat(message.signedContent()));
            }
        });

        // Advancements, deaths, etc.
        ServerMessageEvents.GAME_MESSAGE.register((server, message, overlay) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            ServerPlayer subject = recorder == null || overlay ? null : context.subjectOf(message);
            if (subject != null) {
                recorder.action(subject.getUUID(), new TimelineAction.Announcement(message.copy()));
            }
        });

        // /me, /say: player = first argument
        ServerMessageEvents.COMMAND_MESSAGE.register((message, source, params) -> {
            Recorder<ServerPlayer, Mannequin> recorder = recorder();
            if (recorder != null && source.getPlayer() != null) {
                recorder.action(source.getPlayer().getUUID(), new TimelineAction.Announcement(params.decorate(message.decoratedContent())));
            }
        });
    }

    @Override
    public FabricEpitaph get() {
        return this;
    }

    @Override
    public LoggerWrapper logger() {
        return loggerWrapper;
    }

    public static FabricEpitaph getInstance() {
        return instance;
    }
}
