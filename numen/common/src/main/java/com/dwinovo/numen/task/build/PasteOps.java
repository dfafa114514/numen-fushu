package com.dwinovo.numen.task.build;

import com.dwinovo.numen.api.entity.NumenPlayer;

import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * 把一整份设计一口气写进世界:创造模式专用的“粘贴”。每一格都先经权限层裁决,裁决不许动的格跳过;
 * 直接写(不手放、不走路),写下去的方块带原版的邻居更新与放置记录。覆盖语义由调用方在目标里表达:
 * 设计没提到的格若补成空气,这里就把它们清掉。
 */
public final class PasteOps {

    private PasteOps() {}

    /** 一次粘贴的账。 */
    @com.dwinovo.numen.api.sdk.Doc("What one numen.build.paste did.")
    public record Pasted(
            @com.dwinovo.numen.api.sdk.Doc("Cells it was given.") int requested,
            @com.dwinovo.numen.api.sdk.Doc("Cells that now hold a block from the design.") int placed,
            @com.dwinovo.numen.api.sdk.Doc("Cells cleared because the design leaves them empty.") int cleared,
            @com.dwinovo.numen.api.sdk.Doc("Cells that already matched.") int skipped,
            @com.dwinovo.numen.api.sdk.Doc("Cells the permission layer refused, or that the world would not take.") int refused) {}

    /**
     * 粘贴。{@code targets} 已经去重、按世界坐标给出;空气格就是要清空的格。
     */
    public static Pasted paste(NumenPlayer her, List<BuildTaskRecord.Target> targets) {
        BuildTaskRecord record = new BuildTaskRecord("numen.build.paste", "", 0, targets, false);
        BuildCellRules rules = new BuildCellRules(her, record);
        BuildInventory inventory = new BuildInventory(her);
        BuildPlacer placer = new BuildPlacer(her, inventory, false);
        int placed = 0;
        int cleared = 0;
        int skipped = 0;
        int refused = 0;
        for (BuildTaskRecord.Target target : record.targets) {
            BlockState current = rules.peek(target.pos());
            if (target.matches(current)) {
                skipped++;
                continue;
            }
            // ASK 也算不动:这个入口不征询,问了主人却没得到答复之前不许写。
            if (rules.blockedByMode(target)) {
                refused++;
                continue;
            }
            if (placer.setDirectly(target, 0) == null
                    || !target.matches(her.level().getBlockState(target.pos()))) {
                refused++;
                continue;
            }
            if (target.desiredState().isAir()) {
                cleared++;
            } else {
                placed++;
            }
        }
        return new Pasted(record.targets.size(), placed, cleared, skipped, refused);
    }
}
