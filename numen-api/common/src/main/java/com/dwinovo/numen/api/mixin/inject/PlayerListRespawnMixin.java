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
 * <p>只在 {@code new ServerPlayer} 存进局部变量 6 的那一刻换掉它,不重定向那个调用本身——Carpet 的假玩家 mixin 也重定向那一处,
 * 两个 {@code @Redirect} 撞在同一个调用上会让 PlayerList 的类转换失败,整个存档卡在加载中。槽位 6 是 1.21.11 的
 * {@code PlayerList.respawn} 里新玩家所在的局部变量;参数也是 {@code ServerPlayer},所以按槽位而不是按类型认。
 *
 * <p>Paper 服务端自己换掉了原版的重生对象,那边不需要这里的点。
 */
@Mixin(net.minecraft.server.players.PlayerList.class)
public abstract class PlayerListRespawnMixin {

    @ModifyVariable(method = "respawn", at = @At(value = "STORE", index = 6))
    private ServerPlayer numen$respawnedBody(ServerPlayer created, ServerPlayer died, boolean keepInventory,
                                             Entity.RemovalReason reason) {
        return died instanceof NumenPlayer
                ? new NumenPlayer(created.level().getServer(), created.level(), created.getGameProfile(),
                        created.clientInformation())
                : created;
    }
}
