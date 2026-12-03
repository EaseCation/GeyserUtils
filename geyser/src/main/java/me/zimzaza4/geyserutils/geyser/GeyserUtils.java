package me.zimzaza4.geyserutils.geyser;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import lombok.Getter;
import me.zimzaza4.geyserutils.common.camera.data.CameraPreset;
import me.zimzaza4.geyserutils.common.camera.instruction.ClearInstruction;
import me.zimzaza4.geyserutils.common.camera.instruction.FadeInstruction;
import me.zimzaza4.geyserutils.common.camera.instruction.SetInstruction;
import me.zimzaza4.geyserutils.common.channel.GeyserUtilsChannels;
import me.zimzaza4.geyserutils.common.form.element.NpcDialogueButton;
import me.zimzaza4.geyserutils.common.manager.PacketManager;
import me.zimzaza4.geyserutils.common.packet.*;
import me.zimzaza4.geyserutils.geyser.form.NpcDialogueForm;
import me.zimzaza4.geyserutils.geyser.form.NpcDialogueForms;
import me.zimzaza4.geyserutils.geyser.form.element.Button;
import me.zimzaza4.geyserutils.geyser.translator.NPCFormResponseTranslator;
import me.zimzaza4.geyserutils.geyser.util.Converter;
import me.zimzaza4.geyserutils.geyser.util.DeltaUtils;
import me.zimzaza4.geyserutils.geyser.util.ReflectionUtils;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes;
import org.cloudburstmc.protocol.bedrock.data.skin.ImageData;
import org.cloudburstmc.protocol.bedrock.data.skin.SerializedSkin;
import org.cloudburstmc.protocol.bedrock.packet.*;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.GeyserImpl;
import org.geysermc.geyser.api.bedrock.camera.CameraShake;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent;
import org.geysermc.geyser.api.event.bedrock.SessionLoginEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineCommandsEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPreInitializeEvent;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.api.skin.Cape;
import org.geysermc.geyser.api.skin.Skin;
import org.geysermc.geyser.api.skin.SkinData;
import org.geysermc.geyser.api.skin.SkinGeometry;
import org.geysermc.geyser.api.util.Identifier;
import org.geysermc.geyser.entity.EntityDefinition;
import org.geysermc.geyser.event.type.JavaEntitySpawnEvent;
import org.geysermc.geyser.event.type.EntitySpawnedEvent;
import org.geysermc.geyser.entity.properties.GeyserEntityProperties;
import org.geysermc.geyser.entity.properties.type.BooleanProperty;
import org.geysermc.geyser.entity.properties.type.FloatProperty;
import org.geysermc.geyser.entity.properties.type.IntProperty;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.entity.type.player.PlayerEntity;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.mcprotocollib.network.Session;
import org.geysermc.mcprotocollib.network.event.session.PacketSendingEvent;
import org.geysermc.mcprotocollib.network.event.session.SessionAdapter;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundCustomPayloadPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.serverbound.ServerboundCustomPayloadPacket;
import org.jetbrains.annotations.NotNull;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class GeyserUtils implements Extension {


    public static final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private static final Map<String, List<Map.Entry<String, Class<?>>>> properties = new HashMap<>();
    @Getter
    public static PacketManager packetManager = new PacketManager();
    public static List<String> REGISTERED_ENTITIES = new ArrayList<>();
    public static boolean GEYSER_LOADED = false;
    @Getter
    public static Map<String, SkinData> LOADED_SKIN_DATA = new HashMap<>();
    @Getter
    public static Map<String, EntityDefinition<?>> LOADED_ENTITY_DEFINITIONS = new HashMap<>();
    @Getter
    public static Map<GeyserConnection, Cache<Integer, String>> CUSTOM_ENTITIES = new ConcurrentHashMap<>();
    /** Seat offsets announced with {@link CustomEntityPacket}; same lifetime as {@link #CUSTOM_ENTITIES}. */
    public static Map<GeyserConnection, Cache<Integer, org.cloudburstmc.math.vector.Vector3f>> CUSTOM_ENTITY_SEATS = new ConcurrentHashMap<>();
    static Cape EMPTY_CAPE = new Cape("", "no-cape", new byte[0], true);
    private static List<String> ENTITIES_WAIT_FOR_LOAD = new ArrayList<>();
    @Getter
    private static GeyserUtils instance;
    private CustomEntityConfig config;

    public static final Integer MAX_VALUE = 1000000;

    public static final Integer MIN_VALUE = -1000000;

    public GeyserUtils() {
        instance = this;
    }

    // the static here is crazy ;(
    private static GeyserEntityProperties.Builder getProperties(String id) {
        if (!properties.containsKey(id)) return null;

        GeyserEntityProperties.Builder builder = new GeyserEntityProperties.Builder(id);
        List<Map.Entry<String, Class<?>>> pairs = properties.get(id);
        pairs.forEach(p -> {
            // only bool, float and int support for now
            if (p.getValue() == Boolean.class) builder.add(new BooleanProperty(Identifier.of(p.getKey()), false));
            else if (p.getValue() == Float.class) builder.add(new FloatProperty(Identifier.of(p.getKey()), MAX_VALUE, MIN_VALUE,0f));
            else if (p.getValue() == Integer.class) builder.add(new IntProperty(Identifier.of(p.getKey()), MAX_VALUE, MIN_VALUE, 0));
            else instance.logger().info("Found unknown property: " + p.getKey());
        });

        return builder;
    }

    private static boolean containsProperty(String entityId, String identifier) {
        if (!properties.containsKey(entityId)) return false;

        return properties.get(entityId).stream().anyMatch(p -> p.getKey().equalsIgnoreCase(identifier));
    }

    public static void addProperty(String entityId, String identifier, Class<?> type) {
        if (containsProperty(entityId, identifier)) return;

        List<Map.Entry<String, Class<?>>> pairs = properties.getOrDefault(entityId, new ArrayList<>());
        pairs.add(new AbstractMap.SimpleEntry<>(identifier, type));

        if (properties.containsKey(entityId)) properties.replace(entityId, pairs);
        else properties.put(entityId, pairs);
    }

    /**
     * Queues the properties collected with {@link #addProperty} for registration in the
     * GeyserDefineEntityPropertiesEvent. Bedrock receives entity property definitions once, when the
     * session starts, and Geyser rejects additions after that event, so calls after Geyser has loaded
     * are ignored with a warning (they used to recurse into this method until the stack overflowed).
     */
    public static void registerProperties(String entityId) {
        if (GEYSER_LOADED) {
            if (instance != null) {
                instance.logger().warning("Ignoring property registration for " + entityId
                        + ": entity properties can only be registered while Geyser starts");
            }
            return;
        }
        if (!ENTITIES_WAIT_FOR_LOAD.contains(entityId)) ENTITIES_WAIT_FOR_LOAD.add(entityId);
    }

    public static NbtMap registerPropertiesForGeyser(String entityId) {
        GeyserEntityProperties.Builder builder = getProperties(entityId);
        if (builder == null) return null;
        GeyserEntityProperties entityProperties = builder.build();
        properties.values().stream()
                .flatMap(List::stream)
                .map(Map.Entry::getKey)
                .forEach(id -> {
                    Registries.BEDROCK_ENTITY_PROPERTIES.get().removeIf(i -> i.containsKey(id));
                });

        EntityDefinition old = LOADED_ENTITY_DEFINITIONS.get(entityId);
        LOADED_ENTITY_DEFINITIONS.replace(entityId, new EntityDefinition(old.factory(), old.entityType(), old.identifier(),
                old.width(), old.height(), old.offset(), entityProperties, old.translators()));

        instance.logger().info("Defined entity: " + entityId + " in registry.");
        return entityProperties.toNbtMap(entityId);
    }

    public static void addCustomEntity(String id) {
        /*
        LOADED_ENTITY_DEFINITIONS.put(id,
                EntityDefinition.builder()
                        .identifier(EntityIdentifier.builder().identifier(id)
                                .summonable(true)
                                .spawnEgg(false).build())
                        .height(0.6f)
                        .width(0.6f)
                        .build());

         */
        if (REGISTERED_ENTITIES.contains(id)) return;
        if (GEYSER_LOADED) {
            registerEntityToGeyser(id);
        }
        REGISTERED_ENTITIES.add(id);
    }

    public static void registerEntityToGeyser(String id) {
        NbtMap registry = Registries.BEDROCK_ENTITY_IDENTIFIERS.get();
        List<NbtMap> idList = new ArrayList<>(registry.getList("idlist", NbtType.COMPOUND));
        // Geyser reloads fire GeyserDefineEntityPropertiesEvent again; keep one entry per identifier.
        if (idList.stream().noneMatch(entry -> id.equals(entry.getString("id")))) idList.add(NbtMap.builder()
                .putString("id", id)
                .putString("bid", "")
                .putBoolean("hasspawnegg", false)
                .putInt("rid", idList.size() + 1)
                .putBoolean("summonable", false).build()
        );

        Registries.BEDROCK_ENTITY_IDENTIFIERS.set(NbtMap.builder()
                .putList("idlist", NbtType.COMPOUND, idList).build()
        );

        // Fork's EntityDefinition.Builder has no height/width/identifier/propertiesBuilder setters;
        // build the record directly (null factory is fine: custom entities are constructed explicitly
        // in CustomEntitySpawnHandler, never via this factory).
        GeyserEntityProperties.Builder propsBuilder = getProperties(id);
        EntityDefinition<Entity> def = new EntityDefinition<>(null, null, id, 0.1f, 0.1f, 0f,
                propsBuilder == null ? new GeyserEntityProperties() : propsBuilder.build(), List.of());

        LOADED_ENTITY_DEFINITIONS.put(id, def);
    }

    @NotNull
    private static AnimateEntityPacket getAnimateEntityPacket(AnimateEntityCustomPayloadPacket animateEntityCustomPayloadPacket) {
        AnimateEntityPacket animateEntityPacket = new AnimateEntityPacket();
        animateEntityPacket.setAnimation(animateEntityCustomPayloadPacket.getAnimation());
        animateEntityPacket.setController(animateEntityCustomPayloadPacket.getController());
        animateEntityPacket.setBlendOutTime(animateEntityCustomPayloadPacket.getBlendOutTime());
        animateEntityPacket.setNextState(animateEntityCustomPayloadPacket.getNextState());
        animateEntityPacket.setStopExpressionVersion(animateEntityCustomPayloadPacket.getStopExpressionVersion());
        animateEntityPacket.setStopExpression(animateEntityCustomPayloadPacket.getStopExpression());
        return animateEntityPacket;
    }

    public static void sendSkinPacket(GeyserSession session, PlayerEntity entity, SkinData skinData) {
        Skin skin = skinData.skin();
        Cape cape = skinData.cape();
        SkinGeometry geometry = skinData.geometry();

        if (entity.getUuid().equals(session.getPlayerEntity().getUuid())) {
            PlayerListPacket.Entry updatedEntry = buildEntryManually(
                    session,
                    entity.getUuid(),
                    entity.getUsername(),
                    entity.getGeyserId(),
                    skin,
                    cape,
                    geometry
            );

            PlayerListPacket playerAddPacket = new PlayerListPacket();
            playerAddPacket.setAction(PlayerListPacket.Action.ADD);
            playerAddPacket.getEntries().add(updatedEntry);
            session.sendUpstreamPacket(playerAddPacket);
        } else {
            PlayerSkinPacket packet = new PlayerSkinPacket();
            packet.setUuid(entity.getUuid());
            packet.setOldSkinName("");
            packet.setNewSkinName(skin.textureUrl());
            packet.setSkin(getSkin(skin.textureUrl(), skin, cape, geometry));
            packet.setTrustedSkin(true);
            session.sendUpstreamPacket(packet);
        }
    }

    public static PlayerListPacket.Entry buildEntryManually(GeyserSession session, UUID uuid, String username, long geyserId,
                                                            Skin skin,
                                                            Cape cape,
                                                            SkinGeometry geometry) {
        SerializedSkin serializedSkin = getSkin(skin.textureUrl(), skin, cape, geometry);

        String xuid = "";
        GeyserSession playerSession = GeyserImpl.getInstance().connectionByUuid(uuid);

        if (playerSession != null) {
            xuid = playerSession.getAuthData().xuid();
        }

        PlayerListPacket.Entry entry;
        if (session.getPlayerEntity().getUuid().equals(uuid)) {
            entry = new PlayerListPacket.Entry(session.getAuthData().uuid());
        } else {
            entry = new PlayerListPacket.Entry(uuid);
        }

        entry.setName(username);
        entry.setEntityId(geyserId);
        entry.setSkin(serializedSkin);
        entry.setXuid(xuid);
        entry.setPlatformChatId("");
        entry.setTeacher(false);
        entry.setTrustedSkin(true);
        return entry;
    }

    private static SerializedSkin getSkin(String skinId, Skin skin, Cape cape, SkinGeometry geometry) {

        try {
            ImageData image = ImageData.from(ImageIO.read(new ByteArrayInputStream(skin.skinData())));
            return SerializedSkin.of(skinId, "", geometry.geometryName(), image, Collections.emptyList(), ImageData.of(cape.capeData()), geometry.geometryData(), "", true, false, false, cape.capeId(), skinId);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public static Cape getEmptyCapeData() {
        return EMPTY_CAPE;
    }

    private static int getColor(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;

        double[] colorLab = DeltaUtils.rgbToLab(r, g, b);

        List<int[]> colors = Arrays.asList(
                new int[]{249, 255, 254},    // 0: White
                new int[]{249, 128, 29},     // 1: Orange
                new int[]{199, 78, 189},     // 2: Magenta
                new int[]{58, 179, 218},     // 3: Light Blue
                new int[]{254, 216, 61},     // 4: Yellow
                new int[]{128, 199, 31},     // 5: Lime
                new int[]{243, 139, 170},    // 6: Pink
                new int[]{71, 79, 82},       // 7: Gray
                new int[]{159, 157, 151},    // 8: Light Gray
                new int[]{22, 156, 156},     // 9: Cyan
                new int[]{137, 50, 184},     // 10: Purple
                new int[]{60, 68, 170},      // 11: Blue
                new int[]{131, 84, 50},      // 12: Brown
                new int[]{94, 124, 22},      // 13: Green
                new int[]{176, 46, 38},      // 14: Red
                new int[]{29, 29, 33}        // 15: Black
        );

        int closestColorIndex = -1;
        double minDeltaE = Double.MAX_VALUE;

        for (int i = 0; i < colors.size(); i++) {
            int[] rgb = colors.get(i);
            double[] lab = DeltaUtils.rgbToLab(rgb[0], rgb[1], rgb[2]);
            double deltaE = DeltaUtils.calculateDeltaE(colorLab, lab);
            if (deltaE < minDeltaE) {
                minDeltaE = deltaE;
                closestColorIndex = i;
            }
        }

        return closestColorIndex;
    }

    /** Runs before Geyser builds its entity registries, so the configured identifiers make it into them. */
    @Subscribe
    public void onPreInitialize(GeyserPreInitializeEvent event) {
        CustomEntityConfig config = CustomEntityConfig.load(dataFolder(),
                message -> logger().info(message), message -> logger().warning(message));
        int before = REGISTERED_ENTITIES.size();
        config.entities().forEach(GeyserUtils::addCustomEntity);
        logger().info("Loaded " + CustomEntityConfig.FILE_NAME + ": " + config.entities().size()
                + " custom entities (" + (REGISTERED_ENTITIES.size() - before) + " new), "
                + config.playerProperties().size() + " player properties");
        this.config = config;
    }

    @Subscribe
    public void onEnable(GeyserPostInitializeEvent event) {
        Registries.BEDROCK_PACKET_TRANSLATORS.register(NpcRequestPacket.class, new NPCFormResponseTranslator());
        loadSkins();
        ReflectionUtils.init();
        CameraPreset.load();

        GEYSER_LOADED = true;
        logger().info("Defined " + LOADED_ENTITY_DEFINITIONS.size() + " entities");
        // MountFix.start();
    }


    @Subscribe
    public void onDefineProperties(GeyserDefineEntityPropertiesEvent event) {
        registerPlayerProperties(event);
        for (String registeredEntity : REGISTERED_ENTITIES) {
            registerEntityToGeyser(registeredEntity);
        }
        Set<NbtMap> entityProperties = new HashSet<>();
        for (String id : ENTITIES_WAIT_FOR_LOAD) {
            NbtMap map = registerPropertiesForGeyser(id);
            if (map == null) continue;
            entityProperties.add(map);
        }
        // Prevent Error: "Cannot add properties outside the GeyserDefineEntityProperties event!"
        scheduler.schedule(() -> Registries.BEDROCK_ENTITY_PROPERTIES.get().addAll(entityProperties), 1, TimeUnit.SECONDS);
    }

    private void registerPlayerProperties(GeyserDefineEntityPropertiesEvent event) {
        if (config == null || config.playerProperties().isEmpty()) return;
        Identifier player = Identifier.of("minecraft", "player");
        Set<String> existing = new HashSet<>();
        event.properties(player).forEach(property -> existing.add(property.identifier().toString()));
        int registered = 0;
        for (CustomEntityConfig.PlayerProperty property : config.playerProperties()) {
            // A Geyser reload fires the event again against the same player definition.
            if (existing.contains(property.identifier())) continue;
            Identifier id = Identifier.of(property.identifier());
            try {
                switch (property.kind()) {
                    case BOOL -> event.registerBooleanProperty(player, id, (Boolean) property.defaultValue());
                    case INT -> event.registerIntegerProperty(player, id, property.min().intValue(), property.max().intValue(),
                            (Integer) property.defaultValue());
                    case FLOAT -> event.registerFloatProperty(player, id, property.min().floatValue(), property.max().floatValue(),
                            (Float) property.defaultValue());
                }
                registered++;
            } catch (RuntimeException e) {
                logger().warning("Cannot register player property " + property.identifier() + ": " + e.getMessage());
            }
        }
        logger().info("Registered " + registered + " of " + config.playerProperties().size() + " player properties");
    }

    @Subscribe
    public void onJavaEntitySpawn(JavaEntitySpawnEvent event) {
        CustomEntitySpawnHandler.apply(event, CUSTOM_ENTITIES.get(event.session()), CUSTOM_ENTITY_SEATS.get(event.session()),
                LOADED_ENTITY_DEFINITIONS);
    }

    @Subscribe
    public void onEntitySpawned(EntitySpawnedEvent event) {
        PendingBoundParticles.flush(event.session(), event.entity().getEntityId(), event.entity().getGeyserId());
    }

    @Subscribe
    public void onLoadCommand(GeyserDefineCommandsEvent event) {

    }

    public void loadSkins() {
        LOADED_SKIN_DATA.clear();
        File folder = this.dataFolder().resolve("skins").toFile();
        if (!folder.exists()) {
            folder.mkdirs();
        }
        for (File file : folder.listFiles()) {
            if (file.isDirectory()) {
                File textureFile = null;
                File geometryFile = null;

                for (File folderFile : file.listFiles()) {
                    if (folderFile.getName().endsWith(".png")) {
                        textureFile = folderFile;
                    }
                    if (folderFile.getName().endsWith(".json")) {
                        geometryFile = folderFile;
                    }

                }

                loadSkin(file.getName(), geometryFile, textureFile);


            }
        }
    }

    public void loadSkin(String skinId, File geometryFile, File textureFile) {
        try {
            Skin skin = new Skin(skinId, Files.readAllBytes(textureFile.toPath()), false);

            String geoId = "";
            JsonElement json = new JsonParser().parse(new FileReader(geometryFile));
            for (JsonElement element : json.getAsJsonObject().get("minecraft:geometry").getAsJsonArray()) {
                if (element.isJsonObject() && element.getAsJsonObject().has("description")) {
                    geoId = element.getAsJsonObject().get("description").getAsJsonObject().get("identifier").getAsString();
                    break;
                }
            }
            String geoName = "{\"geometry\" :{\"default\" :\"" + geoId + "\"}}";
            SkinGeometry geometry = new SkinGeometry(geoName, Files.readString(geometryFile.toPath()));
            LOADED_SKIN_DATA.put(skinId, new SkinData(skin, getEmptyCapeData(), geometry));
            this.logger().info("Loaded skin: " + skinId + "| geo:" + geoName);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Subscribe
    public void onSessionJoin(SessionLoginEvent event) {
        CUSTOM_ENTITIES.put(event.connection(), CacheBuilder.newBuilder().expireAfterWrite(30, TimeUnit.SECONDS).build());
        CUSTOM_ENTITY_SEATS.put(event.connection(), CacheBuilder.newBuilder().expireAfterWrite(30, TimeUnit.SECONDS).build());
        if (event.connection() instanceof GeyserSession session) {
            registerPacketListener(session);
        }
    }

    @Subscribe
    public void onSessionQuit(SessionDisconnectEvent event) {
        CUSTOM_ENTITIES.remove(event.connection());
        CUSTOM_ENTITY_SEATS.remove(event.connection());
        if (event.connection() instanceof GeyserSession session) {
            PendingBoundParticles.clear(session);
        }
    }

    public void registerPacketListener(GeyserSession session) {

        scheduler.schedule(() -> {
            if (session.getDownstream() == null) {
                registerPacketListener(session);
                return;
            }

            session.getDownstream().getSession().addListener(new SessionAdapter() {

                @Override
                public void packetSending(PacketSendingEvent event) {
                    Packet packet = event.getPacket();
                    if (packet instanceof ServerboundCustomPayloadPacket payloadPacket) {
                        if (ReflectionUtils.getChannel(payloadPacket).toString().equals("minecraft:register")) {
                            String channels = new String(payloadPacket.getData(), StandardCharsets.UTF_8);
                            java.util.Set<String> registered = new java.util.LinkedHashSet<>(java.util.Arrays.asList(channels.split("\0")));
                            registered.add(GeyserUtilsChannels.MAIN);
                            registered.add(GeyserUtilsChannels.ENTITY_IDS_CAPABILITY);
                            registered.add(GeyserUtilsChannels.SERVER_BREAK_CAPABILITY);
                            channels = String.join("\0", registered);
                            event.setPacket(ReflectionUtils.buildServerboundPayloadPacket("minecraft:register", channels.getBytes(StandardCharsets.UTF_8)));
                        }
                    }
                }

                @Override
                public void packetReceived(Session tcpSession, Packet packet) {
                    if (packet instanceof org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundLoginPacket) {
                        announceEntityQueries(session);
                    }
                    if (packet instanceof ClientboundCustomPayloadPacket payloadPacket) {
                        if (ReflectionUtils.getChannel(payloadPacket).toString().equals(GeyserUtilsChannels.MAIN)) {
                            CustomPayloadPacket customPacket = packetManager.decodePacket(payloadPacket.getData());
                            handleCustomPacket(session, customPacket);
                        }
                    }
                }
            });
            // 极快的本地连接可能在监听器安装前已完成登录，补发一次幂等声明。
            if (session.isSpawned()) announceEntityQueries(session);
        }, 80, TimeUnit.MILLISECONDS);
    }

    private void announceEntityQueries(GeyserSession session) {
        session.ensureInEventLoop(() -> session.sendDownstreamPacket(ReflectionUtils.buildServerboundPayloadPacket(
                "minecraft:register", (GeyserUtilsChannels.MAIN + "\0" + GeyserUtilsChannels.ENTITY_IDS_CAPABILITY + "\0" + GeyserUtilsChannels.SERVER_BREAK_CAPABILITY)
                        .getBytes(StandardCharsets.UTF_8))));
    }

    private static final int MAX_BUNDLE_DEPTH = 4;
    private static final int MAX_BUNDLE_PACKETS = 512;

    private void handleCustomPacket(GeyserSession session, CustomPayloadPacket customPacket) {
        handleCustomPacket(session, customPacket, 0);
    }

    private void handleCustomPacket(GeyserSession session, CustomPayloadPacket customPacket, int depth) {
        if (customPacket == null) {
            return;
        }
        if (customPacket instanceof me.zimzaza4.geyserutils.common.packet.ServerBreakStatePacket state) {
            if (state.getVersion() != 1) return;
            session.ensureInEventLoop(() -> session.getBlockBreakHandler().updateServerBreak(
                    state.getGeneration(), state.getClaim(), state.getRevision(),
                    org.cloudburstmc.math.vector.Vector3i.from(state.getX(), state.getY(), state.getZ()),
                    state.getProgress(), state.getProgressPerTick(), state.getStatus()));
            return;
        }
        if (customPacket instanceof me.zimzaza4.geyserutils.common.packet.ServerBreakTracePacket trace) {
            session.ensureInEventLoop(() -> session.getBlockBreakHandler().startServerBreakTrace(trace.getSeconds(), trace.getTraceId()));
            return;
        }
        if (customPacket instanceof EntityIdsRequestPacket request) {
            EntityIdsQueryHandler.handle(session, request, response ->
                    session.sendDownstreamPacket(ReflectionUtils.buildServerboundPayloadPacket(
                            GeyserUtilsChannels.MAIN, packetManager.encodePacket(response))));
            return;
        }
        if (customPacket instanceof BundlePacket bundlePacket) {
            if (depth >= MAX_BUNDLE_DEPTH || bundlePacket.getPackets() == null) {
                return;
            }
            int count = 0;
            for (CustomPayloadPacket p : bundlePacket.getPackets()) {
                if (++count > MAX_BUNDLE_PACKETS) {
                    break;
                }
                handleCustomPacket(session, p, depth + 1);
            }
        } else if (customPacket instanceof CameraShakeCustomPayloadPacket cameraShakePacket) {
            session.camera().shakeCamera(cameraShakePacket.getIntensity(), cameraShakePacket.getDuration(), CameraShake.values()[cameraShakePacket.getType()]);
        } else if (customPacket instanceof NpcDialogueFormDataCustomPayloadPacket formData) {

            if (formData.action().equals("CLOSE")) {
                NpcDialogueForm openForm = NpcDialogueForms.getOpenNpcDialogueForms(session);
                if (openForm != null) {
                    openForm.close(session);
                }
                return;
            }

            NpcDialogueForm form = new NpcDialogueForm();
            form.title(formData.title())
                    .dialogue(formData.dialogue())
                    .bindEntity(session.getEntityCache().getEntityByJavaId(formData.bindEntity()))
                    .hasNextForm(formData.hasNextForm());

            if (formData.skinData() != null) {
                form.skinData(formData.skinData());
            }


            List<Button> buttons = new ArrayList<>();

            if (formData.buttons() != null) {

                int i = 0;
                for (NpcDialogueButton button : formData.buttons()) {


                    int finalI = i;
                    buttons.add(new Button(button.text(), button.commands(),
                            button.mode(), () -> {
                        if (button.mode() == NpcDialogueButton.ButtonMode.BUTTON_MODE) {
                            session.sendDownstreamPacket(ReflectionUtils.buildServerboundPayloadPacket(GeyserUtilsChannels.MAIN, packetManager.encodePacket(new NpcFormResponseCustomPayloadPacket(formData.formId(), finalI))));
                        }
                    }, button.hasNextForm()));
                    i++;
                }
            }

            form.closeHandler(() -> session.sendDownstreamPacket(ReflectionUtils.buildServerboundPayloadPacket(GeyserUtilsChannels.MAIN, packetManager.encodePacket(new NpcFormResponseCustomPayloadPacket(formData.formId(), -1)))));
            form.buttons(buttons);

            form.createAndSend(session);

        } else if (customPacket instanceof AnimateEntityCustomPayloadPacket animateEntityCustomPayloadPacket) {
            AnimateEntityPacket animateEntityPacket = getAnimateEntityPacket(animateEntityCustomPayloadPacket);
            for (int id : animateEntityCustomPayloadPacket.getEntityJavaIds()) {
                Entity entity = session.getEntityCache().getEntityByJavaId(id);
                if (entity != null) {
                    try {
                        // because of shaded jar
                        Object object = AnimateEntityPacket.class.getMethod("getRuntimeEntityIds").invoke(animateEntityPacket);
                        object.getClass().getMethod("add", Long.class).invoke(object, entity.getGeyserId());

                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
            session.sendUpstreamPacket(animateEntityPacket);
        } else if (customPacket instanceof CustomEntityPacket customEntityPacket) {
            session.ensureInEventLoop(() -> {
                Cache<Integer, String> cache = CUSTOM_ENTITIES.get(session);
                if (cache != null && LOADED_ENTITY_DEFINITIONS.containsKey(customEntityPacket.getIdentifier())) {
                    cache.put(customEntityPacket.getEntityId(), customEntityPacket.getIdentifier());
                    var seats = CUSTOM_ENTITY_SEATS.get(session);
                    if (seats != null) {
                        // A re-announcement without an offset must not inherit an older one.
                        var seat = Converter.seatOffset(customEntityPacket.getSeatOffset());
                        if (seat == null) seats.invalidate(customEntityPacket.getEntityId());
                        else seats.put(customEntityPacket.getEntityId(), seat);
                    }
                }
            });
        } else if (customPacket instanceof CameraInstructionCustomPayloadPacket cameraInstructionPacket) {
            if (cameraInstructionPacket.getInstruction() instanceof SetInstruction instruction) {
                session.camera().sendCameraPosition(Converter.serializeSetInstruction(instruction));
                session.getCameraData().forceCameraPerspective(Converter.serializeCameraPerspective(instruction.getPreset()));

            } else if (cameraInstructionPacket.getInstruction() instanceof FadeInstruction instruction) {
                session.camera().sendCameraFade(Converter.serializeFadeInstruction(instruction));
            } else if (cameraInstructionPacket.getInstruction() instanceof ClearInstruction) {
                session.camera().clearCameraInstructions();
            }

        } else if (customPacket instanceof CustomParticleEffectPayloadPacket customParticleEffectPacket) {
            session.ensureInEventLoop(() -> {
                if (session.isClosed()) return;
                SpawnParticleEffectPacket packet = new SpawnParticleEffectPacket();
                int dimensionId = session.getLastNormalDimId() == 3 ? 3 : session.getBedrockDimension().bedrockId();
                packet.setDimensionId(dimensionId);
                packet.setIdentifier(customParticleEffectPacket.getParticle().identifier());
                packet.setMolangVariablesJson(Optional.ofNullable(customParticleEffectPacket.getParticle().molangVariablesJson()));
                int javaEntityId = customParticleEffectPacket.getParticle().entityId();
                if (javaEntityId < 0) {
                    packet.setPosition(Converter.serializePos(customParticleEffectPacket.getPos()));
                    session.sendUpstreamPacket(packet);
                } else {
                    PendingBoundParticles.send(session, javaEntityId, packet);
                }
            });
        } else if (customPacket instanceof CustomSkinPayloadPacket customSkinPayloadPacket) {
            if (session.getEntityCache().getEntityByJavaId(customSkinPayloadPacket.getEntityId()) instanceof PlayerEntity player) {
                SkinData data = LOADED_SKIN_DATA.get(customSkinPayloadPacket.getSkinId());
                if (data != null) {
                    sendSkinPacket(session, player, data);
                }
            }

        } else if (customPacket instanceof CustomEntityDataPacket customEntityDataPacket) {
            session.ensureInEventLoop(() -> {
            Entity entity = session.getEntityCache().getEntityByJavaId(customEntityDataPacket.getEntityId());
            if (entity != null) {
                var seat = Converter.seatOffset(customEntityDataPacket.getSeatOffset());
                if (seat != null) {
                    if (entity instanceof CustomModelEntity model) {
                        model.setSeatOffset(seat);
                    } else if (entity.getVehicle() != null) {
                        // Not a custom model: one-shot, Geyser recomputes it on the next mount change.
                        entity.getDirtyMetadata().put(EntityDataTypes.SEAT_OFFSET, seat);
                    }
                }
                if (customEntityDataPacket.getHeight() != null)
                    entity.setBoundingBoxHeight(customEntityDataPacket.getHeight());
                if (customEntityDataPacket.getWidth() != null)
                    entity.setBoundingBoxWidth(customEntityDataPacket.getWidth());
                if (customEntityDataPacket.getScale() != null)
                    entity.getDirtyMetadata().put(EntityDataTypes.SCALE, customEntityDataPacket.getScale());
                if (customEntityDataPacket.getColor() != null)
                    entity.getDirtyMetadata().put(EntityDataTypes.COLOR, Byte.parseByte(String.valueOf(getColor(customEntityDataPacket.getColor()))));
                if (customEntityDataPacket.getVariant() != null)
                    entity.getDirtyMetadata().put(EntityDataTypes.VARIANT, customEntityDataPacket.getVariant());
                entity.updateBedrockMetadata();
            }
            });
        } else if (customPacket instanceof EntityPropertyPacket<?> entityPropertyPacket) {
            // In the event loop so the update follows the spawn it refers to. Works for any entity whose
            // type registered the property, including players (and the viewer's own player entity).
            session.ensureInEventLoop(() -> {
                Entity entity = session.getEntityCache().getEntityByJavaId(entityPropertyPacket.getEntityId());
                if (entity == null) return;
                if (EntityPropertyUpdates.stage(entity, entityPropertyPacket.getIdentifier(), entityPropertyPacket.getValue())) {
                    // Sent now when the entity is spawned on the client, otherwise with its next metadata update.
                    entity.updateBedrockEntityProperties();
                } else {
                    logger().debug("Ignoring property " + entityPropertyPacket.getIdentifier() + "=" + entityPropertyPacket.getValue()
                            + " for " + entity.getDefinition().identifier() + ": not registered for that type or wrong value");
                }
            });
        } else if (customPacket instanceof EntityPropertyRegisterPacket entityPropertyRegisterPacket) {
            if (entityPropertyRegisterPacket.getIdentifier() == null
                    || entityPropertyRegisterPacket.getType() == null) return;

            Entity entity = (session.getEntityCache().getEntityByJavaId(entityPropertyRegisterPacket.getEntityId()));
            if (entity != null) {
                String def = entity.getDefinition().identifier();
                if (!LOADED_ENTITY_DEFINITIONS.containsKey(def)) return;

                if (!containsProperty(def, entityPropertyRegisterPacket.getIdentifier())) {
                    addProperty(def, entityPropertyRegisterPacket.getIdentifier(), entityPropertyRegisterPacket.getType());

                    registerProperties(def);
                    logger().info("DEF PROPERTIES: " + entityPropertyRegisterPacket.getIdentifier());
                }
            }


        }
    }

}
