package com.dwinovo.numen.api.mixin.inject;

import com.dwinovo.numen.api.entity.NumenPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 原版重生({@code PlayerList.respawn})要造一个新的 {@code ServerPlayer} 交给死掉的那个;她死了,新身体也得是 {@link NumenPlayer}。
 * 后面那段(进维度、带物品、经验、位置)照走原版的。
 *
 * <p>只在造好、存进局部变量那一刻换掉它,不重定向 {@code new ServerPlayer} 的调用本身——Carpet 的假玩家 mixin 也重定向那一处,
 * 两个 {@code @Redirect} 撞在同一个调用上会让 PlayerList 的类转换失败,整个存档卡在加载中。
 *
 * <p>Paper 服务端自己换掉了原版的重生对象,那边不需要这里的点。
 */
@Mixin(net.minecraft.server.players.PlayerList.class)
public abstract class PlayerListRespawnMixin {

    @ModifyVariable(method = "respawn", at = @At(value = "STORE", ordinal = 0))
    private ServerPlayer numen$respawnedBody(ServerPlayer created, ServerPlayer died, boolean keepInventory,
                                             Entity.RemovalReason reason) {
        return died instanceof NumenPlayer
                ? new NumenPlayer(created.level().getServer(), created.level(), created.getGameProfile(),
                        created.clientInformation())
                : created;
    }
}
