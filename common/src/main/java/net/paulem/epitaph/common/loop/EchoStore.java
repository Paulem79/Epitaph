package net.paulem.epitaph.common.loop;

import net.paulem.epitaph.common.timeline.BlockPos;
import net.paulem.epitaph.common.timeline.EchoPose;
import net.paulem.epitaph.common.timeline.Equipment;
import net.paulem.epitaph.common.timeline.Frame;
import net.paulem.epitaph.common.timeline.Timeline;
import net.paulem.epitaph.common.timeline.TimelineAction;
import net.paulem.epitaph.common.timeline.VoiceBurst;
import net.paulem.epitaph.common.wrapper.LoggerWrapper;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class EchoStore {
    private static final int MAGIC = 0x45504954; // "EPIT"
    private static final int VERSION = 1;
    private static final String EXTENSION = ".echo";
    private static final String STATE_FILE = "state.properties";
    private static final String LOOP = "loop";

    private final Path dir;
    private final LoggerWrapper logger;
    private final Map<Timeline, Path> files = new IdentityHashMap<>();
    private long nextIndex;

    public EchoStore(Path dir, LoggerWrapper logger) {
        this.dir = dir;
        this.logger = logger;
    }

    public int loadLoop() {
        Path file = dir.resolve(STATE_FILE);
        if (!Files.exists(file)) {
            return 1;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
            return Math.max(1, Integer.parseInt(properties.getProperty(LOOP, "1").trim()));
        } catch (IOException | NumberFormatException e) {
            logger.warn("Could not read " + file + ", starting again from loop 1: " + e);
            return 1;
        }
    }

    public void saveLoop(int loop) {
        Properties properties = new Properties();
        properties.setProperty(LOOP, String.valueOf(loop));
        try {
            Files.createDirectories(dir);
            try (Writer writer = Files.newBufferedWriter(dir.resolve(STATE_FILE))) {
                properties.store(writer, "Epitaph");
            }
        } catch (IOException e) {
            logger.warn("Could not save the loop number in " + dir + ": " + e);
        }
    }

    public List<Timeline> load(LoopContext<?, ?> context) {
        List<Timeline> timelines = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return timelines;
        }

        TreeMap<Long, Path> byIndex = new TreeMap<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*" + EXTENSION)) {
            for (Path file : stream) {
                String name = file.getFileName().toString();
                try {
                    byIndex.put(Long.parseLong(name.substring(0, name.length() - EXTENSION.length())), file);
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            logger.warn("Could not list the saved echoes in " + dir + ": " + e);
            return timelines;
        }

        for (Map.Entry<Long, Path> entry : byIndex.entrySet()) {
            nextIndex = Math.max(nextIndex, entry.getKey() + 1);
            try (DataInputStream in = new DataInputStream(new GZIPInputStream(new BufferedInputStream(Files.newInputStream(entry.getValue()))))) {
                Timeline timeline = read(in, context);
                files.put(timeline, entry.getValue());
                timelines.add(timeline);
            } catch (IOException | RuntimeException e) {
                logger.warn("Could not read the echo " + entry.getValue() + ", it is skipped: " + e);
            }
        }
        return timelines;
    }

    public void save(Timeline timeline, LoopContext<?, ?> context) {
        if (files.containsKey(timeline)) {
            return;
        }
        Path file = dir.resolve(String.format("%08d", nextIndex++) + EXTENSION);
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(dir);
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(new BufferedOutputStream(Files.newOutputStream(temp))))) {
                write(out, timeline, context);
            }
            // Atomic write
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            files.put(timeline, file);
        } catch (IOException | RuntimeException e) {
            logger.warn("Could not save the echo of " + timeline.ownerName() + " in " + file + ": " + e);
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
            }
        }
    }

    public void delete(Timeline timeline) {
        Path file = files.remove(timeline);
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            logger.warn("Could not delete " + file + ": " + e);
        }
    }

    public void clear() {
        files.clear();
        nextIndex = 0;
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path file : stream) {
                String name = file.getFileName().toString();
                if (name.endsWith(EXTENSION) || name.endsWith(EXTENSION + ".tmp") || name.equals(STATE_FILE)) {
                    Files.deleteIfExists(file);
                }
            }
        } catch (IOException e) {
            logger.warn("Could not delete the saved echoes in " + dir + ": " + e);
        }
    }

    private static void write(DataOutputStream out, Timeline timeline, LoopContext<?, ?> context) throws IOException {
        out.writeInt(MAGIC);
        out.writeInt(VERSION);

        out.writeLong(timeline.owner().getMostSignificantBits());
        out.writeLong(timeline.owner().getLeastSignificantBits());
        writeString(out, timeline.ownerName());
        writeNullable(out, timeline.profile(), context::encodeProfile);
        out.writeInt(timeline.loop());
        out.writeInt(timeline.startTick());

        out.writeInt(timeline.frames().size());
        for (Frame frame : timeline.frames()) {
            writeFrame(out, frame, context);
        }

        out.writeInt(timeline.voice().size());
        for (VoiceBurst burst : timeline.voice()) {
            out.writeInt(burst.startTick());
            out.writeInt(burst.frames().size());
            for (byte[] opus : burst.frames()) {
                out.writeInt(opus.length);
                out.write(opus);
            }
        }
    }

    private static Timeline read(DataInputStream in, LoopContext<?, ?> context) throws IOException {
        if (in.readInt() != MAGIC) {
            throw new IOException("not an echo file");
        }
        int version = in.readInt();
        if (version != VERSION) {
            throw new IOException("unknown version " + version);
        }

        UUID owner = new UUID(in.readLong(), in.readLong());
        String ownerName = readString(in);
        Object profile = readNullable(in, context::decodeProfile);
        int loop = in.readInt();
        int startTick = in.readInt();
        Timeline timeline = new Timeline(owner, ownerName, profile, loop, startTick);

        int frames = in.readInt();
        for (int i = 0; i < frames; i++) {
            timeline.frames().add(readFrame(in, context));
        }

        int bursts = in.readInt();
        for (int i = 0; i < bursts; i++) {
            VoiceBurst burst = new VoiceBurst(in.readInt());
            int count = in.readInt();
            for (int j = 0; j < count; j++) {
                byte[] opus = new byte[in.readInt()];
                in.readFully(opus);
                burst.frames().add(opus);
            }
            timeline.voice().add(burst);
        }
        return timeline;
    }

    private static void writeFrame(DataOutputStream out, Frame frame, LoopContext<?, ?> context) throws IOException {
        out.writeBoolean(frame.present());
        writeString(out, frame.world());
        out.writeDouble(frame.x());
        out.writeDouble(frame.y());
        out.writeDouble(frame.z());
        out.writeFloat(frame.yaw());
        out.writeFloat(frame.pitch());
        out.writeFloat(frame.headYaw());
        out.writeByte(frame.pose().ordinal());

        Equipment equipment = frame.equipment();
        out.writeBoolean(equipment != null);
        if (equipment != null) {
            for (Object slot : equipment.slots()) {
                writeNullable(out, slot, context::encodeItem);
            }
        }

        out.writeInt(frame.actions().size());
        for (TimelineAction action : frame.actions()) {
            writeAction(out, action, context);
        }
    }

    private static Frame readFrame(DataInputStream in, LoopContext<?, ?> context) throws IOException {
        boolean present = in.readBoolean();
        String world = readString(in);
        double x = in.readDouble();
        double y = in.readDouble();
        double z = in.readDouble();
        float yaw = in.readFloat();
        float pitch = in.readFloat();
        float headYaw = in.readFloat();
        EchoPose pose = EchoPose.values()[in.readByte()];

        Equipment equipment = null;
        if (in.readBoolean()) {
            equipment = new Equipment();
            for (int i = 0; i < Equipment.SIZE; i++) {
                equipment.slots()[i] = readNullable(in, context::decodeItem);
            }
        }

        int count = in.readInt();
        List<TimelineAction> actions = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            actions.add(readAction(in, context));
        }
        return new Frame(present, world, x, y, z, yaw, pitch, headYaw, pose, equipment, actions);
    }

    private static void writeAction(DataOutputStream out, TimelineAction action, LoopContext<?, ?> context) throws IOException {
        switch (action) {
            case TimelineAction.Swing swing -> {
                out.writeByte(0);
                out.writeBoolean(swing.offHand());
            }
            case TimelineAction.BlockBreak breakAction -> {
                out.writeByte(1);
                writePos(out, breakAction.pos());
                writeNullable(out, breakAction.before(), context::encodeBlock);
                writeNullable(out, breakAction.tool(), context::encodeItem);
                out.writeBoolean(breakAction.drops());
            }
            case TimelineAction.BlockChange change -> {
                out.writeByte(2);
                writePos(out, change.pos());
                writeNullable(out, change.before(), context::encodeBlock);
                writeNullable(out, change.after(), context::encodeBlock);
            }
            case TimelineAction.ItemDrop drop -> {
                out.writeByte(3);
                writeNullable(out, drop.stack(), context::encodeItem);
                out.writeDouble(drop.x());
                out.writeDouble(drop.y());
                out.writeDouble(drop.z());
                out.writeDouble(drop.vx());
                out.writeDouble(drop.vy());
                out.writeDouble(drop.vz());
            }
            case TimelineAction.ItemPickup pickup -> {
                out.writeByte(4);
                writeNullable(out, pickup.stack(), context::encodeItem);
                out.writeInt(pickup.count());
            }
            case TimelineAction.Hurt ignored -> out.writeByte(5);
            case TimelineAction.Death death -> {
                out.writeByte(6);
                out.writeInt(death.drops().size());
                for (Object drop : death.drops()) {
                    writeNullable(out, drop, context::encodeItem);
                }
            }
            case TimelineAction.Chat chat -> {
                out.writeByte(7);
                writeString(out, chat.message());
            }
            case TimelineAction.Announcement announcement -> {
                out.writeByte(8);
                writeString(out, context.encodeText(announcement.message()));
            }
        }
    }

    private static TimelineAction readAction(DataInputStream in, LoopContext<?, ?> context) throws IOException {
        int type = in.readByte();
        return switch (type) {
            case 0 -> new TimelineAction.Swing(in.readBoolean());
            case 1 -> {
                BlockPos pos = readPos(in);
                Object before = readNullable(in, encoded -> context.decodeBlock(pos, encoded));
                yield new TimelineAction.BlockBreak(pos, before, readNullable(in, context::decodeItem), in.readBoolean());
            }
            case 2 -> {
                BlockPos pos = readPos(in);
                Object before = readNullable(in, encoded -> context.decodeBlock(pos, encoded));
                yield new TimelineAction.BlockChange(pos, before, readNullable(in, encoded -> context.decodeBlock(pos, encoded)));
            }
            case 3 -> new TimelineAction.ItemDrop(readNullable(in, context::decodeItem),
                    in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble());
            case 4 -> new TimelineAction.ItemPickup(readNullable(in, context::decodeItem), in.readInt());
            case 5 -> new TimelineAction.Hurt();
            case 6 -> {
                int count = in.readInt();
                List<Object> drops = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    drops.add(readNullable(in, context::decodeItem));
                }
                yield new TimelineAction.Death(drops);
            }
            case 7 -> new TimelineAction.Chat(readString(in));
            case 8 -> new TimelineAction.Announcement(context.decodeText(readString(in)));
            default -> throw new IOException("unknown action " + type);
        };
    }

    private static void writePos(DataOutputStream out, BlockPos pos) throws IOException {
        writeString(out, pos.world());
        out.writeInt(pos.x());
        out.writeInt(pos.y());
        out.writeInt(pos.z());
    }

    private static BlockPos readPos(DataInputStream in) throws IOException {
        return new BlockPos(readString(in), in.readInt(), in.readInt(), in.readInt());
    }

    private static void writeNullable(DataOutputStream out, Object value, Function<Object, String> encoder) throws IOException {
        out.writeBoolean(value != null);
        if (value != null) {
            writeString(out, encoder.apply(value));
        }
    }

    private static Object readNullable(DataInputStream in, Function<String, Object> decoder) throws IOException {
        return in.readBoolean() ? decoder.apply(readString(in)) : null;
    }

    /** No 64 KB limit, unlike writeUTF */
    private static void writeString(DataOutputStream out, String value) throws IOException {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in) throws IOException {
        byte[] bytes = new byte[in.readInt()];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
