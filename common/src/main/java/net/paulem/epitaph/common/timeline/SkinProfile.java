package net.paulem.epitaph.common.timeline;

import com.google.gson.Gson;

import java.util.List;
import java.util.UUID;

/** Saved form of a player profile */
public record SkinProfile(UUID id, String name, List<Property> properties) {
    public record Property(String name, String value, String signature) {
    }

    public String toJson() {
        return new Gson().toJson(this);
    }

    public static SkinProfile fromJson(String json) {
        return new Gson().fromJson(json, SkinProfile.class);
    }
}
