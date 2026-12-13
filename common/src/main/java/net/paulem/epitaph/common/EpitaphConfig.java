package net.paulem.epitaph.common;

import net.paulem.epitaph.common.wrapper.LoggerWrapper;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class EpitaphConfig {
    private static final String STRAY_PICKUP = "echo-stray-pickup";

    private final Path file;
    private final LoggerWrapper logger;
    private boolean strayPickup = EpitaphSettings.DEFAULT_STRAY_PICKUP;

    /** null = memory only */
    public EpitaphConfig(Path file, LoggerWrapper logger) {
        this.file = file;
        this.logger = logger;
        load();
    }

    public boolean strayPickup() {
        return strayPickup;
    }

    public void setStrayPickup(boolean strayPickup) {
        this.strayPickup = strayPickup;
        save();
    }

    private void load() {
        if (file == null || !Files.exists(file)) {
            save();
            return;
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
        } catch (IOException e) {
            logger.warn("Could not read " + file + ", using the defaults: " + e);
            return;
        }
        strayPickup = Boolean.parseBoolean(properties.getProperty(STRAY_PICKUP, String.valueOf(strayPickup)));
    }

    private void save() {
        if (file == null) {
            return;
        }
        Properties properties = new Properties();
        properties.setProperty(STRAY_PICKUP, String.valueOf(strayPickup));
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                properties.store(writer, "Epitaph");
            }
        } catch (IOException e) {
            logger.warn("Could not save " + file + ": " + e);
        }
    }
}
