package me.zimzaza4.geyserutils.geyser;

import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.geysermc.geyser.entity.EntityDefinition;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.session.GeyserSession;

import java.util.UUID;

/**
 * Entity spawned with a custom definition announced by Paper. When Paper supplied a seat offset, that
 * offset is the rider seat position (Bedrock RIDER_SEAT_POSITION / SEAT_OFFSET) whenever the entity rides
 * something. Geyser recomputes the seat on every link change, vehicle bounding box change, pose change
 * or skin refresh by calling {@link #setRiderSeatPosition}, and gives custom definitions no passenger
 * offset of their own, so the override has to sit here rather than after one particular packet.
 */
public class CustomModelEntity extends Entity {
    private Vector3f seatOffset;

    public CustomModelEntity(GeyserSession session, int entityId, long geyserId, UUID uuid, EntityDefinition<?> definition,
                             Vector3f position, Vector3f motion, float yaw, float pitch, float headYaw, Vector3f seatOffset) {
        super(session, entityId, geyserId, uuid, definition, position, motion, yaw, pitch, headYaw);
        this.seatOffset = seatOffset;
    }

    public Vector3f getSeatOffset() {
        return seatOffset;
    }

    /**
     * Sets the fixed seat offset (null restores Geyser's computed one at the next recompute). When the
     * entity is riding, the new offset is staged in the metadata; the caller sends it with
     * {@link #updateBedrockMetadata()}.
     */
    public void setSeatOffset(Vector3f seatOffset) {
        this.seatOffset = seatOffset;
        if (seatOffset != null && getVehicle() != null) {
            dirtyMetadata.put(EntityDataTypes.SEAT_OFFSET, seatOffset);
        }
    }

    @Override
    public void setRiderSeatPosition(Vector3f position) {
        super.setRiderSeatPosition(seatOffset != null ? seatOffset : position);
    }
}
