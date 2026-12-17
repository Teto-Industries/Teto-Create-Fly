package com.zurrtum.create.client.infrastructure.particle;

import com.zurrtum.create.catnip.math.VecHelper;
import com.zurrtum.create.infrastructure.particle.AirParticleData;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SimpleAnimatedParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

public class AirParticle extends SimpleAnimatedParticle {

    private final Vec3 origin, target;
    private final float drag;

    private float twirlRadius, twirlAngleOffset;
    private Direction.Axis twirlAxis;

    protected AirParticle(
        ClientLevel world,
        AirParticleData data,
        double x,
        double y,
        double z,
        double dx,
        double dy,
        double dz,
        SpriteSet sprite,
        RandomSource random
    ) {
        super(world, x, y, z, sprite, random.nextFloat() * 0.5f);
        quadSize *= 0.75F;
        hasPhysics = false;

        setPos(x, y, z);
        origin = new Vec3(xo = x, yo = y, zo = z);
        target = origin.add(dx, dy, dz);
        drag = data.drag();

        twirlRadius = random.nextFloat() / 6;
        twirlAngleOffset = random.nextFloat() * 360;
        twirlAxis = random.nextBoolean() ? Direction.Axis.X : Direction.Axis.Z;

        // speed in m/ticks
        double length = new Vec3(dx, dy, dz).length();
        lifetime = Math.min((int) (length / data.speed()), 60);
        selectSprite(7);
        setAlpha(0.25f);

        if (length == 0) {
            remove();
            setAlpha(0);
        }
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }

        float progress = (float) Math.pow((float) age / lifetime, drag);
        float angle = (progress * 2 * 360 + twirlAngleOffset) % 360;
        Vec3 twirl = VecHelper.rotate(new Vec3(0, twirlRadius, 0), angle, twirlAxis);

        Vec3 next = origin.lerp(target, progress).add(twirl);
        xd = next.x - x;
        yd = next.y - y;
        zd = next.z - z;

        setSpriteFromAge(sprites);
        move(xd, yd, zd);
    }

    @Override
    public int getLightCoords(float partialTick) {
        BlockPos blockpos = BlockPos.containing(x, y, z);
        return level.isLoaded(blockpos) ? LightCoordsUtil.getLightCoords(level, blockpos) : 0;
    }

    private void selectSprite(int index) {
        setSprite(sprites.get(index, 8));
    }

    public static class Factory implements ParticleProvider<AirParticleData> {
        private final SpriteSet spriteSet;

        public Factory(SpriteSet animatedSprite) {
            spriteSet = animatedSprite;
        }

        @Override
        public Particle createParticle(
            AirParticleData data,
            ClientLevel worldIn,
            double x,
            double y,
            double z,
            double xSpeed,
            double ySpeed,
            double zSpeed,
            RandomSource random
        ) {
            return new AirParticle(worldIn, data, x, y, z, xSpeed, ySpeed, zSpeed, spriteSet, random);
        }
    }

}
