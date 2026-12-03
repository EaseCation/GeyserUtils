package me.zimzaza4.geyserutils.common.packet;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.zimzaza4.geyserutils.common.util.Pos;

/**
 * Announces that the next spawn of {@code entityId} should use the custom definition {@code identifier}.
 * <p>
 * {@code seatOffset} (optional) is the Bedrock rider seat position used while this entity rides another
 * one; it replaces the offset Geyser computes. It is left out of the JSON when null, so packets without
 * it are byte-identical to older versions, and older extensions ignore the unknown field.
 */
@Setter
@Getter
@AllArgsConstructor
@NoArgsConstructor
public class CustomEntityPacket extends CustomPayloadPacket {
    private int entityId;
    private String identifier;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Pos seatOffset;

    public CustomEntityPacket(int entityId, String identifier) {
        this(entityId, identifier, null);
    }
}
