package me.zimzaza4.geyserutils.common.manager;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.MapperConfig;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.jsontype.PolymorphicTypeValidator;
import com.fasterxml.jackson.databind.module.SimpleModule;
import me.zimzaza4.geyserutils.common.packet.CustomPayloadPacket;
import me.zimzaza4.geyserutils.common.packet.EntityIdsRequestPacket;
import me.zimzaza4.geyserutils.common.packet.EntityIdsResponsePacket;
import me.zimzaza4.geyserutils.common.packet.NpcFormResponseCustomPayloadPacket;

import java.io.IOException;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

public class PacketManager {

    private static final Set<String> ALLOWED_TYPES = Set.of(
            // Packet subclasses (including EC-specific packets)
            "me.zimzaza4.geyserutils.common.packet.AnimateEntityCustomPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.BundlePacket",
            "me.zimzaza4.geyserutils.common.packet.CameraInstructionCustomPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.CameraLockCustomPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.CameraShakeCustomPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.CustomEntityDataPacket",
            "me.zimzaza4.geyserutils.common.packet.CustomEntityPacket",
            "me.zimzaza4.geyserutils.common.packet.CustomParticleEffectPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.CustomSkinPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.EntityIdsRequestPacket",
            "me.zimzaza4.geyserutils.common.packet.EntityIdsResponsePacket",
            "me.zimzaza4.geyserutils.common.packet.EntityPropertyPacket",
            "me.zimzaza4.geyserutils.common.packet.EntityPropertyRegisterPacket",
            "me.zimzaza4.geyserutils.common.packet.NpcDialogueFormDataCustomPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.NpcFormResponseCustomPayloadPacket",
            "me.zimzaza4.geyserutils.common.packet.ServerBreakStatePacket",
            "me.zimzaza4.geyserutils.common.packet.ServerBreakTracePacket",
            // Domain types
            "me.zimzaza4.geyserutils.common.camera.instruction.ClearInstruction",
            "me.zimzaza4.geyserutils.common.camera.instruction.FadeInstruction",
            "me.zimzaza4.geyserutils.common.camera.instruction.SetInstruction",
            "me.zimzaza4.geyserutils.common.camera.data.CameraPreset",
            "me.zimzaza4.geyserutils.common.camera.data.Color",
            "me.zimzaza4.geyserutils.common.camera.data.Ease",
            "me.zimzaza4.geyserutils.common.camera.data.EaseType",
            "me.zimzaza4.geyserutils.common.camera.data.Rot",
            "me.zimzaza4.geyserutils.common.camera.data.Time",
            "me.zimzaza4.geyserutils.common.form.element.NpcDialogueButton",
            "me.zimzaza4.geyserutils.common.form.element.NpcDialogueButton$ButtonMode",
            "me.zimzaza4.geyserutils.common.particle.CustomParticle",
            "me.zimzaza4.geyserutils.common.util.Pos",
            // Allowed JDK value, primitive array, and list types for wire compatibility
            "java.lang.Boolean",
            "java.lang.Integer",
            "java.lang.Float",
            "java.lang.String",
            "java.lang.Class",
            "[I",
            "[J",
            "java.util.ArrayList",
            "java.util.LinkedList",
            "java.util.Arrays$ArrayList",
            "java.util.Collections$EmptyList",
            "java.util.Collections$SingletonList",
            "java.util.Collections$UnmodifiableList",
            "java.util.Collections$UnmodifiableRandomAccessList",
            "java.util.ImmutableCollections$List0",
            "java.util.ImmutableCollections$List12",
            "java.util.ImmutableCollections$ListN"
    );

    private static final Map<String, Class<?>> ALLOWED_PROPERTY_CLASSES = Map.of(
            Boolean.class.getName(), Boolean.class,
            Float.class.getName(), Float.class,
            Integer.class.getName(), Integer.class
    );

    private static final String NPC_FORM_RESPONSE_CLASS = NpcFormResponseCustomPayloadPacket.class.getName();
    private static final String ENTITY_IDS_RESPONSE_CLASS = EntityIdsResponsePacket.class.getName();

