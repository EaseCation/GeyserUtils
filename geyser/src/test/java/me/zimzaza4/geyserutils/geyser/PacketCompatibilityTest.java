package me.zimzaza4.geyserutils.geyser;

import me.zimzaza4.geyserutils.common.manager.PacketManager;
import me.zimzaza4.geyserutils.common.packet.CustomEntityDataPacket;
import me.zimzaza4.geyserutils.common.packet.CustomEntityPacket;
import me.zimzaza4.geyserutils.common.packet.EntityPropertyPacket;
import me.zimzaza4.geyserutils.common.util.Pos;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Wire format of the packets this branch extends; the codec is shared by the plugin and the extension. */
class PacketCompatibilityTest {
    private final PacketManager codec = new PacketManager();

    private String json(Object packet) {
        return new String(codec.encodePacket((me.zimzaza4.geyserutils.common.packet.CustomPayloadPacket) packet), StandardCharsets.UTF_8);
    }

    @Test void customEntityWithoutSeatOffsetKeepsTheOldBytes() {
        String json = json(new CustomEntityPacket(42, "easecation:pet_crab"));
        assertEquals("{\"@class\":\"me.zimzaza4.geyserutils.common.packet.CustomEntityPacket\",\"entityId\":42,"
                + "\"identifier\":\"easecation:pet_crab\"}", json);
        CustomEntityPacket decoded = (CustomEntityPacket) codec.decodePacket(json.getBytes(StandardCharsets.UTF_8));
        assertEquals(42, decoded.getEntityId());
        assertEquals("easecation:pet_crab", decoded.getIdentifier());
        assertNull(decoded.getSeatOffset());
    }

    @Test void customEntitySeatOffsetRoundTrips() {
        byte[] bytes = codec.encodePacket(new CustomEntityPacket(7, "easecation:ornament_wings_angel", new Pos(0, 1.25f, -0.5f)));
        CustomEntityPacket decoded = (CustomEntityPacket) codec.decodePacket(bytes);
        assertEquals("easecation:ornament_wings_angel", decoded.getIdentifier());
        assertEquals(new Pos(0, 1.25f, -0.5f), decoded.getSeatOffset());
    }

    @Test void entityDataSeatOffsetRoundTripsAndIsOmittedWhenUnused() {
        CustomEntityDataPacket scale = new CustomEntityDataPacket();
        scale.setEntityId(3);
        scale.setScale(2f);
        assertFalse(json(scale).contains("seatOffset"));

        CustomEntityDataPacket seat = new CustomEntityDataPacket();
        seat.setEntityId(3);
        seat.setSeatOffset(new Pos(0.1f, 2f, 0));
        CustomEntityDataPacket decoded = (CustomEntityDataPacket) codec.decodePacket(codec.encodePacket(seat));
        assertEquals(new Pos(0.1f, 2f, 0), decoded.getSeatOffset());
        assertNull(decoded.getScale());
        assertNull(decoded.getHeight());
    }

    /** What an extension built before this change sees: the same codec with a field it does not know. */
    @Test void unknownFieldsAreIgnoredByTheDecoder() {
        String json = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.CustomEntityPacket\",\"entityId\":5,"
                + "\"identifier\":\"a:b\",\"futureField\":{\"@class\":\"me.zimzaza4.geyserutils.common.util.Pos\",\"x\":1.0,\"y\":2.0,\"z\":3.0}}";
        CustomEntityPacket decoded = (CustomEntityPacket) codec.decodePacket(json.getBytes(StandardCharsets.UTF_8));
        assertEquals(5, decoded.getEntityId());
        assertEquals("a:b", decoded.getIdentifier());
    }

    @Test void propertyValuesKeepTheirJavaType() {
        for (Object value : new Object[]{true, 3, 1.5f}) {
            EntityPropertyPacket<Object> packet = new EntityPropertyPacket<>(9, "easecation:custom", value);
            EntityPropertyPacket<?> decoded = (EntityPropertyPacket<?>) codec.decodePacket(codec.encodePacket(packet));
            assertEquals(9, decoded.getEntityId());
            assertEquals("easecation:custom", decoded.getIdentifier());
            assertEquals(value, decoded.getValue());
        }
    }
}
