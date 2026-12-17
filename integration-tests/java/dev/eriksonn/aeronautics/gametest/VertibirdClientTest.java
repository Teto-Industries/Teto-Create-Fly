package dev.eriksonn.aeronautics.gametest;

import dev.eriksonn.aeronautics.content.blocks.propeller.bearing.contraption.PropellerBearingContraptionEntity;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class VertibirdClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            context.waitFor(mc -> mc.player != null && mc.gui.screen() == null);
            var origin = new BlockPos(1, 50, 1);
            var viewer = origin.offset(25, 12, 9);
            var feet = Vec3.atBottomCenterOf(viewer);
            var server = world.getServer();
            server.runOnServer(s -> {
                s.overworld().setBlockAndUpdate(viewer.below(), Blocks.STONE.defaultBlockState());
                s.getPlayerList().getPlayers().getFirst().teleportTo(feet.x, feet.y, feet.z);
            });
            context.waitFor(mc -> mc.player.position().distanceToSqr(feet) < 0.01);
            context.runOnClient(mc -> mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(origin.offset(8, 5, 9))));
            context.waitTicks(35);
            var empty = context.takeScreenshot("vb01-empty");
            var rig = server.computeOnServer(s -> VertibirdFlight.place(s.overworld(), origin));
            try {
                context.waitTicks(15);
                server.runOnServer(s -> rig.start());
                context.waitTicks(12);
                server.runOnServer(s -> rig.fuel());
                var hubs = server.computeOnServer(s -> rig.hubs());
                context.waitTicks(60);
                server.runOnServer(s -> rig.checkDrive());
                var before = context.computeOnClient(mc -> hubs.stream().map(hub -> blade(mc.level, hub)).toList());
                var expected = server.computeOnServer(s -> {
                    var sections = new HashSet<HullSection>();
                    for (var body : SubLevelContainer.getContainer(s.overworld()).getAllSubLevels()) {
                        for (var holder : body.getPlot().getLoadedChunks()) {
                            var chunk = holder.getChunk();
                            var pos = chunk.getPos();
                            for (int i = 0; i < chunk.getSections().length; i++) {
                                if (!chunk.getSections()[i].hasOnlyAir()) {
                                    int y = chunk.getSectionYFromSectionIndex(i);
                                    sections.add(new HullSection(body.getUniqueId(), SectionPos.asLong(pos.x(), y, pos.z())));
                                }
                            }
                        }
                    }
                    if (sections.size() != 7) throw new AssertionError("Unexpected VB-01 server hull: " + sections);
                    return Set.copyOf(sections);
                });
                context.runOnClient(mc -> checkHull(mc.level, expected));
                var first = context.takeScreenshot("vb01-flight");
                context.waitTicks(8);
                var second = context.takeScreenshot("vb01-turned");
                context.runOnClient(mc -> {
                    for (int i = 0; i < hubs.size(); i++) {
                        var after = blade(mc.level, hubs.get(i));
                        var start = before.get(i);
                        if (!start.id.equals(after.id) || !(Math.abs(start.angle - after.angle) > 3)) {
                            throw new AssertionError("Missing or stalled VB-01 rotor: " + start + " -> " + after);
                        }
                    }
                });
                // Center fuselage against empty sky; compare each outboard rotor separately.
                checkPixels(empty, first, 42, 58, 44, 61, 20);
                checkPixels(first, second, 20, 42, 25, 50, 1);
                checkPixels(first, second, 58, 80, 25, 50, 1);
                server.runOnServer(s -> rig.checkDrive());
            } finally {
                server.runOnServer(s -> rig.close());
            }
        }
        AirAnchorRotorClientTest.run(context);
    }

    private record HullSection(UUID owner, long node) {}

    private static void checkHull(ClientLevel level, Set<HullSection> expected) {
        // Several sections receive light and machinery changes every few frames.
        // Visible rotors alone do not prove that the fuselage ever finished building.
        var ready = new HashSet<HullSection>();
        for (ClientSubLevel body : SubLevelContainer.getContainer(level).getAllSubLevels()) {
            for (var holder : body.getPlot().getLoadedChunks()) {
                var chunk = holder.getChunk();
                var pos = chunk.getPos();
                var sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i].hasOnlyAir()) continue;
                    int y = chunk.getSectionYFromSectionIndex(i);
                    if (!body.getRenderData().isSectionCompiled(pos.x(), y, pos.z())) {
                        throw new AssertionError("Uncompiled VB-01 hull section " + pos + " at " + y);
                    }
                    ready.add(new HullSection(body.getUniqueId(), SectionPos.asLong(pos.x(), y, pos.z())));
                }
            }
        }
        if (!ready.equals(expected)) throw new AssertionError("Expected " + expected + ", got " + ready);
        System.out.println("TETO_GPU VB-01 readySections=" + ready.size());
    }

    private record Blade(UUID id, float angle) {}

    private static Blade blade(ClientLevel level, BlockPos hub) {
        var rotors = level.getEntitiesOfClass(PropellerBearingContraptionEntity.class, new AABB(hub).inflate(2));
        if (rotors.size() != 1 || !rotors.getFirst().isAlive() || rotors.getFirst().getContraption() == null
                || rotors.getFirst().getContraption().getBlocks().size() < 12) {
            throw new AssertionError("Incomplete client VB-01 rotor at " + hub);
        }
        // Entity extraction queries readiness outside the terrain pass, where Iris
        // can expose a different vertex format despite the same active pipeline.
        var section = SectionPos.of(rotors.getFirst().blockPosition());
        if (!(Sable.HELPER.getContaining(level, hub) instanceof ClientSubLevel body)
                || !body.getRenderData().isSectionCompiled(section.x(), section.y(), section.z())) {
            throw new AssertionError("VB-01 rotor section not ready at extraction: " + section);
        }
        return new Blade(rotors.getFirst().getUUID(), rotors.getFirst().getAngle(1));
    }

    private static void checkPixels(Path before, Path after, int left, int right, int top, int bottom, int percent) {
        try {
            var a = ImageIO.read(before.toFile());
            var b = ImageIO.read(after.toFile());
            int changed = 0;
            int samples = 0;
            for (int y = top * a.getHeight() / 100; y < bottom * a.getHeight() / 100; y++) {
                for (int x = left * a.getWidth() / 100; x < right * a.getWidth() / 100; x++) {
                    samples++;
                    if (Math.abs((a.getRGB(x, y) & 255) - (b.getRGB(x, y) & 255)) > 40) changed++;
                }
            }
            if (changed * 100 < samples * percent) {
                throw new AssertionError("VB-01 region x=" + left + ": only " + changed + "/" + samples + " pixels changed");
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