    private static final int MAX_NESTING_DEPTH = 20;
    private static final int MAX_STRING_LENGTH = 1_000_000;

    private final ObjectMapper objectMapper;
    private final ObjectMapper plainMapper;

    public PacketManager() {
        JsonFactory jsonFactory = JsonFactory.builder()
                .streamReadConstraints(StreamReadConstraints.builder()
                        .maxNestingDepth(MAX_NESTING_DEPTH)
                        .maxStringLength(MAX_STRING_LENGTH)
                        .build())
                .build();

        PolymorphicTypeValidator ptv = new PolymorphicTypeValidator.Base() {
            @Override
            public Validity validateBaseType(MapperConfig<?> config, JavaType baseType) {
                // Always defer to concrete subtype validation before class loading.
                return Validity.INDETERMINATE;
            }

            @Override
            public Validity validateSubClassName(MapperConfig<?> config, JavaType baseType, String subClassName) {
                return ALLOWED_TYPES.contains(subClassName) ? Validity.ALLOWED : Validity.DENIED;
            }

            @Override
            public Validity validateSubType(MapperConfig<?> config, JavaType baseType, JavaType subType) {
                return ALLOWED_TYPES.contains(subType.getRawClass().getName()) ? Validity.ALLOWED : Validity.DENIED;
            }
        };

        SimpleModule restrictedClassModule = new SimpleModule();
        restrictedClassModule.addDeserializer(Class.class, new JsonDeserializer<Class<?>>() {
            @Override
            public Class<?> deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
                String name = p.getValueAsString();
                Class<?> allowed = name == null ? null : ALLOWED_PROPERTY_CLASSES.get(name);
                if (allowed == null) {
                    throw InvalidFormatException.from(p, "Disallowed property class type", name, Class.class);
                }
                return allowed;
            }
        });

