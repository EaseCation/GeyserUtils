package me.zimzaza4.geyserutils.geyser;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * {@code custom-entities.json} in the extension data folder: custom entity identifiers registered at
 * startup and extra properties registered on {@code minecraft:player}. Invalid entries are skipped with
 * a warning; an unreadable file falls back to the copy bundled in the jar.
 */
public final class CustomEntityConfig {
    public static final String FILE_NAME = "custom-entities.json";

    /** Same rule Geyser applies to property names; entity identifiers must also be namespaced. */
    private static final Pattern IDENTIFIER = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final Pattern PROPERTY = Pattern.compile("^[a-z0-9_.:-]*:[a-z0-9_.:-]*$");
    /** Geyser rejects more than 32 properties per entity type (custom and vanilla together). */
    static final int MAX_PROPERTIES = 32;

    public enum PropertyKind { BOOL, INT, FLOAT }

    /** A property to register on the player; min/max are ignored for booleans. */
    public record PlayerProperty(String identifier, PropertyKind kind, Number min, Number max, Object defaultValue) { }

    private final List<String> entities;
    private final List<PlayerProperty> playerProperties;

    CustomEntityConfig(List<String> entities, List<PlayerProperty> playerProperties) {
        this.entities = Collections.unmodifiableList(entities);
        this.playerProperties = Collections.unmodifiableList(playerProperties);
    }

    public List<String> entities() {
        return entities;
    }

    public List<PlayerProperty> playerProperties() {
        return playerProperties;
    }

    static ObjectMapper mapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(JsonParser.Feature.ALLOW_COMMENTS, true);
        mapper.configure(JsonParser.Feature.ALLOW_TRAILING_COMMA, true);
        return mapper;
    }

    /** Parses the config; structural problems throw, bad entries are reported to {@code warn} and skipped. */
    public static CustomEntityConfig parse(InputStream in, Consumer<String> warn) throws IOException {
        JsonNode root = mapper().readTree(in);
        if (root == null || !root.isObject()) throw new IOException("top level must be a JSON object");

        Set<String> entities = new LinkedHashSet<>();
        JsonNode list = root.path("entities");
        if (!list.isMissingNode() && !list.isArray()) throw new IOException("'entities' must be an array");
        for (JsonNode node : list) {
            String id = node.isTextual() ? node.asText().trim() : null;
            if (id == null || !IDENTIFIER.matcher(id).matches()) {
                warn.accept("Skipping invalid entity identifier " + node);
            } else if (!entities.add(id)) {
                warn.accept("Skipping duplicate entity identifier " + id);
            }
        }

        Map<String, PlayerProperty> properties = new LinkedHashMap<>();
        JsonNode props = root.path("playerProperties");
        if (!props.isMissingNode() && !props.isArray()) throw new IOException("'playerProperties' must be an array");
        for (JsonNode node : props) {
            PlayerProperty property = parseProperty(node, warn);
            if (property == null) continue;
            if (properties.containsKey(property.identifier())) {
                warn.accept("Skipping duplicate player property " + property.identifier());
            } else if (properties.size() >= MAX_PROPERTIES) {
                warn.accept("Skipping player property " + property.identifier() + ": more than " + MAX_PROPERTIES);
            } else {
                properties.put(property.identifier(), property);
            }
        }
        return new CustomEntityConfig(new ArrayList<>(entities), new ArrayList<>(properties.values()));
    }

    private static PlayerProperty parseProperty(JsonNode node, Consumer<String> warn) {
        String id = node.isTextual() ? node.asText().trim() : node.path("identifier").asText("").trim();
        if (id.isEmpty() || !PROPERTY.matcher(id).matches() || id.startsWith("minecraft:")) {
            warn.accept("Skipping invalid player property " + node);
            return null;
        }
        String type = node.isTextual() ? "bool" : node.path("type").asText("bool").toLowerCase(Locale.ROOT);
        JsonNode def = node.path("default");
        switch (type) {
            case "bool", "boolean" -> {
                if (!def.isMissingNode() && !def.isBoolean()) {
                    warn.accept("Skipping player property " + id + ": default must be true or false");
                    return null;
                }
                return new PlayerProperty(id, PropertyKind.BOOL, null, null, def.asBoolean(false));
            }
            case "int", "integer" -> {
                if (!node.path("min").isInt() || !node.path("max").isInt() || (!def.isMissingNode() && !def.isInt())) {
                    warn.accept("Skipping player property " + id + ": int needs integer min, max (and default)");
                    return null;
                }
                int min = node.path("min").asInt(), max = node.path("max").asInt();
                int value = def.isMissingNode() ? min : def.asInt();
                if (min > max || value < min || value > max) {
                    warn.accept("Skipping player property " + id + ": need min <= default <= max");
                    return null;
                }
                return new PlayerProperty(id, PropertyKind.INT, min, max, value);
            }
            case "float" -> {
                if (!node.path("min").isNumber() || !node.path("max").isNumber() || (!def.isMissingNode() && !def.isNumber())) {
                    warn.accept("Skipping player property " + id + ": float needs numeric min, max (and default)");
                    return null;
                }
                float min = (float) node.path("min").asDouble(), max = (float) node.path("max").asDouble();
                float value = def.isMissingNode() ? min : (float) def.asDouble();
                if (min > max || value < min || value > max) {
                    warn.accept("Skipping player property " + id + ": need min <= default <= max");
                    return null;
                }
                return new PlayerProperty(id, PropertyKind.FLOAT, min, max, value);
            }
            default -> {
                warn.accept("Skipping player property " + id + ": unknown type " + type);
                return null;
            }
        }
    }

    /**
     * Loads {@code dataFolder/custom-entities.json}, writing the bundled default there first when the
     * file does not exist. When the file cannot be read or parsed the bundled default is used.
     */
    public static CustomEntityConfig load(Path dataFolder, Consumer<String> info, Consumer<String> warn) {
        Path file = dataFolder.resolve(FILE_NAME);
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(dataFolder);
                try (InputStream bundled = bundled()) {
                    Files.copy(bundled, file);
                }
                info.accept("Wrote default " + FILE_NAME);
            }
            try (InputStream in = Files.newInputStream(file)) {
                return parse(in, warn);
            }
        } catch (IOException | RuntimeException e) {
            warn.accept("Cannot load " + file + " (" + e.getMessage() + "); using the bundled default");
            try (InputStream bundled = bundled()) {
                return parse(bundled, warn);
            } catch (IOException | RuntimeException e2) {
                warn.accept("Bundled " + FILE_NAME + " is unreadable (" + e2.getMessage() + "); registering nothing");
                return new CustomEntityConfig(List.of(), List.of());
            }
        }
    }

    static InputStream bundled() throws IOException {
        InputStream in = CustomEntityConfig.class.getClassLoader().getResourceAsStream(FILE_NAME);
        if (in == null) throw new IOException(FILE_NAME + " missing from the jar");
        return in;
    }
}
