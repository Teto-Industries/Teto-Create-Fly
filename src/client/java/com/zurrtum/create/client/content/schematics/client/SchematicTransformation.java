package com.zurrtum.create.client.content.schematics.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.zurrtum.create.catnip.animation.LerpedFloat;
import com.zurrtum.create.catnip.animation.LerpedFloat.Chaser;
import com.zurrtum.create.catnip.math.VecHelper;
import com.zurrtum.create.client.catnip.animation.AnimationTickHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static java.lang.Math.abs;

public class SchematicTransformation {

    private Vec3 chasingPos;
    private Vec3 prevChasingPos;
    private BlockPos target;

    private final LerpedFloat scaleFrontBack;
    private final LerpedFloat scaleLeftRight;
    private final LerpedFloat rotation;
    private double xOrigin;
    private double zOrigin;

    public SchematicTransformation() {
        chasingPos = Vec3.ZERO;
        prevChasingPos = Vec3.ZERO;
        target = BlockPos.ZERO;
        scaleFrontBack = LerpedFloat.linear();
        scaleLeftRight = LerpedFloat.linear();
        rotation = LerpedFloat.angular();
    }

    public void init(BlockPos anchor, StructurePlaceSettings settings, AABB bounds) {
        int leftRight = settings.getMirror() == Mirror.LEFT_RIGHT ? -1 : 1;
        int frontBack = settings.getMirror() == Mirror.FRONT_BACK ? -1 : 1;
        getScaleFB().chase(0, 0.45f, Chaser.EXP).startWithValue(frontBack);
        getScaleLR().chase(0, 0.45f, Chaser.EXP).startWithValue(leftRight);
        xOrigin = bounds.getXsize() / 2.0f;
        zOrigin = bounds.getZsize() / 2.0f;

        int r = -(settings.getRotation().ordinal() * 90);
        rotation.chase(0, 0.45f, Chaser.EXP).startWithValue(r);

        target = fromAnchor(anchor);
        chasingPos = Vec3.atLowerCornerOf(target);
        prevChasingPos = chasingPos;
    }

    public void applyTransformations(PoseStack ms, Vec3 camera) {
        Pose pose = ms.last();
        float pt = AnimationTickHolder.getPartialTicks();

        // Translation
        Vec3 offset = VecHelper.lerp(pt, prevChasingPos, chasingPos).subtract(camera);
        pose.translate((float) offset.x, (float) offset.y, (float) offset.z);
        Vec3 rotationOffset = getRotationOffset(true);

        // Rotation & Mirror
        float fb = getScaleFB().getValue(pt);
        float lr = getScaleLR().getValue(pt);
        float rot = normalizedRotation(rotation.getValue(pt), fb, lr);
        float x = (float) xOrigin;
        float z = (float) zOrigin;
        pose.translate(x, 0, z);
        if (rot != 0) {
            pose.rotateYAround(
                Mth.DEG_TO_RAD * rot,
                (float) rotationOffset.x,
                (float) rotationOffset.y,
                (float) rotationOffset.z
            );
        }
        pose.scale(abs(fb), 1, abs(lr));
        pose.translate(-x, 0, -z);
    }

    public boolean isFlipped() {
        return getMirrorModifier(Axis.X) < 0 != getMirrorModifier(Axis.Z) < 0;
    }

    public Vec3 getRotationOffset(boolean ignoreMirrors) {
        Vec3 rotationOffset = Vec3.ZERO;
        if ((int) (zOrigin * 2) % 2 != (int) (xOrigin * 2) % 2) {
            boolean xGreaterZ = xOrigin > zOrigin;
            float xIn = xGreaterZ ? 0 : 0.5f;
            float zIn = !xGreaterZ ? 0 : 0.5f;
            if (!ignoreMirrors && isFlipped()) {
                xIn *= getMirrorModifier(Axis.X);
                zIn *= getMirrorModifier(Axis.Z);
            }
            rotationOffset = new Vec3(xIn, 0, zIn);
        }
        return rotationOffset;
    }

    public Vec3 toLocalSpace(Vec3 vec) {
        float pt = AnimationTickHolder.getPartialTicks();
        Vec3 rotationOffset = getRotationOffset(true);

        vec = vec.subtract(VecHelper.lerp(pt, prevChasingPos, chasingPos));
        vec = vec.subtract(xOrigin + rotationOffset.x, 0, zOrigin + rotationOffset.z);
        float fb = getScaleFB().getValue(pt);
        float lr = getScaleLR().getValue(pt);
        vec = VecHelper.rotate(vec, -normalizedRotation(rotation.getValue(pt), fb, lr), Axis.Y);
        vec = vec.add(rotationOffset.x, 0, rotationOffset.z);
        if (fb < 0 && lr < 0) {
            vec = vec.multiply(-fb, 1, -lr);
        } else {
            vec = vec.multiply(fb, 1, lr);
        }
        vec = vec.add(xOrigin, 0, zOrigin);

        return vec;
    }

