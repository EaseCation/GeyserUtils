package me.zimzaza4.geyserutils.geyser;

import org.geysermc.geyser.entity.properties.GeyserEntityProperties;
import org.geysermc.geyser.entity.properties.GeyserEntityPropertyManager;
import org.geysermc.geyser.entity.properties.type.BooleanProperty;
import org.geysermc.geyser.entity.properties.type.FloatProperty;
import org.geysermc.geyser.entity.properties.type.IntProperty;
import org.geysermc.geyser.entity.properties.type.PropertyType;
import org.geysermc.geyser.entity.properties.type.StringEnumProperty;
import org.geysermc.geyser.entity.type.Entity;

/**
 * Applies an {@code EntityPropertyPacket} value to an entity, using the property as it was registered
 * for the entity's type (custom definitions and, through GeyserDefineEntityPropertiesEvent, the player).
 */
final class EntityPropertyUpdates {
    private EntityPropertyUpdates() { }

    /**
     * Stages the value in the entity's property manager. Returns false, changing nothing, when the
     * entity type has no such registered property or the value does not fit its type; the caller sends
     * staged values with {@link Entity#updateBedrockEntityProperties()}.
     */
    static boolean stage(Entity entity, String identifier, Object value) {
        GeyserEntityPropertyManager manager = entity.getPropertyManager();
        if (manager == null || identifier == null || value == null) return false;
        GeyserEntityProperties registered = entity.getDefinition().registeredProperties();
        int index = registered.getPropertyIndex(identifier);
        if (index < 0) return false;
        PropertyType<?, ?> type = registered.getProperties().get(index);
        Object converted = convert(type, value);
        if (converted == null) return false;
        @SuppressWarnings("unchecked")
        PropertyType<Object, ?> target = (PropertyType<Object, ?>) type;
        target.apply(manager, converted);
        return true;
    }

    private static Object convert(PropertyType<?, ?> type, Object value) {
        // Bool and int are both int properties on the wire; the old handler accepted either for both.
        if (type instanceof BooleanProperty) {
            if (value instanceof Boolean) return value;
            return value instanceof Integer i && (i == 0 || i == 1) ? i == 1 : null;
        }
        if (type instanceof IntProperty property) {
            if (value instanceof Boolean b) value = b ? 1 : 0;
            if (!(value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte)) return null;
            long v = ((Number) value).longValue();
            return v < property.min() || v > property.max() ? null : (int) v;
        }
        if (type instanceof FloatProperty property) {
            if (!(value instanceof Number number)) return null;
            float v = number.floatValue();
            return Float.isNaN(v) || v < property.min() || v > property.max() ? null : v;
        }
        if (type instanceof StringEnumProperty property) {
            return value instanceof String s && property.values().contains(s) ? s : null;
        }
        return null;
    }
}