        objectMapper = new ObjectMapper(jsonFactory);
        objectMapper.registerModule(restrictedClassModule);
        objectMapper.activateDefaultTyping(ptv, ObjectMapper.DefaultTyping.EVERYTHING, JsonTypeInfo.As.PROPERTY);
        objectMapper.setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY);
        // A2: tolerate unknown properties so a newer sender's extra fields (e.g. a future particle
        // attribute) never crash an older receiver's decode — forward-compatible wire evolution.
        objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        plainMapper = new ObjectMapper(jsonFactory);
    }

    public byte[] encodePacket(CustomPayloadPacket packet) {
        try {
            return objectMapper.writeValueAsBytes(packet);
        } catch (JsonProcessingException e) {
            throw new RuntimeException(e);
        }
    }

    public CustomPayloadPacket decodePacket(byte[] bytes) {
        try {
            return objectMapper.readValue(bytes, CustomPayloadPacket.class);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Strictly decodes an incoming client-to-Spigot packet without polymorphic typing.
     * Only {@link NpcFormResponseCustomPayloadPacket} and {@link EntityIdsResponsePacket}
     * are accepted. Returns {@code null} for any malformed, oversized, or unexpected payload.
     */
    public CustomPayloadPacket decodeClientPacket(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            JsonNode root = plainMapper.readTree(bytes);
            if (root == null || !root.isObject()) {
                return null;
            }
            JsonNode classNode = root.get("@class");
            if (classNode == null || !classNode.isTextual()) {
                return null;
            }
            String className = classNode.asText();
            if (NPC_FORM_RESPONSE_CLASS.equals(className)) {
                return parseNpcFormResponse(root);
            }
            if (ENTITY_IDS_RESPONSE_CLASS.equals(className)) {
                return parseEntityIdsResponse(root);
            }
            return null;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Strictly decodes an incoming {@link NpcFormResponseCustomPayloadPacket} without
     * polymorphic typing. Accepts optional {@code @class} matching this exact class.
     */
    public NpcFormResponseCustomPayloadPacket decodeNpcFormResponse(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            JsonNode root = plainMapper.readTree(bytes);
            if (root == null || !root.isObject()) {
                return null;
            }
            JsonNode classNode = root.get("@class");
            if (classNode != null && (!classNode.isTextual() || !NPC_FORM_RESPONSE_CLASS.equals(classNode.asText()))) {
                return null;
            }
            return parseNpcFormResponse(root);
        } catch (IOException e) {
            return null;
        }
    }

    private static NpcFormResponseCustomPayloadPacket parseNpcFormResponse(JsonNode root) {
        Iterator<String> fieldNames = root.fieldNames();
        while (fieldNames.hasNext()) {
            String field = fieldNames.next();
            if (!"@class".equals(field) && !"formId".equals(field) && !"buttonId".equals(field)) {
                return null;
            }
        }
        JsonNode formIdNode = root.get("formId");
        if (formIdNode == null || !formIdNode.isTextual()) {
            return null;
        }
        JsonNode buttonIdNode = root.get("buttonId");
        if (buttonIdNode == null || !buttonIdNode.isIntegralNumber() || !buttonIdNode.canConvertToInt()) {
            return null;
        }
        return new NpcFormResponseCustomPayloadPacket(formIdNode.asText(), buttonIdNode.asInt());
    }

    private static EntityIdsResponsePacket parseEntityIdsResponse(JsonNode root) {
        Iterator<String> fieldNames = root.fieldNames();
        while (fieldNames.hasNext()) {
            String field = fieldNames.next();
            if (!"@class".equals(field) && !"requestId".equals(field)
                    && !"javaIds".equals(field) && !"bedrockIds".equals(field) && !"missingIds".equals(field)) {
                return null;
            }
        }
        JsonNode requestIdNode = root.get("requestId");
        if (requestIdNode == null || !requestIdNode.isIntegralNumber() || !requestIdNode.canConvertToLong()) {
            return null;
        }
        int[] javaIds = parseIntArray(root.get("javaIds"), EntityIdsRequestPacket.MAX_ENTITIES);
        long[] bedrockIds = parseLongArray(root.get("bedrockIds"), EntityIdsRequestPacket.MAX_ENTITIES);
        int[] missingIds = parseIntArray(root.get("missingIds"), EntityIdsRequestPacket.MAX_ENTITIES);
        if (javaIds == null || bedrockIds == null || missingIds == null) {
            return null;
        }
        return new EntityIdsResponsePacket(requestIdNode.asLong(), javaIds, bedrockIds, missingIds);
    }

    private static JsonNode unwrapTypedArray(JsonNode node, String expectedType) {
        if (node == null || !node.isArray()) {
            return null;
        }
        // Jackson DefaultTyping.EVERYTHING encodes primitive arrays as ["[I", [...]] / ["[J", [...]]
        if (node.size() == 2 && node.get(0).isTextual() && expectedType.equals(node.get(0).asText()) && node.get(1).isArray()) {
            return node.get(1);
        }
        return node;
    }

    private static int[] parseIntArray(JsonNode node, int maxLength) {
        JsonNode array = unwrapTypedArray(node, "[I");
        if (array == null || array.size() > maxLength) {
            return null;
        }
        int[] result = new int[array.size()];
        for (int i = 0; i < array.size(); i++) {
            JsonNode item = array.get(i);
            if (item == null || !item.isIntegralNumber() || !item.canConvertToInt()) {
                return null;
            }
            result[i] = item.asInt();
        }
        return result;
    }

    private static long[] parseLongArray(JsonNode node, int maxLength) {
        JsonNode array = unwrapTypedArray(node, "[J");
        if (array == null || array.size() > maxLength) {
            return null;
        }
        long[] result = new long[array.size()];
        for (int i = 0; i < array.size(); i++) {
            JsonNode item = array.get(i);
            if (item == null || !item.isIntegralNumber() || !item.canConvertToLong()) {
                return null;
            }
            result[i] = item.asLong();
        }
        return result;
    }
}
