package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.CompanionIdentity;
import dev.aicompanion.inventory.CompanionMenu;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Parrot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What the model and the task board are told of him: his activity in words, and the line of the work he is on. Split from the
 * entity itself so both stay within the size budget.
 */
final class CompanionActivityText {
    private CompanionActivityText() { }

    static String getActivityForAi(CompanionEntity c) {
        if (c.isSleeping()) return "спит";
        if (c.level().isClientSide) return c.getEntityData().get(CompanionEntity.DATA_ACTIVITY);
        return (c.recovery.active() ? "пытается выбраться" : c.temporaryPillar.isRecovering() ? "спускается с опоры" : c.getNavigation() instanceof CompanionNavigation nav && nav.digging() ? "пробивает проход"
                : c.work.isActive() ? c.work.currentDescription() : c.gatheringLogs ? "собирает дерево" : c.gatheringDirt ? "собирает " + c.gathering.ground.accusative()
                : c.endCrystals.doing() != null ? c.endCrystals.doing() : c.combat.post.active() ? CompanionPost.ON_POST : c.protecting ? "режим охраны" : c.following ? "режим следования" : c.roaming ? "гуляет" : "ожидает")
                + "; позиция=" + c.blockPosition().toShortString() + "; за последнюю секунду=" + (c.activityMoved ? "перемещался" : "стоял")
                + "; маршрут=" + (c.getNavigation().isDone() ? "сейчас не выполняется" : "выполняется")
                + "; добыча=" + (c.isMiningAnimation() ? "есть анимация" : "нет анимации")
                + "; здоровье=" + Math.round(c.getHealth()) + "/" + Math.round(c.getMaxHealth())
                + (c.campfire.active() ? "; музыка=" + c.campfire.forAi() : "")
                + (c.inventoryViewers > 0 ? "; открыт инвентарь, действия приостановлены" : "")
                + c.endCrystals.forAi()
                + "; самостоятельность=" + (!c.autonomy.enabled() ? "выкл." : c.autonomy.running() ? "вкл., сейчас своё дело без просьбы: " + c.autonomy.deedName()
                        : c.autonomy.held() ? "вкл., на паузе по приказу игрока" : "вкл., работает на месте")
                + (c.goals.state() == null ? "" : "; сохранённая цель=" + c.goals.status())
                + "; комментарий стадии=" + c.getLastTaskResult();
    }

    static String taskActivity(CompanionEntity c) {
        if (c.getTarget() != null && c.getTarget().isAlive()) return "Сражается с «" + c.getTarget().getName().getString() + "»";
        if (c.recovery.active() || c.temporaryPillar.isRecovering()) return "Выбирается в безопасное место";
        if (c.work.isActive()) return c.work.taskDescription();
        return c.gatheringLogs ? "Собирает дерево · осталось " + c.logsRemaining
                : c.gatheringDirt ? "Собирает " + c.gathering.ground.accusative() + " · осталось " + c.logsRemaining
                : c.combat.post.active() ? "Сторожит метку" : c.protecting ? "Охраняет тебя" : c.roaming ? "Осматривается" : c.following ? "Следует за тобой" : "Ожидает";
    }
}
