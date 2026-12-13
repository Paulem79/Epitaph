package net.paulem.epitaph.paper.loop;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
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
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.EntityEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class PaperLoopContext implements LoopContext<Player, Mannequin> {
    private static final Sound HURT_SOUND = Sound.sound(Key.key("entity.player.hurt"), Sound.Source.PLAYER, 1f, 1f);
    private static final Sound TICK_SOUND = Sound.sound(Key.key("block.note_block.hat"), Sound.Source.MASTER, 1f, 1f);
    private static final Sound LOOP_SOUND = Sound.sound(Key.key("block.beacon.activate"), Sound.Source.MASTER, 1f, 1.5f);

    private static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
            EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    @Override
    public Collection<Player> players() {
        return new ArrayList<>(Bukkit.getOnlinePlayers());
    }

    @Override
    public UUID uuid(Player player) {
        return player.getUniqueId();
    }

    @Override
    public String name(Player player) {
        return player.getName();
    }

    @Override
    public Object profile(Player player) {
        return player.getPlayerProfile();
    }

    @Override
    public Frame capture(Player player, Equipment lastEquipment) {
        Location loc = player.getLocation();
        boolean present = !player.isDead() && player.getGameMode() != GameMode.SPECTATOR;

        return new Frame(
                present,
                loc.getWorld().getName(),
                loc.getX(), loc.getY(), loc.getZ(),
                loc.getYaw(), loc.getPitch(), loc.getYaw(),
                poseOf(player.getPose()),
                changedEquipment(player, lastEquipment),
                new ArrayList<>()
        );
    }

    private static EchoPose poseOf(Pose pose) {
        return switch (pose) {
            case SNEAKING -> EchoPose.CROUCHING;
            case SWIMMING -> EchoPose.SWIMMING;
            case FALL_FLYING -> EchoPose.FALL_FLYING;
            case SLEEPING -> EchoPose.SLEEPING;
            default -> EchoPose.STANDING;
        };
    }

    private static Equipment changedEquipment(Player player, Equipment last) {
        EntityEquipment worn = player.getEquipment();
        Equipment current = new Equipment();
        boolean changed = last == null;

        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = worn.getItem(SLOTS[i]).clone();
            current.slots()[i] = stack;
            if (!changed && !stack.equals(last.slots()[i])) {
                changed = true;
            }
        }
        return changed ? current : null;
    }

    @Override
    public boolean isLoaded(Frame frame) {
        World world = Bukkit.getWorld(frame.world());
        int chunkX = Location.locToBlock(frame.x()) >> 4;
        int chunkZ = Location.locToBlock(frame.z()) >> 4;
        return world != null && world.isChunkLoaded(chunkX, chunkZ) && world.getChunkAt(chunkX, chunkZ).isEntitiesLoaded();
    }

    @Override
    public Mannequin spawnEcho(Timeline timeline, Frame frame) {
        World world = Bukkit.getWorld(frame.world());
        Location loc = new Location(world, frame.x(), frame.y(), frame.z(), frame.yaw(), frame.pitch());

        return world.spawn(loc, Mannequin.class, mannequin -> {
            mannequin.setProfile(ResolvableProfile.resolvableProfile((PlayerProfile) timeline.profile()));
            mannequin.setDescription(null);
            mannequin.setGravity(false);
            mannequin.setInvulnerable(true);
            mannequin.setImmovable(true);
            mannequin.setCollidable(false);
            mannequin.setCanPickupItems(false);
            mannequin.setPersistent(false);
            mannequin.setRemoveWhenFarAway(false);
        });
    }

    @Override
    public boolean isAlive(Mannequin echo) {
        // Not persistent: gone on chunk unload
        return echo.isValid();
    }

    @Override
    public void applyFrame(Mannequin echo, Frame frame) {
        World world = Bukkit.getWorld(frame.world());
        echo.teleport(new Location(world, frame.x(), frame.y(), frame.z(), frame.yaw(), frame.pitch()));
        echo.setRotation(frame.yaw(), frame.pitch());
        echo.setPose(switch (frame.pose()) {
            case CROUCHING -> Pose.SNEAKING;
            case SWIMMING -> Pose.SWIMMING;
            case FALL_FLYING -> Pose.FALL_FLYING;
            case SLEEPING -> Pose.SLEEPING;
            case STANDING -> Pose.STANDING;
        });

        Equipment equipment = frame.equipment();
        if (equipment != null) {
            EntityEquipment worn = echo.getEquipment();
            for (int i = 0; i < SLOTS.length; i++) {
                worn.setItem(SLOTS[i], (ItemStack) equipment.slots()[i]);
            }
        }
    }

    @Override
    public List<Object> perform(Mannequin echo, Timeline timeline, TimelineAction action) {
        Location loc = echo == null ? null : echo.getLocation();
        List<Object> dropped = new ArrayList<>();

        switch (action) {
            case TimelineAction.Swing swing -> {
                if (swing.offHand()) {
                    echo.swingOffHand();
                } else {
                    echo.swingMainHand();
                }
            }
            case TimelineAction.BlockBreak breakAction -> {
                Block block = block(breakAction.pos());
                if (breakAction.drops()) {
                    block.breakNaturally((ItemStack) breakAction.tool(), true);
                } else {
                    block.getWorld().playEffect(block.getLocation(), Effect.STEP_SOUND, block.getBlockData());
                    block.setType(Material.AIR);
                }
                // Freshly spawned loot
                for (Item item : block.getWorld().getNearbyEntitiesByType(Item.class, block.getLocation().toCenterLocation(), 1.5)) {
                    if (item.getTicksLived() <= 1) {
                        dropped.add(item);
                    }
                }
            }
            case TimelineAction.BlockChange change -> ((BlockState) change.after()).update(true, false);
            case TimelineAction.ItemDrop drop -> dropped.add(echo.getWorld().dropItem(
                    new Location(echo.getWorld(), drop.x(), drop.y(), drop.z()),
                    ((ItemStack) drop.stack()).clone(),
                    item -> {
                        item.setVelocity(new Vector(drop.vx(), drop.vy(), drop.vz()));
                        item.setPickupDelay(40);
                    }));
            case TimelineAction.Hurt ignored -> {
                echo.playHurtAnimation(0);
                echo.getWorld().playSound(HURT_SOUND, loc.getX(), loc.getY(), loc.getZ());
            }
            case TimelineAction.Death death -> {
                echo.playHurtAnimation(0);
                echo.getWorld().playSound(HURT_SOUND, loc.getX(), loc.getY(), loc.getZ());
                for (Object drop : death.drops()) {
                    dropped.add(echo.getWorld().dropItemNaturally(loc, ((ItemStack) drop).clone()));
                }
            }
            case TimelineAction.Chat chat -> Bukkit.broadcast(Component.text(
                    Texts.chatLine(timeline, chat.message())));
            case TimelineAction.Announcement announcement -> Bukkit.broadcast(withFirstArgument((Component) announcement.message(),
                    Component.text(Texts.echoName(timeline))));
            case TimelineAction.ItemPickup ignored -> {
            }
        }
        return dropped;
    }

    private static Component withFirstArgument(Component message, Component first) {
        if (!(message instanceof TranslatableComponent translatable) || translatable.arguments().isEmpty()) {
            return message;
        }
        List<TranslationArgument> args = new ArrayList<>(translatable.arguments());
        args.set(0, TranslationArgument.component(first));
        return translatable.arguments(args);
    }

    @Override
    public void die(Mannequin echo) {
        echo.playEffect(EntityEffect.ENTITY_DEATH);
    }

    @Override
    public void vanish(Mannequin echo) {
        if (echo.isValid()) {
            echo.playEffect(EntityEffect.ENTITY_POOF);
        }
        despawn(echo);
    }

    @Override
    public void despawn(Mannequin echo) {
        echo.remove();
    }

    @Override
    public Object entityOf(Mannequin echo) {
        return echo;
    }

    @Override
    public List<Object> itemsInReach(Mannequin echo, double margin) {
        BoundingBox reach = echo.getBoundingBox().expand(1.0 + margin, 0.5 + margin, 1.0 + margin);
        return new ArrayList<>(echo.getWorld().getNearbyEntities(reach, entity -> entity instanceof Item && entity.isValid()));
    }

    @Override
    public boolean isGone(Object item) {
        return !((Item) item).isValid();
    }

    @Override
    public boolean sameItem(Object item, Object stack) {
        return ((Item) item).getItemStack().isSimilar((ItemStack) stack);
    }

    @Override
    public int count(Object item) {
        return ((Item) item).getItemStack().getAmount();
    }

    @Override
    public boolean canPickUp(Object item) {
        Item entity = (Item) item;
        return entity.getPickupDelay() <= 0 && entity.getOwner() == null && entity.canPlayerPickup();
    }

    @Override
    public void take(Mannequin echo, Object item, int amount) {
        Item entity = (Item) item;
        if (entity.getWorld().equals(echo.getWorld())) {
            echo.playPickupItemAnimation(entity, amount);
        }
        ItemStack left = entity.getItemStack();
        if (amount >= left.getAmount()) {
            entity.remove();
        } else {
            left.setAmount(left.getAmount() - amount);
            entity.setItemStack(left);
        }
    }

    @Override
    public Object snapshotBlock(BlockPos pos) {
        return block(pos).getState();
    }

    @Override
    public boolean sameState(BlockPos pos, Object snapshot) {
        return block(pos).getBlockData().equals(((BlockState) snapshot).getBlockData());
    }

    @Override
    public void restoreBlock(BlockPos pos, Object snapshot) {
        ((BlockState) snapshot).update(true, false);
    }

    @Override
    public String encodeItem(Object stack) {
        ItemStack item = (ItemStack) stack;
        // Empty stack = empty string
        return item.isEmpty() ? "" : Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    @Override
    public Object decodeItem(String encoded) {
        return encoded.isEmpty() ? ItemStack.empty() : ItemStack.deserializeBytes(Base64.getDecoder().decode(encoded));
    }

    @Override
    public String encodeBlock(Object snapshot) {
        BlockState state = (BlockState) snapshot;
        JsonObject json = new JsonObject();
        json.addProperty("data", state.getBlockData().getAsString());
        if (state instanceof Container container) {
            JsonArray contents = new JsonArray();
            for (ItemStack stack : container.getSnapshotInventory().getContents()) {
                contents.add(encodeItem(stack == null ? ItemStack.empty() : stack));
            }
            json.add("contents", contents);
        }
        return json.toString();
    }

    @Override
    public Object decodeBlock(BlockPos pos, String encoded) {
        JsonObject json = JsonParser.parseString(encoded).getAsJsonObject();
        World world = Bukkit.getWorld(pos.world());
        if (world == null) {
            throw new IllegalStateException("Unknown world " + pos.world());
        }
        BlockState state = Bukkit.createBlockData(json.get("data").getAsString()).createBlockState()
                .copy(new Location(world, pos.x(), pos.y(), pos.z()));
        if (json.has("contents") && state instanceof Container container) {
            JsonArray contents = json.getAsJsonArray("contents");
            ItemStack[] items = new ItemStack[container.getSnapshotInventory().getSize()];
            for (int i = 0; i < Math.min(items.length, contents.size()); i++) {
                items[i] = (ItemStack) decodeItem(contents.get(i).getAsString());
            }
            container.getSnapshotInventory().setContents(items);
        }
        return state;
    }

    @Override
    public String encodeText(Object message) {
        return GsonComponentSerializer.gson().serialize((Component) message);
    }

    @Override
    public Object decodeText(String encoded) {
        return GsonComponentSerializer.gson().deserialize(encoded);
    }

    @Override
    public String encodeProfile(Object profile) {
        PlayerProfile playerProfile = (PlayerProfile) profile;
        return new SkinProfile(playerProfile.getId(), playerProfile.getName(), playerProfile.getProperties().stream()
                .map(property -> new SkinProfile.Property(property.getName(), property.getValue(), property.getSignature()))
                .toList()).toJson();
    }

    @Override
    public Object decodeProfile(String encoded) {
        SkinProfile saved = SkinProfile.fromJson(encoded);
        PlayerProfile profile = Bukkit.createProfile(saved.id(), saved.name());
        for (SkinProfile.Property property : saved.properties()) {
            profile.setProperty(new ProfileProperty(property.name(), property.value(), property.signature()));
        }
        return profile;
    }

    private static Block block(BlockPos pos) {
        return Bukkit.getWorld(pos.world()).getBlockAt(pos.x(), pos.y(), pos.z());
    }

    private static String language(Player player) {
        return player.locale().toString();
    }

    @Override
    public void announceLoop(int loop) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Title title = Title.title(
                    Component.text(Messages.get(language(player), "title.loop", loop), NamedTextColor.GOLD),
                    Component.empty(),
                    Title.Times.times(Duration.ZERO, Duration.ofSeconds(2), Duration.ofMillis(500)));
            player.showTitle(title);
            player.playSound(LOOP_SOUND);
        }
    }

    @Override
    public void actionBar(int secondsLeft, int loop, int echoes) {
        String time = Texts.clock(secondsLeft);
        for (Player player : Bukkit.getOnlinePlayers()) {
            String language = language(player);
            Component bar = Component.text(Messages.get(language, "actionbar.next"), NamedTextColor.AQUA)
                    .append(Component.text(time, NamedTextColor.GOLD))
                    .append(Component.text(Messages.get(language, "actionbar.info", loop, echoes), NamedTextColor.GRAY));
            player.sendActionBar(bar);
        }
    }

    @Override
    public void countdown(int secondsLeft) {
        if (secondsLeft <= 0) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            Title title = Title.title(
                    Component.text(secondsLeft, NamedTextColor.RED),
                    Component.text(Messages.get(language(player), "countdown.subtitle"), NamedTextColor.GRAY),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(1100), Duration.ZERO));
            player.showTitle(title);
            player.playSound(TICK_SOUND);
        }
    }

    public static List<BlockPos> around(Block block) {
        return new BlockPos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()).around();
    }
}
