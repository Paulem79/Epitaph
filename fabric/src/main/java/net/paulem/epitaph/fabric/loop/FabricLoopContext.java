package net.paulem.epitaph.fabric.loop;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.SectionPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import com.google.common.collect.ImmutableMultimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.paulem.epitaph.common.Messages;
import net.paulem.epitaph.common.Texts;
import net.paulem.epitaph.common.loop.LoopContext;
import net.paulem.epitaph.common.timeline.BlockPos;
import net.paulem.epitaph.common.timeline.EchoPose;
import net.paulem.epitaph.common.timeline.Equipment;
import net.paulem.epitaph.common.timeline.Frame;
import net.paulem.epitaph.common.timeline.SkinProfile;
import net.paulem.epitaph.common.timeline.Timeline;
import net.paulem.epitaph.common.timeline.TimelineAction;
import net.paulem.epitaph.fabric.compat.FabricCompat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class FabricLoopContext implements LoopContext<ServerPlayer, Mannequin> {
    private static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private final MinecraftServer server;
    private static final int SWING_TICKS = 6;

    /** Tag for chunk-saved copies */
    private static final String ECHO_TAG = "epitaph_echo";
    private static final byte DEATH_EVENT = 3;
    private static final byte POOF_EVENT = 60;

    private final Map<UUID, Integer> swingAge = new HashMap<>();
    private final Set<Mannequin> echoes = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Entity> leftovers = new ArrayList<>();

    public FabricLoopContext(MinecraftServer server) {
        this.server = server;
    }

    @Override
    public Collection<ServerPlayer> players() {
        return new ArrayList<>(server.getPlayerList().getPlayers());
    }

    @Override
    public UUID uuid(ServerPlayer player) {
        return player.getUUID();
    }

    @Override
    public String name(ServerPlayer player) {
        return player.getGameProfile().name();
    }

    @Override
    public Object profile(ServerPlayer player) {
        return player.getGameProfile();
    }

    @Override
    public Frame capture(ServerPlayer player, Equipment lastEquipment) {
        boolean present = !player.isDeadOrDying() && !player.isSpectator();
        List<TimelineAction> actions = new ArrayList<>();

        // No swing event: count per swing duration
        int since = swingAge.merge(player.getUUID(), 1, Integer::sum);
        if (FabricCompat.isSwinging(player) && since >= SWING_TICKS) {
            actions.add(new TimelineAction.Swing(false));
            swingAge.put(player.getUUID(), 0);
        }

        return new Frame(
                present,
                worldKey(player.level()),
                player.getX(), player.getY(), player.getZ(),
                player.getYRot(), player.getXRot(), player.getYHeadRot(),
                poseOf(player.getPose()),
                changedEquipment(player, lastEquipment),
                actions
        );
    }

    private static EchoPose poseOf(Pose pose) {
        return switch (pose) {
            case CROUCHING -> EchoPose.CROUCHING;
            case SWIMMING -> EchoPose.SWIMMING;
            case FALL_FLYING -> EchoPose.FALL_FLYING;
            case SLEEPING -> EchoPose.SLEEPING;
            default -> EchoPose.STANDING;
        };
    }

    private static Equipment changedEquipment(ServerPlayer player, Equipment last) {
        Equipment current = new Equipment();
        boolean changed = last == null;

        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = player.getItemBySlot(SLOTS[i]).copy();
            current.slots()[i] = stack;
            if (!changed && !ItemStack.matches(stack, (ItemStack) last.slots()[i])) {
                changed = true;
            }
        }
        return changed ? current : null;
    }

    @Override
    public boolean isLoaded(Frame frame) {
        ServerLevel level = level(frame.world());
        return level.areEntitiesLoaded(FabricCompat.chunkKey(
                SectionPos.blockToSectionCoord(frame.x()), SectionPos.blockToSectionCoord(frame.z())));
    }

    @Override
    public Mannequin spawnEcho(Timeline timeline, Frame frame) {
        ServerLevel level = level(frame.world());

        // No setters: load as saved data
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:mannequin");
        tag.putBoolean("hide_description", true);
        tag.putBoolean("immovable", true);
        tag.putBoolean("NoGravity", true);
        tag.putBoolean("Invulnerable", true);

        Entity entity = EntityType.loadEntityRecursive(
                TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag), level, EntitySpawnReason.LOAD, e -> e);
        Mannequin mannequin = (Mannequin) entity;

        mannequin.setComponent(DataComponents.PROFILE, ResolvableProfile.createResolved((GameProfile) timeline.profile()));
        mannequin.snapTo(frame.x(), frame.y(), frame.z(), frame.yaw(), frame.pitch());
        mannequin.addTag(ECHO_TAG);
        echoes.add(mannequin);
        level.addFreshEntity(mannequin);
        return mannequin;
    }

    @Override
    public boolean isAlive(Mannequin echo) {
        return !echo.isRemoved();
    }

    /** Frozen chunk copy: discard next tick */
    public void onEntityLoad(Entity entity) {
        if (entity instanceof Mannequin mannequin && !echoes.contains(mannequin) && FabricCompat.hasTag(mannequin, ECHO_TAG)) {
            leftovers.add(mannequin);
        }
    }

    public void removeLeftovers() {
        if (!leftovers.isEmpty()) {
            leftovers.forEach(Entity::discard);
            leftovers.clear();
        }
    }

    @Override
    public void applyFrame(Mannequin echo, Frame frame) {
        ServerLevel target = level(frame.world());
        if (echo.level() != target) {
            echo.teleportTo(target, frame.x(), frame.y(), frame.z(), java.util.Set.of(), frame.yaw(), frame.pitch(), false);
        } else {
            echo.snapTo(frame.x(), frame.y(), frame.z(), frame.yaw(), frame.pitch());
        }
        echo.setYHeadRot(frame.headYaw());
        echo.setYBodyRot(frame.yaw());
        echo.setPose(switch (frame.pose()) {
            case CROUCHING -> Pose.CROUCHING;
            case SWIMMING -> Pose.SWIMMING;
            case FALL_FLYING -> Pose.FALL_FLYING;
            case SLEEPING -> Pose.SLEEPING;
            case STANDING -> Pose.STANDING;
        });

        Equipment equipment = frame.equipment();
        if (equipment != null) {
            for (int i = 0; i < SLOTS.length; i++) {
                echo.setItemSlot(SLOTS[i], ((ItemStack) equipment.slots()[i]).copy());
            }
        }
    }

    @Override
    public List<Object> perform(Mannequin echo, Timeline timeline, TimelineAction action) {
        ServerLevel level = echo == null ? null : (ServerLevel) echo.level();
        List<Object> dropped = new ArrayList<>();

        switch (action) {
            case TimelineAction.Swing swing -> FabricCompat.swing(echo, swing.offHand());
            case TimelineAction.BlockBreak breakAction -> {
                net.minecraft.core.BlockPos pos = toMc(breakAction.pos());
                FabricBlockSnapshot before = (FabricBlockSnapshot) breakAction.before();
                if (breakAction.drops()) {
                    Block.dropResources(before.state(), level, pos, level.getBlockEntity(pos), echo, (ItemStack) breakAction.tool());
                }
                FabricCompat.destroyBlock(level, pos, echo);
                // Freshly spawned loot
                dropped.addAll(level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.5), item -> item.tickCount == 0));
            }
            case TimelineAction.BlockChange change -> restoreBlock(change.pos(), change.after());
            case TimelineAction.ItemDrop drop -> {
                ItemEntity item = new ItemEntity(level, drop.x(), drop.y(), drop.z(),
                        ((ItemStack) drop.stack()).copy(), drop.vx(), drop.vy(), drop.vz());
                item.setPickUpDelay(40);
                level.addFreshEntity(item);
                dropped.add(item);
            }
            case TimelineAction.Hurt ignored -> hurt(level, echo);
            case TimelineAction.Death death -> {
                hurt(level, echo);
                for (Object drop : death.drops()) {
                    ItemEntity item = new ItemEntity(level, echo.getX(), echo.getY(), echo.getZ(), ((ItemStack) drop).copy());
                    level.addFreshEntity(item);
                    dropped.add(item);
                }
            }
            case TimelineAction.Chat chat -> server.getPlayerList().broadcastSystemMessage(Component.literal(
                    Texts.chatLine(timeline, chat.message())), false);
            case TimelineAction.Announcement announcement -> server.getPlayerList().broadcastSystemMessage(withFirstArgument(
                    (Component) announcement.message(),
                    Component.literal(Texts.echoName(timeline))), false);
            case TimelineAction.ItemPickup ignored -> {
            }
        }
        return dropped;
    }

    /** Player concerned, or null */
    public ServerPlayer subjectOf(Component message) {
        if (!(message.getContents() instanceof TranslatableContents translatable)
                || translatable.getKey().startsWith("multiplayer.player.") || translatable.getArgs().length == 0) {
            return null;
        }
        Object first = translatable.getArgs()[0];
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.getDisplayName().equals(first)) {
                return player;
            }
        }
        return null;
    }

    private static Component withFirstArgument(Component message, Component first) {
        if (!(message.getContents() instanceof TranslatableContents translatable) || translatable.getArgs().length == 0) {
            return message;
        }
        Object[] args = translatable.getArgs().clone();
        args[0] = first;
        MutableComponent renamed = MutableComponent.create(new TranslatableContents(translatable.getKey(), translatable.getFallback(), args))
                .setStyle(message.getStyle());
        message.getSiblings().forEach(renamed::append);
        return renamed;
    }

    private static void hurt(ServerLevel level, Mannequin echo) {
        level.getChunkSource().sendToTrackingPlayers(echo, new ClientboundHurtAnimationPacket(echo));
        level.playSound(null, echo.getX(), echo.getY(), echo.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1f, 1f);
    }

    @Override
    public void die(Mannequin echo) {
        ((ServerLevel) echo.level()).broadcastEntityEvent(echo, DEATH_EVENT);
    }

    @Override
    public void vanish(Mannequin echo) {
        if (!echo.isRemoved()) {
            ((ServerLevel) echo.level()).broadcastEntityEvent(echo, POOF_EVENT);
        }
        despawn(echo);
    }

    @Override
    public void despawn(Mannequin echo) {
        echoes.remove(echo);
        echo.discard();
    }

    @Override
    public Object entityOf(Mannequin echo) {
        return echo;
    }

    @Override
    public List<Object> itemsInReach(Mannequin echo, double margin) {
        AABB reach = echo.getBoundingBox().inflate(1.0 + margin, 0.5 + margin, 1.0 + margin);
        return new ArrayList<>(echo.level().getEntitiesOfClass(ItemEntity.class, reach, item -> !item.isRemoved()));
    }

    @Override
    public boolean isGone(Object item) {
        return ((ItemEntity) item).isRemoved();
    }

    @Override
    public boolean sameItem(Object item, Object stack) {
        return ItemStack.isSameItemSameComponents(((ItemEntity) item).getItem(), (ItemStack) stack);
    }

    @Override
    public int count(Object item) {
        return ((ItemEntity) item).getItem().getCount();
    }

    @Override
    public boolean canPickUp(Object item) {
        return !((ItemEntity) item).hasPickUpDelay();
    }

    @Override
    public void take(Mannequin echo, Object item, int amount) {
        ItemEntity entity = (ItemEntity) item;
        if (entity.level() == echo.level()) {
            echo.take(entity, amount);
        }
        ItemStack left = entity.getItem().copy();
        left.shrink(amount);
        if (left.isEmpty()) {
            entity.discard();
        } else {
            entity.setItem(left);
        }
    }

    @Override
    public Object snapshotBlock(BlockPos pos) {
        ServerLevel level = level(pos.world());
        net.minecraft.core.BlockPos mcPos = toMc(pos);

        List<ItemStack> contents = null;
        BlockEntity blockEntity = level.getBlockEntity(mcPos);
        if (blockEntity instanceof Container container) {
            contents = new ArrayList<>(container.getContainerSize());
            for (int i = 0; i < container.getContainerSize(); i++) {
                contents.add(container.getItem(i).copy());
            }
        }
        return new FabricBlockSnapshot(level.getBlockState(mcPos), contents);
    }

    @Override
    public boolean sameState(BlockPos pos, Object snapshot) {
        BlockState current = level(pos.world()).getBlockState(toMc(pos));
        return current.equals(((FabricBlockSnapshot) snapshot).state());
    }

    @Override
    public void restoreBlock(BlockPos pos, Object snapshot) {
        FabricBlockSnapshot block = (FabricBlockSnapshot) snapshot;
        ServerLevel level = level(pos.world());
        net.minecraft.core.BlockPos mcPos = toMc(pos);

        level.setBlock(mcPos, block.state(), Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS);

        if (block.contents() != null && level.getBlockEntity(mcPos) instanceof Container container) {
            for (int i = 0; i < Math.min(container.getContainerSize(), block.contents().size()); i++) {
                container.setItem(i, block.contents().get(i).copy());
            }
            container.setChanged();
        }
    }

    public static BlockPos fromMc(ServerLevel level, net.minecraft.core.BlockPos pos) {
        return new BlockPos(worldKey(level), pos.getX(), pos.getY(), pos.getZ());
    }

    private static net.minecraft.core.BlockPos toMc(BlockPos pos) {
        return new net.minecraft.core.BlockPos(pos.x(), pos.y(), pos.z());
    }

    private DynamicOps<JsonElement> ops() {
        return server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    private <T> JsonElement toJson(Codec<T> codec, T value) {
        return codec.encodeStart(ops(), value).getOrThrow();
    }

    private <T> T fromJson(Codec<T> codec, JsonElement json) {
        return codec.parse(ops(), json).getOrThrow();
    }

    @Override
    public String encodeItem(Object stack) {
        return toJson(ItemStack.OPTIONAL_CODEC, (ItemStack) stack).toString();
    }

    @Override
    public Object decodeItem(String encoded) {
        return fromJson(ItemStack.OPTIONAL_CODEC, JsonParser.parseString(encoded));
    }

    @Override
    public String encodeBlock(Object snapshot) {
        FabricBlockSnapshot block = (FabricBlockSnapshot) snapshot;
        JsonObject json = new JsonObject();
        json.add("state", toJson(BlockState.CODEC, block.state()));
        if (block.contents() != null) {
            JsonArray contents = new JsonArray();
            for (ItemStack stack : block.contents()) {
                contents.add(toJson(ItemStack.OPTIONAL_CODEC, stack));
            }
            json.add("contents", contents);
        }
        return json.toString();
    }

    @Override
    public Object decodeBlock(BlockPos pos, String encoded) {
        JsonObject json = JsonParser.parseString(encoded).getAsJsonObject();
        BlockState state = fromJson(BlockState.CODEC, json.get("state"));
        List<ItemStack> contents = null;
        if (json.has("contents")) {
            contents = new ArrayList<>();
            for (JsonElement stack : json.getAsJsonArray("contents")) {
                contents.add(fromJson(ItemStack.OPTIONAL_CODEC, stack));
            }
        }
        return new FabricBlockSnapshot(state, contents);
    }

    @Override
    public String encodeText(Object message) {
        return toJson(ComponentSerialization.CODEC, (Component) message).toString();
    }

    @Override
    public Object decodeText(String encoded) {
        return fromJson(ComponentSerialization.CODEC, JsonParser.parseString(encoded));
    }

    @Override
    public String encodeProfile(Object profile) {
        GameProfile gameProfile = (GameProfile) profile;
        return new SkinProfile(gameProfile.id(), gameProfile.name(), gameProfile.properties().values().stream()
                .map(property -> new SkinProfile.Property(property.name(), property.value(), property.signature()))
                .toList()).toJson();
    }

    @Override
    public Object decodeProfile(String encoded) {
        SkinProfile saved = SkinProfile.fromJson(encoded);
        ImmutableMultimap.Builder<String, Property> properties = ImmutableMultimap.builder();
        for (SkinProfile.Property property : saved.properties()) {
            properties.put(property.name(), new Property(property.name(), property.value(), property.signature()));
        }
        return new GameProfile(saved.id(), saved.name(), new PropertyMap(properties.build()));
    }

    private static String worldKey(net.minecraft.world.level.Level level) {
        return level.dimension().toString();
    }

    private ServerLevel level(String key) {
        for (ServerLevel level : server.getAllLevels()) {
            if (worldKey(level).equals(key)) {
                return level;
            }
        }
        throw new IllegalStateException("Unknown world " + key);
    }

    private static String language(ServerPlayer player) {
        return player.clientInformation().language();
    }

    @Override
    public void announceLoop(int loop) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 40, 10));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(Messages.get(language(player), "title.loop", loop))));
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.empty()));
        }
    }

    @Override
    public void actionBar(int secondsLeft, int loop, int echoes) {
        String time = Texts.clock(secondsLeft);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            String language = language(player);
            Component bar = Component.literal(Messages.get(language, "actionbar.next") + time
                    + Messages.get(language, "actionbar.info", loop, echoes));
            player.connection.send(new ClientboundSetActionBarTextPacket(bar));
        }
    }

    @Override
    public void countdown(int secondsLeft) {
        if (secondsLeft <= 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 22, 0));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(String.valueOf(secondsLeft))));
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(Messages.get(language(player), "countdown.subtitle"))));
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.MASTER, 1f, 1f);
        }
    }
}
