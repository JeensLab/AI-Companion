package dev.aicompanion;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import dev.aicompanion.entity.CompanionEntity;
import dev.aicompanion.entity.CompanionEvents;
import dev.aicompanion.inventory.CompanionMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** Main entry point for the AI Companion mod. */
@Mod(AICompanionMod.MOD_ID)
public final class AICompanionMod {
    public static final String MOD_ID = "aicompanion";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    /**
     * Oleg's own guitar for the evenings by the fire (entity/CompanionCampfire). Only the renderer draws it in his hands: it is in no
     * creative tab, no recipe and no loot, and is never put into his bag or handed out.
     */
    public static final net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.Item> GUITAR = ITEMS.registerSimpleItem(
            "guitar", new net.minecraft.world.item.Item.Properties().stacksTo(1));
    public static final DeferredHolder<MenuType<?>, MenuType<CompanionMenu>> COMPANION_MENU = MENUS.register(
            "companion_inventory", () -> IMenuTypeExtension.create(CompanionMenu::fromNetwork));
    public static final DeferredHolder<EntityType<?>, EntityType<CompanionEntity>> COMPANION = ENTITY_TYPES.register(
            "companion", () -> EntityType.Builder.of(CompanionEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.8F).clientTrackingRange(10)
                    // Sits down into a boat or minecart as a player does, his legs inside (not perched on top of it).
                    .vehicleAttachment(net.minecraft.world.entity.player.Player.DEFAULT_VEHICLE_ATTACHMENT)
                    // His place goes to the client every tick, not every third: a fast fall is drawn where it is (CompanionEntity.lerpTo).
                    .updateInterval(1).build(MOD_ID + ":companion"));
    /** The invisible point a player sits on after /sit (entity/CompanionSeat): low enough that he sits on the block itself. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.aicompanion.entity.CompanionSeat>> SEAT = ENTITY_TYPES.register(
            "seat", () -> EntityType.Builder.<dev.aicompanion.entity.CompanionSeat>of(dev.aicompanion.entity.CompanionSeat::new, MobCategory.MISC)
                    .sized(0.2F, 0.1F).noSummon().fireImmune().clientTrackingRange(10).build(MOD_ID + ":seat"));
    /** The bobber of his fishing rod (entity/CompanionBobber): the game's own lives only on a player's line. Never saved, as the game's is not. */
    public static final DeferredHolder<EntityType<?>, EntityType<dev.aicompanion.entity.CompanionBobber>> BOBBER = ENTITY_TYPES.register(
            "bobber", () -> EntityType.Builder.<dev.aicompanion.entity.CompanionBobber>of(dev.aicompanion.entity.CompanionBobber::new, MobCategory.MISC)
                    .noSave().noSummon().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(1).build(MOD_ID + ":bobber"));

    public AICompanionMod(IEventBus modEventBus, ModContainer modContainer) {
        CompanionConfigLog.guard();
        modContainer.registerConfig(net.neoforged.fml.config.ModConfig.Type.CLIENT, OpenRouterConfig.SPEC);
        ENTITY_TYPES.register(modEventBus);
        MENUS.register(modEventBus);
        dev.aicompanion.dream.DreamArtifacts.register(modEventBus);
        ITEMS.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.dream.DreamRewards::layout);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.dream.DreamRewards::login);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.dream.DreamRewards::respawn);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.dream.DreamRewards::protectGift);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.dream.DreamRewards::pickedUp);
        modEventBus.addListener(CompanionEntity::createAttributes);
        modEventBus.addListener(dev.aicompanion.entity.CompanionChunkTicket::register);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onPlayerLoggedIn);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onEntityJoin);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionPetBonds::onTarget);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onClone);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onEntityLeave);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, CompanionEvents::onPetDeath);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onLivingDrops);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onFarmlandTrample);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, CompanionEvents::onBlockPlaced);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, CompanionEvents::onBlockBroken);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionHomeOffer::onBlockBroken);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionHomeOffer::onBlockPlaced);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionGoals::pickedUp);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionDragonArrows::onImpact);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionBuildPlans::onBlockPlaced);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionBuildPlans::onBlockBroken);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionChopHelp::onBlockBroken);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionBoatCrossing::reserveBoatDrop);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, dev.aicompanion.entity.CompanionHandOver::keepTakenUp);
        // A player took a stack of a fall: the place's manifest loses it before any walk sets out for it.
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionDeathSpots::onPlayerPickup);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionLootWatches::onPlayerPickup);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::onServerStarted);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::registerCommands);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.client.CompanionGoOnMark::onCommand);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionSeat::registerCommand);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionChunks::joined);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionChunks::left);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionChunks::saved);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionChunks::tick);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.client.CompanionServerPlanPort::tick);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionAgenda::tick);
        NeoForge.EVENT_BUS.addListener(CompanionEvents::tick);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onLivingDeath);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onRespawn);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onAdvancement);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onDimensionChange);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onLogin);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onLogout);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onServerTick);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionHappeningEvents::onServerStopped);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionInstantLines::heard);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionAttention::heard);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionAttention::exploded);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionInstantLines::struck);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionInstantLines::blown);
        NeoForge.EVENT_BUS.addListener(dev.aicompanion.entity.CompanionTntFlee::joined);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent event) -> {
            dev.aicompanion.entity.CompanionChunks.stop();
            dev.aicompanion.entity.CompanionChunkTicket.stop();
            dev.aicompanion.client.CompanionServerPlanPort.stop(event.getServer());
            dev.aicompanion.entity.CompanionAgenda.stop();
            CompanionDiagnostics.event("", "server_stopping");
            CompanionDiagnostics.flush();
        });
        LOGGER.info("AI Companion loaded for Minecraft 1.21.1 / NeoForge.");
    }
}
