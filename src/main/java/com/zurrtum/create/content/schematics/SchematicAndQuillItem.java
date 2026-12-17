package com.zurrtum.create.content.schematics;

import com.zurrtum.create.AllEntityTypes;
import com.zurrtum.create.Create;
import com.zurrtum.create.catnip.nbt.NBTHelper;
import com.zurrtum.create.catnip.registry.RegisteredObjectsHelper;
import com.zurrtum.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;

public class SchematicAndQuillItem extends Item {

    public SchematicAndQuillItem(Properties properties) {
        super(properties);
    }

    public static void replaceStructureVoidWithAir(CompoundTag nbt) {
        String air = RegisteredObjectsHelper.getKeyOrThrow(Blocks.AIR).toString();
        String structureVoid = RegisteredObjectsHelper.getKeyOrThrow(Blocks.STRUCTURE_VOID).toString();

        NBTHelper.iterateCompoundList(
            nbt.getListOrEmpty("palette"), c -> {
                String key = c.contains(StateHolder.ID_TAG) ? StateHolder.ID_TAG : NbtUtils.LEGACY_BLOCK_STATE_ID_TAG;
                if (c.getString(key).filter(structureVoid::equals).isPresent()) {
                    c.putString(key, air);
                }
            }
        );
    }

    public static void clampGlueBoxes(Level level, AABB aabb, CompoundTag nbt) {
        ListTag listtag = nbt.getListOrEmpty("entities").copy();

        for (Iterator<Tag> iterator = listtag.iterator(); iterator.hasNext(); ) {
            Tag tag = iterator.next();
            if (!(tag instanceof CompoundTag compoundtag)) {
                continue;
            }
            if (compoundtag.getCompound("nbt").flatMap(compound -> compound.read("id", Identifier.CODEC))
                .map(id -> id.equals(EntityType.getKey(AllEntityTypes.SUPER_GLUE))).orElse(false)) {
                iterator.remove();
            }
        }

        for (SuperGlueEntity entity : SuperGlueEntity.collectCropped(level, aabb)) {
            Vec3 vec3 = new Vec3(entity.getX() - aabb.minX, entity.getY() - aabb.minY, entity.getZ() - aabb.minZ);
            try (ProblemReporter.ScopedCollector logging = new ProblemReporter.ScopedCollector(
                entity.problemPath(),
                Create.LOGGER
            )) {
                TagValueOutput view = TagValueOutput.createWithContext(logging, entity.level().registryAccess());
                entity.save(view);
                BlockPos blockpos = BlockPos.containing(vec3);

                CompoundTag entityTag = new CompoundTag();
                entityTag.store("pos", Vec3.CODEC, vec3);
                // StructureTemplate reads a list of ints, not BlockPos.CODEC's int array.
                ListTag coordinates = new ListTag();
                coordinates.add(IntTag.valueOf(blockpos.getX()));
                coordinates.add(IntTag.valueOf(blockpos.getY()));
                coordinates.add(IntTag.valueOf(blockpos.getZ()));
                entityTag.put("blockPos", coordinates);
                entityTag.put("nbt", view.buildResult());
                listtag.add(entityTag);
            }
        }

        nbt.put("entities", listtag);
    }
}
