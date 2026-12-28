package me.zimzaza4.geyserutils.geyser;

import me.zimzaza4.geyserutils.common.camera.data.CameraPreset;
import me.zimzaza4.geyserutils.common.camera.data.Color;
import me.zimzaza4.geyserutils.common.camera.data.Ease;
import me.zimzaza4.geyserutils.common.camera.data.EaseType;
import me.zimzaza4.geyserutils.common.camera.data.Rot;
import me.zimzaza4.geyserutils.common.camera.data.Time;
import me.zimzaza4.geyserutils.common.camera.instruction.ClearInstruction;
import me.zimzaza4.geyserutils.common.camera.instruction.FadeInstruction;
import me.zimzaza4.geyserutils.common.camera.instruction.SetInstruction;
import me.zimzaza4.geyserutils.common.form.element.NpcDialogueButton;
import me.zimzaza4.geyserutils.common.manager.PacketManager;
import me.zimzaza4.geyserutils.common.packet.*;
import me.zimzaza4.geyserutils.common.particle.CustomParticle;
import me.zimzaza4.geyserutils.common.util.Pos;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PacketManagerSecurityTest {

    static boolean markerConstructed = false;
    static String markerNote = null;
    static String markerSecret = null;
    static boolean evilClassInitialized = false;

    public static class Marker {
        private String secretField;

        public Marker() {
            markerConstructed = true;
        }

        public void setNote(String note) {
            markerNote = note;
        }

        public void setSecretField(String value) {
            this.secretField = value;
            markerSecret = value;
        }
    }

    public static class StaticInitEvil {
        static {
            evilClassInitialized = true;
        }
    }

    private PacketManager pm;

    @BeforeAll
    static void initPresets() {
        CameraPreset.load();
    }

    @BeforeEach
    void setUp() {
        pm = new PacketManager();
        markerConstructed = false;
        markerNote = null;
        markerSecret = null;
    }

    @Test
    void blocksArbitraryClassInEntityPropertyValue() {
        String poc = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityPropertyPacket\","
                + "\"entityId\":1,\"identifier\":\"x\","
                + "\"value\":{\"@class\":\"" + Marker.class.getName() + "\",\"note\":\"hi\",\"secretField\":\"pwn\"}}";
        assertThrows(RuntimeException.class, () -> pm.decodePacket(bytes(poc)));
        assertFalse(markerConstructed);
        assertNull(markerNote);
        assertNull(markerSecret);
    }

    @Test
    void blocksArbitraryClassAtTopLevelAndInsideBundle() {
        String topPoc = "{\"@class\":\"" + Marker.class.getName() + "\",\"note\":\"hi\"}";
        assertThrows(RuntimeException.class, () -> pm.decodePacket(bytes(topPoc)));

        String bundlePoc = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.BundlePacket\","
                + "\"packets\":[\"java.util.ArrayList\",[{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityPropertyPacket\","
                + "\"entityId\":1,\"identifier\":\"x\","
                + "\"value\":{\"@class\":\"" + Marker.class.getName() + "\",\"note\":\"hi\"}}]]}";
        assertThrows(RuntimeException.class, () -> pm.decodePacket(bytes(bundlePoc)));

        assertFalse(markerConstructed);
        assertNull(markerNote);
    }

    @Test
    void blocksArbitraryClassInEntityPropertyRegisterType() {
        String evilName = PacketManagerSecurityTest.class.getName() + "$StaticInitEvil";
        String plain = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityPropertyRegisterPacket\","
                + "\"entityId\":1,\"identifier\":\"test:prop\",\"type\":\"" + evilName + "\"}";
        String wrapped = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityPropertyRegisterPacket\","
                + "\"entityId\":1,\"identifier\":\"test:prop\",\"type\":[\"java.lang.Class\",\"" + evilName + "\"]}";

        assertThrows(RuntimeException.class, () -> pm.decodePacket(bytes(plain)));
        assertThrows(RuntimeException.class, () -> pm.decodePacket(bytes(wrapped)));
        assertFalse(evilClassInitialized);
    }

    @Test
    void clientDecoderAcceptsOnlyValidFormAndEntityIdResponses() {
        byte[] formBytes = pm.encodePacket(new NpcFormResponseCustomPayloadPacket("abc-123", 2));
        CustomPayloadPacket formDecoded = pm.decodeClientPacket(formBytes);
        assertInstanceOf(NpcFormResponseCustomPayloadPacket.class, formDecoded);
        assertEquals("abc-123", ((NpcFormResponseCustomPayloadPacket) formDecoded).getFormId());
        assertEquals(2, ((NpcFormResponseCustomPayloadPacket) formDecoded).getButtonId());

        NpcFormResponseCustomPayloadPacket plainForm = pm.decodeNpcFormResponse(bytes("{\"formId\":\"def-456\",\"buttonId\":-1}"));
        assertNotNull(plainForm);
        assertEquals("def-456", plainForm.getFormId());
        assertEquals(-1, plainForm.getButtonId());

        byte[] idsBytes = pm.encodePacket(new EntityIdsResponsePacket(9L, new int[]{1, 2}, new long[]{-10L, 20L}, new int[]{3}));
        CustomPayloadPacket idsDecoded = pm.decodeClientPacket(idsBytes);
        assertInstanceOf(EntityIdsResponsePacket.class, idsDecoded);
        EntityIdsResponsePacket er = (EntityIdsResponsePacket) idsDecoded;
        assertEquals(9L, er.getRequestId());
        assertArrayEquals(new int[]{1, 2}, er.getJavaIds());
        assertArrayEquals(new long[]{-10L, 20L}, er.getBedrockIds());
        assertArrayEquals(new int[]{3}, er.getMissingIds());

        String plainIds = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityIdsResponsePacket\","
                + "\"requestId\":10,\"javaIds\":[4],\"bedrockIds\":[-5],\"missingIds\":[]}";
        assertInstanceOf(EntityIdsResponsePacket.class, pm.decodeClientPacket(bytes(plainIds)));
    }

    @Test
    void clientDecoderSilentlyRejectsInvalidAndOversizedPayloads() {
        String markerPoc = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityPropertyPacket\","
                + "\"entityId\":1,\"identifier\":\"x\",\"value\":{\"@class\":\"" + Marker.class.getName() + "\",\"note\":\"hi\"}}";
        assertNull(pm.decodeClientPacket(bytes(markerPoc)));
        assertNull(pm.decodeNpcFormResponse(bytes(markerPoc)));
        assertFalse(markerConstructed);

        assertNull(pm.decodeClientPacket(bytes("not json")));
        assertNull(pm.decodeClientPacket(bytes("{\"@class\":\"me.zimzaza4.geyserutils.common.packet.CustomEntityPacket\",\"entityId\":1,\"identifier\":\"a:b\"}")));
        assertNull(pm.decodeClientPacket(bytes("{\"@class\":\"me.zimzaza4.geyserutils.common.packet.NpcFormResponseCustomPayloadPacket\",\"formId\":\"a\",\"buttonId\":0,\"extra\":1}")));
        assertNull(pm.decodeClientPacket(bytes("{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityIdsResponsePacket\",\"requestId\":1,\"javaIds\":[\"[J\",[1]],\"bedrockIds\":[2],\"missingIds\":[]}")));

        StringBuilder arr = new StringBuilder("[");
        for (int i = 0; i < 65; i++) {
            if (i > 0) arr.append(',');
            arr.append(i);
        }
        arr.append(']');
        String oversized = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.EntityIdsResponsePacket\","
                + "\"requestId\":1,\"javaIds\":[\"[I\"," + arr + "],\"bedrockIds\":[\"[J\"," + arr + "],\"missingIds\":[\"[I\",[]]}";
        assertNull(pm.decodeClientPacket(bytes(oversized)));
    }

    @Test
    void rejectsDeepJsonNesting() {
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 40; i++) deep.append("{\"a\":");
        deep.append('1');
        for (int i = 0; i < 40; i++) deep.append('}');

        assertThrows(RuntimeException.class, () -> pm.decodePacket(bytes(deep.toString())));
        assertNull(pm.decodeClientPacket(bytes(deep.toString())));
    }

    @Test
    void roundTripsAllSupportedPacketsAndPreservesForwardCompatibility() {
        EntityPropertyRegisterPacket regBool = (EntityPropertyRegisterPacket) pm.decodePacket(
                pm.encodePacket(new EntityPropertyRegisterPacket(1, "custom:flag", Boolean.class)));
        assertSame(Boolean.class, regBool.getType());

        EntityPropertyRegisterPacket regFloat = (EntityPropertyRegisterPacket) pm.decodePacket(
                pm.encodePacket(new EntityPropertyRegisterPacket(2, "custom:speed", Float.class)));
        assertSame(Float.class, regFloat.getType());

        EntityPropertyRegisterPacket regInt = (EntityPropertyRegisterPacket) pm.decodePacket(
                pm.encodePacket(new EntityPropertyRegisterPacket(3, "custom:stage", Integer.class)));
        assertSame(Integer.class, regInt.getType());

        EntityPropertyPacket<Boolean> propBool = new EntityPropertyPacket<>(1, "custom:flag", true);
        EntityPropertyPacket<Integer> propInt = new EntityPropertyPacket<>(1, "custom:stage", 42);
        EntityPropertyPacket<Float> propFloat = new EntityPropertyPacket<>(1, "custom:speed", 1.5f);
        BundlePacket bundle = new BundlePacket();
        bundle.addPacket(propBool);
        bundle.addPacket(propInt);
        bundle.addPacket(propFloat);
        BundlePacket bundleOut = (BundlePacket) pm.decodePacket(pm.encodePacket(bundle));
        assertEquals(3, bundleOut.getPackets().size());
        assertEquals(1.5f, ((EntityPropertyPacket<?>) bundleOut.getPackets().get(2)).getValue());

        EntityIdsRequestPacket reqOut = (EntityIdsRequestPacket) pm.decodePacket(
                pm.encodePacket(new EntityIdsRequestPacket(7L, new int[]{1, 2, 3})));
        assertArrayEquals(new int[]{1, 2, 3}, reqOut.getJavaIds());

        EntityIdsResponsePacket respOut = (EntityIdsResponsePacket) pm.decodePacket(
                pm.encodePacket(new EntityIdsResponsePacket(7L, new int[]{1}, new long[]{-5L}, new int[]{2})));
        assertArrayEquals(new long[]{-5L}, respOut.getBedrockIds());

        assertInstanceOf(ServerBreakStatePacket.class, pm.decodePacket(
                pm.encodePacket(new ServerBreakStatePacket(1, 2L, 3L, 4L, 10, 64, -5, 0.5f, 0.1f, 0))));
        assertInstanceOf(ServerBreakTracePacket.class, pm.decodePacket(
                pm.encodePacket(new ServerBreakTracePacket(5, "trace-1"))));

        CustomParticleEffectPayloadPacket particle = new CustomParticleEffectPayloadPacket(
                new CustomParticle(null, "minecraft:heart", null, 42), new Pos(1, 2, 3));
        assertEquals(42, ((CustomParticleEffectPayloadPacket) pm.decodePacket(pm.encodePacket(particle))).getParticle().entityId());

        CustomParticleEffectPayloadPacket unboundParticle = new CustomParticleEffectPayloadPacket(
                new CustomParticle(null, "minecraft:heart", null), new Pos(1, 2, 3));
        String unboundJson = new String(pm.encodePacket(unboundParticle), StandardCharsets.UTF_8);
        assertFalse(unboundJson.contains("entityId"));

        CameraInstructionCustomPayloadPacket camSet = new CameraInstructionCustomPayloadPacket();
        camSet.setInstruction(SetInstruction.builder()
                .ease(new Ease(1.0f, EaseType.LINEAR))
                .pos(new Pos(1, 2, 3))
                .rot(new Rot(10, 20))
                .facing(new Pos(4, 5, 6))
                .preset(CameraPreset.FREE)
                .fade(FadeInstruction.builder()
                        .color(new Color(1, 0, 0))
                        .time(new Time(0.5f, 1.0f, 0.5f))
                        .build())
                .build());
        assertInstanceOf(SetInstruction.class, ((CameraInstructionCustomPayloadPacket) pm.decodePacket(pm.encodePacket(camSet))).getInstruction());

        CameraInstructionCustomPayloadPacket camClear = new CameraInstructionCustomPayloadPacket();
        camClear.setInstruction(ClearInstruction.instance());
        assertInstanceOf(ClearInstruction.class, ((CameraInstructionCustomPayloadPacket) pm.decodePacket(pm.encodePacket(camClear))).getInstruction());

        NpcDialogueButton btn = new NpcDialogueButton()
                .text("Click")
                .commands(List.of("say hi"))
                .mode(NpcDialogueButton.ButtonMode.BUTTON_MODE)
                .hasNextForm(false);
        NpcDialogueFormDataCustomPayloadPacket formData = new NpcDialogueFormDataCustomPayloadPacket(
                "uuid-1", "Title", "Dialogue", null, 5, Arrays.asList(btn), "OPEN", false);
        NpcDialogueFormDataCustomPayloadPacket formOut = (NpcDialogueFormDataCustomPayloadPacket) pm.decodePacket(pm.encodePacket(formData));
        assertEquals("Title", formOut.title());

        NpcDialogueButton btnEmpty = new NpcDialogueButton()
                .text("Empty")
                .commands(Collections.emptyList())
                .mode(NpcDialogueButton.ButtonMode.ON_ENTER)
                .hasNextForm(false);
        NpcDialogueFormDataCustomPayloadPacket formData2 = new NpcDialogueFormDataCustomPayloadPacket(
                "uuid-2", "T", "D", null, 5, Collections.singletonList(btnEmpty), "OPEN", false);
        assertEquals(1, ((NpcDialogueFormDataCustomPayloadPacket) pm.decodePacket(pm.encodePacket(formData2))).buttons().size());

        // A2 forward compatibility: unknown fields on allowed packets stay tolerated
        String fwd = "{\"@class\":\"me.zimzaza4.geyserutils.common.packet.CustomEntityPacket\",\"entityId\":1,\"identifier\":\"a:b\",\"futureField\":123}";
        assertInstanceOf(CustomEntityPacket.class, pm.decodePacket(bytes(fwd)));
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}
