package com.dwinovo.numen.plugins.litematica;

import com.dwinovo.numen.api.sdk.BlockAt;
import com.dwinovo.numen.script.ApiError;
import com.dwinovo.numen.script.ErrorKind;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.schematic.placement.SchematicPlacement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 蓝图目录与投影文件:列出主人 {@code schematics} 目录里的 {@code .litematic},把世界的一块区域存成新的投影,
 * 以及把两个已加载的投影融成一份。整个联动里碰 Litematica 的第三处(另两处是 {@link Projections} 与 {@link Preview})。
 * 与它们一样,只在装了 Litematica 的客户端上、客户端线程里执行。
 */
final class Schematics {

    private Schematics() {}

    /** 蓝图目录里的一个文件。 */
    static List<LitematicaApi.SchematicFile> list() {
        Path root = DataManager.getSchematicsBaseDirectory();
        List<LitematicaApi.SchematicFile> out = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return out;
        }
        List<Path> loaded = new ArrayList<>();
        for (SchematicPlacement placement : DataManager.getSchematicPlacementManager().getAllSchematicsPlacements()) {
            if (placement.getSchematicFile() != null) {
                loaded.add(placement.getSchematicFile().toAbsolutePath().normalize());
            }
        }
        try (Stream<Path> files = Files.walk(root, 3)) {
            files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".litematic"))
                    .sorted()
                    .forEach(path -> out.add(describe(root, path, loaded)));
        } catch (IOException failed) {
            throw new ApiError(ErrorKind.FAILED, "Could not read the schematics folder: " + failed.getMessage(), null);
        }
        return out;
    }

    private static LitematicaApi.SchematicFile describe(Path root, Path path, List<Path> loaded) {
        String name = path.getFileName().toString();
        name = name.substring(0, name.length() - ".litematic".length());
        String file = root.relativize(path).toString().replace('\\', '/');
        long bytes;
        long modified;
        try {
            bytes = Files.size(path);
            modified = Files.getLastModifiedTime(path).toMillis();
        } catch (IOException unreadable) {
            bytes = 0;
            modified = 0;
        }
        return new LitematicaApi.SchematicFile(name, file, bytes, modified,
                loaded.contains(path.toAbsolutePath().normalize()));
    }

    /** 把主人客户端世界里的一块区域存成投影。 */
    static LitematicaApi.Placement save(BlockPos min, BlockPos max, String name) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            throw new ApiError(ErrorKind.FAILED, "No world is open on your owner's client.", null);
        }
        BlockPos low = new BlockPos(Math.min(min.getX(), max.getX()), Math.min(min.getY(), max.getY()),
                Math.min(min.getZ(), max.getZ()));
        BlockPos high = new BlockPos(Math.max(min.getX(), max.getX()), Math.max(min.getY(), max.getY()),
                Math.max(min.getZ(), max.getZ()));
        List<BlockAt> cells = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            cells.add(new BlockAt(BlockStateParser.serialize(state), pos.immutable()));
        }
        if (cells.isEmpty()) {
            throw new ApiError(ErrorKind.BAD_ARGUMENT, "The whole box is air; there is nothing to save.", null);
        }
        return Preview.show(cells, name);
    }

    /** 把两份已加载的投影融成一份新的:后一份盖在前一份上面,可以整体挪一个偏移。 */
    static LitematicaApi.Placement merge(String first, String second, String name, BlockPos offset) {
        SchematicPlacement a = Projections.find(first);
        SchematicPlacement b = Projections.find(second);
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        Projections.collect(a, blocks::put);
        Projections.collect(b, (pos, state) -> blocks.put(pos.offset(offset), state));
        List<BlockAt> cells = new ArrayList<>(blocks.size());
        for (Map.Entry<BlockPos, BlockState> entry : blocks.entrySet()) {
            cells.add(new BlockAt(BlockStateParser.serialize(entry.getValue()), entry.getKey()));
        }
        return Preview.show(cells, name);
    }
}