    public StructurePlaceSettings toSettings() {
        StructurePlaceSettings settings = new StructurePlaceSettings();

        int i = (int) targetRotation();

        boolean mirrorlr = getScaleLR().getChaseTarget() < 0;
        boolean mirrorfb = getScaleFB().getChaseTarget() < 0;
        if (mirrorlr && mirrorfb) {
            mirrorlr = mirrorfb = false;
        }
        i = i % 360;
        if (i < 0) {
            i += 360;
        }

        Rotation rotation = Rotation.NONE;
        switch (i) {
            case 90:
                rotation = Rotation.COUNTERCLOCKWISE_90;
                break;
            case 180:
                rotation = Rotation.CLOCKWISE_180;
                break;
            case 270:
                rotation = Rotation.CLOCKWISE_90;
                break;
            default:
        }

        settings.setRotation(rotation);
        if (mirrorfb) {
            settings.setMirror(Mirror.FRONT_BACK);
        }
        if (mirrorlr) {
            settings.setMirror(Mirror.LEFT_RIGHT);
        }

        return settings;
    }

    // Two reflections are a half-turn about the rotation pivot, not the bounds center.
    private static float normalizedRotation(float angle, float fb, float lr) {
        return fb < 0 && lr < 0 ? angle + 180 : angle;
    }

    private float targetRotation() {
        return normalizedRotation(rotation.getChaseTarget(), getScaleFB().getChaseTarget(), getScaleLR().getChaseTarget());
    }

    private BlockPos anchorOffset() {
        Vec3 offset = getRotationOffset(true);
        Vec3 first = new Vec3(.5 - xOrigin, 0, .5 - zOrigin);
        if (isFlipped()) {
            first = first.multiply(getMirrorModifier(Axis.X), 1, getMirrorModifier(Axis.Z));
        }
        Vec3 rotated = VecHelper.rotate(first.subtract(offset), targetRotation(), Axis.Y);
        return BlockPos.containing(rotated.add(offset).add(xOrigin, 0, zOrigin));
    }

    public BlockPos getAnchor() {
        return target.offset(anchorOffset());
    }

    public BlockPos fromAnchor(BlockPos pos) {
        return pos.subtract(anchorOffset());
    }

    public int getRotationTarget() {
        return (int) rotation.getChaseTarget();
    }

    public int getMirrorModifier(Axis axis) {
        if (axis == Axis.Z) {
            return (int) getScaleLR().getChaseTarget();
        }
        return (int) getScaleFB().getChaseTarget();
    }

    public float getCurrentRotation() {
        float pt = AnimationTickHolder.getPartialTicks();
        return normalizedRotation(rotation.getValue(pt), getScaleFB().getValue(pt), getScaleLR().getValue(pt));
    }

    public void tick() {
        prevChasingPos = chasingPos;
        chasingPos = VecHelper.lerp(0.45f, chasingPos, Vec3.atLowerCornerOf(target));
        getScaleLR().tickChaser();
        getScaleFB().tickChaser();
        rotation.tickChaser();
    }

    public void flip(Axis axis) {
        if (axis == Axis.X) {
            getScaleLR().updateChaseTarget(getScaleLR().getChaseTarget() * -1);
        }
        if (axis == Axis.Z) {
            getScaleFB().updateChaseTarget(getScaleFB().getChaseTarget() * -1);
        }
    }

    public void rotate90(boolean clockwise) {
        rotation.updateChaseTarget(rotation.getChaseTarget() + (clockwise ? -90 : 90));
    }

    public void move(int xIn, int yIn, int zIn) {
        moveTo(target.offset(xIn, yIn, zIn));
    }

    public void startAt(BlockPos pos) {
        chasingPos = Vec3.atLowerCornerOf(pos);
        prevChasingPos = chasingPos;
        moveTo(pos);
    }

    public void moveTo(BlockPos pos) {
        target = pos;
    }

    public void moveTo(int xIn, int yIn, int zIn) {
        moveTo(new BlockPos(xIn, yIn, zIn));
    }

    public LerpedFloat getScaleFB() {
        return scaleFrontBack;
    }

    public LerpedFloat getScaleLR() {
        return scaleLeftRight;
    }

}