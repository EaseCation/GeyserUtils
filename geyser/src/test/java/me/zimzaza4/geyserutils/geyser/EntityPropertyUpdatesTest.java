package me.zimzaza4.geyserutils.geyser;

import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.entity.FloatEntityProperty;
import org.cloudburstmc.protocol.bedrock.data.entity.IntEntityProperty;
import org.geysermc.geyser.impl.IdentifierImpl;
import org.geysermc.geyser.entity.EntityDefinition;
import org.geysermc.geyser.entity.properties.GeyserEntityProperties;
import org.geysermc.geyser.entity.properties.type.BooleanProperty;
import org.geysermc.geyser.entity.properties.type.FloatProperty;
import org.geysermc.geyser.entity.properties.type.IntProperty;
import org.geysermc.geyser.entity.properties.type.PropertyType;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.session.GeyserSession;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EntityPropertyUpdatesTest {
    private static IdentifierImpl id(String identifier) {
        String[] parts = identifier.split(":");
        return IdentifierImpl.of(parts[0], parts[1]);
    }

    /** Stands in for the registry-backed GeyserEntityProperties.add, which needs a running Geyser. */
    private static GeyserEntityProperties registered(PropertyType<?, ?>... types) {
        GeyserEntityProperties properties = mock(GeyserEntityProperties.class);
        List<PropertyType<?, ?>> list = List.of(types);
        when(properties.getProperties()).thenReturn(list);
        when(properties.isEmpty()).thenReturn(false);
        when(properties.getPropertyIndex(anyString())).thenAnswer(call -> {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).identifier().toString().equals(call.getArgument(0))) return i;
            }
            return -1;
        });
        return properties;
    }

    private static Entity entity(GeyserEntityProperties properties) {
        EntityDefinition<Entity> definition = new EntityDefinition<>(null, null, "minecraft:player", .6f, 1.8f, 1.62f,
                properties, List.of());
        return new Entity(mock(GeyserSession.class), 1, 2L, UUID.randomUUID(), definition, Vector3f.ZERO, Vector3f.ZERO, 0, 0, 0);
    }

    private static List<IntEntityProperty> staged(Entity entity) {
        List<IntEntityProperty> ints = new ArrayList<>();
        entity.getPropertyManager().applyIntProperties(ints);
        return ints;
    }

    @Test void updatesOnlyRegisteredPropertiesByTheirRegisteredIndex() {
        GeyserEntityProperties properties = registered(
                new BooleanProperty(id("easecation:custom"), false),
                new BooleanProperty(id("easecation:custom_spectator"), false),
                new BooleanProperty(id("easecation:custom_armor_status"), false),
                new IntProperty(id("x:level"), 3, 0, 0),
                new FloatProperty(id("x:speed"), 2f, -1f, 0f));
        Entity player = entity(properties);
        staged(player); // drop the defaults staged at construction

        assertTrue(EntityPropertyUpdates.stage(player, "easecation:custom_armor_status", true));
        List<IntEntityProperty> ints = staged(player);
        assertEquals(1, ints.size());
        assertEquals(2, ints.get(0).getIndex());
        assertEquals(1, ints.get(0).getValue());

        // Unregistered names and values that do not fit the registered type change nothing (the old
        // handler sent them with index -1).
        assertFalse(EntityPropertyUpdates.stage(player, "easecation:defense", true));
        assertFalse(EntityPropertyUpdates.stage(player, "easecation:custom", "yes"));
        assertFalse(EntityPropertyUpdates.stage(player, "easecation:custom", 2));
        assertFalse(EntityPropertyUpdates.stage(player, "x:level", 4));
        assertFalse(EntityPropertyUpdates.stage(player, "x:speed", Float.NaN));
        assertFalse(EntityPropertyUpdates.stage(player, null, true));
        assertFalse(EntityPropertyUpdates.stage(player, "x:level", null));
        assertTrue(staged(player).isEmpty());

        // Bool and int stay interchangeable like before; floats are now supported.
        assertTrue(EntityPropertyUpdates.stage(player, "easecation:custom", 1));
        assertTrue(EntityPropertyUpdates.stage(player, "x:level", true));
        assertTrue(EntityPropertyUpdates.stage(player, "x:speed", 1.5f));
        ints = staged(player);
        assertEquals(2, ints.size());
        List<FloatEntityProperty> floats = new ArrayList<>();
        player.getPropertyManager().applyFloatProperties(floats);
        assertEquals(1, floats.size());
        assertEquals(4, floats.get(0).getIndex());
        assertEquals(1.5f, floats.get(0).getValue());
    }

    @Test void entitiesWithoutPropertiesAreIgnored() {
        Entity plain = entity(new GeyserEntityProperties());
        assertNull(plain.getPropertyManager());
        assertFalse(EntityPropertyUpdates.stage(plain, "easecation:custom", true));
    }
}
