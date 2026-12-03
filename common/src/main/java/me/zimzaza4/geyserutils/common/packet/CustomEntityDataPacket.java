package me.zimzaza4.geyserutils.common.packet;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import me.zimzaza4.geyserutils.common.util.Pos;

/**
 * Changes data of an already spawned entity; null fields are left unchanged.
 * <p>
 * {@code seatOffset} sets the Bedrock rider seat position (see {@link CustomEntityPacket}); it is
 * omitted from the JSON when null so older extensions never see it unless it is used.
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
public class CustomEntityDataPacket extends CustomPayloadPacket {
    private int entityId;
    private Float height;
    private Float width;
    private Float scale;
    private Integer color;
    private Integer variant;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private Pos seatOffset;

    public CustomEntityDataPacket(int entityId, Float height, Float width, Float scale, Integer color, Integer variant) {
        this(entityId, height, width, scale, color, variant, null);
    }
}
