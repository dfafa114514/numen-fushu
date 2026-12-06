package com.dwinovo.numen.plugins.litematica;

import com.dwinovo.numen.api.NumenApi;
import com.dwinovo.numen.api.sdk.ClientCall;
import com.dwinovo.numen.api.sdk.Doc;
import com.dwinovo.numen.api.sdk.Example;
import com.dwinovo.numen.api.sdk.Fn;
import com.dwinovo.numen.api.sdk.Note;
import com.dwinovo.numen.api.sdk.Omitted;
import com.dwinovo.numen.api.sdk.SeeAlso;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Optional;

/**
 * {@code litematica.schematic}:主人客户端上的蓝图文件——目录里有什么、把世界的一块区域存成新的投影、
 * 把两个已加载的投影融成一份。与 {@link LitematicaApi} 分开,是因为两组的函数名会撞({@code list})。
 */
public final class SchematicApi {

    static final String NAMESPACE = "schematic";

    private SchematicApi() {}

    static void install(NumenApi numen) {
        numen.api(NAMESPACE, "Litematica schematic files on your owner's client: the schematics folder, saving a box "
                + "of the world as a new schematic, and merging two loaded projections into one.", SchematicApi.class);
    }

    /** 蓝图目录里的一个文件。 */
    @Doc("One .litematic file in your owner's schematics folder.")
    public record SchematicFile(
            @Doc("The file name without .litematic.") String name,
            @Doc("The path relative to the schematics folder, with / separators.") String file,
            @Doc("Size in bytes.") long bytes,
            @Doc("Last modified, in milliseconds since the epoch.") long modified,
            @Doc("Loaded as a placement in Litematica right now.") boolean loaded) {}

    @Fn("The .litematic files in your owner's schematics folder, including the ones that are not loaded.")
    @Example("for _, f in ipairs(litematica.schematic.list()) do print(f.name, f.file, f.bytes) end")
    @Note("Reads your owner's schematics folder on their client and changes nothing. A file whose name is also "
            + "loaded as a projection has loaded = true.")
    @Note("This lists files; litematica.placement.list lists what is loaded and where it stands.")
    @SeeAlso({"litematica.placement.list", "litematica.schematic.save", "litematica.schematic.merge"})
    public static List<SchematicFile> list(ClientCall call) {
        return Schematics.list();
    }

    /** 存哪一块。 */
    public record Save(@Doc("One corner of the box to save, in world coordinates.") BlockPos min,
                       @Doc("The opposite corner.") BlockPos max,
                       @Doc("The projection's name and its file name, without extension: letters, digits, space, "
                               + "_ - . ( ) only.") String name) {}

    @Fn("Save a box of your owner's world as a new Litematica schematic and load it as a projection.")
    @Example("litematica.schematic.save({x = 100, y = 60, z = -20}, {x = 130, y = 90, z = 10}, \"my_house\")")
    @Note("Reads the blocks from your owner's client world and writes <schematics folder>/numen/<name>.litematic; "
            + "air is not saved. The box may be given in either order. A projection already made with the same name "
            + "is replaced, and the new projection is loaded and shown.")
    @Note("Returns the projection, as litematica.placement.list prints it.")
    @SeeAlso({"litematica.schematic.list", "litematica.placement.preview"})
    public static LitematicaApi.Placement save(ClientCall call, Save args) {
        return Schematics.save(args.min(), args.max(), args.name());
    }

    /** 融合哪两份。 */
    public record Merge(@Doc("The projection to keep.") String first,
                        @Doc("The projection laid over it; its cells win where the two overlap.") String second,
                        @Doc("The new projection's name and file name, without extension: letters, digits, space, "
                                + "_ - . ( ) only.") String name,
                        @Doc("How far to move the second projection before merging, in cells.") @Omitted("no offset")
                        Optional<BlockPos> offset) {}

    @Fn("Merge two loaded projections into a new schematic: the second is laid over the first, then both are shown "
            + "as one projection.")
    @Example("litematica.schematic.merge(\"house\", \"tower\", \"house_with_tower\")")
    @Example("litematica.schematic.merge(\"house\", \"tower\", \"house_with_tower\", {offset = {x = 8, y = 0, z = 0}})")
    @Note("Reads both projections from your owner's client and writes the result as "
            + "<schematics folder>/numen/<name>.litematic, at the cells' own world coordinates. Where the two cover "
            + "the same cell, the second wins. The new projection is loaded and shown; a projection already made "
            + "with the same name is replaced.")
    @Note("Returns the new projection, as litematica.placement.list prints it.")
    @SeeAlso({"litematica.placement.list", "litematica.placement.preview", "litematica.schematic.save"})
    public static LitematicaApi.Placement merge(ClientCall call, Merge args) {
        return Schematics.merge(args.first(), args.second(), args.name(), args.offset().orElse(BlockPos.ZERO));
    }
}
