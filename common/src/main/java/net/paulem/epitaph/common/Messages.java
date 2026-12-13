package net.paulem.epitaph.common;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public final class Messages {
    private static final String ENGLISH = "en_us";
    private static final Pattern LOCALE = Pattern.compile("[a-z]{2,4}_[a-z0-9]{2,8}");

    private static final Map<String, Map<String, String>> CACHE = new ConcurrentHashMap<>();

    private Messages() {
    }

    public static String get(String locale, String key, Object... args) {
        String id = "epitaph." + key;
        String text = texts(normalize(locale)).get(id);
        if (text == null) {
            text = texts(ENGLISH).getOrDefault(id, key);
        }
        return args.length == 0 ? text : String.format(text, args);
    }

    /** Client input, ends up in a path: validated */
    private static String normalize(String locale) {
        if (locale == null) {
            return ENGLISH;
        }
        String code = locale.toLowerCase(Locale.ROOT).replace('-', '_');
        return !LOCALE.matcher(code).matches() || code.startsWith("en_") ? ENGLISH : code;
    }

    /** fr_ca -> fr_fr */
    private static Map<String, String> texts(String locale) {
        return CACHE.computeIfAbsent(locale, code -> {
            Map<String, String> texts = read(code);
            if (texts != null) {
                return texts;
            }
            String language = code.substring(0, code.indexOf('_'));
            Map<String, String> main = read(language + "_" + language);
            return main != null ? main : Map.of();
        });
    }

    private static Map<String, String> read(String locale) {
        try (InputStream in = Messages.class.getResourceAsStream("/assets/epitaph/lang/" + locale + ".json")) {
            if (in == null) {
                return null;
            }
            return new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), new TypeToken<Map<String, String>>() {
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
