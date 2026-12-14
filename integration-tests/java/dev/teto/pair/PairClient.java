package dev.teto.pair;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

import static dev.teto.pair.Pair.*;

public final class PairClient implements ClientModInitializer {
    private static final int STABLE_TICKS = 5;
    private Phase phase;
    private Pair pair;
    private int stable;
    private int waiting;
    private int changes;
    private int silentTicks;
    private boolean gold;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                tick(client);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private void tick(Minecraft client) throws IOException {
        if (Files.exists(SYNC.resolve("done"))) {
            client.stop();
            return;
        }
        if (client.level == null || client.player == null) return;
        var name = client.player.getGameProfile().name();
        if (phase == null) phase = name.equals("PairFirst") ? Phase.TERRAIN : Phase.BOTH;
        if (phase == Phase.SAMPLED && !Files.exists(SYNC.resolve(phase.name()))) {
            // Client ticks can coalesce updates. Both chunks must still keep changing together.
            var next = gold ? Blocks.IRON_BLOCK : Blocks.GOLD_BLOCK;
            if (client.level.getBlockState(pair.plot().east()).is(next)
                    && client.level.getBlockState(pair.plot().east(SPAN - 1)).is(next)) {
                gold = !gold;
                changes++;
                silentTicks = 0;
            } else if (++silentTicks > 100) {
                throw new AssertionError("No matching plot updates for five seconds: " + name);
            }
            return;
        }
        if (!Files.exists(SYNC.resolve(phase.name())) || stable == STABLE_TICKS) return;
        if (pair == null && phase != Phase.TERRAIN) pair = Pair.read();
        client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(SITE));
        var target = phase.barrel(pair);
        boolean away = phase.separated() && name.equals("PairLate");
        boolean observed = away
                ? client.player.blockPosition().equals(REMOTE) && SubLevelContainer.getContainer(client.level).getAllSubLevels().isEmpty()
                : client.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getBlockPos().equals(target) && Pair.matches(client.level, phase, pair);
        int expectedPlayers = phase.bothObservers() && !phase.separated() ? 2 : 1;
        if (!observed || client.level.players().size() != expectedPlayers) {
            stable = 0;
            if (++waiting % 100 == 0) {
                System.out.println("TETO_PAIR_PENDING " + name + " " + phase + " players=" + client.level.players().size()
                        + " hit=" + client.hitResult + " expected=" + target + " blocks=" + client.level.getBlockState(target)
                        + " / " + client.level.getBlockState(target.above()) + " end=" + client.level.getBlockState(target.east(SPAN))
                        + " position=" + client.player.blockPosition());
            }
            return;
        }
        if (++stable < STABLE_TICKS) return;
        if (phase == Phase.SAMPLED) {
            if (changes < 2) throw new AssertionError("Missing plot transitions for " + name);
            System.out.println("TETO_PAIR_CHANGES " + name + " " + changes);
        }
        System.out.println("TETO_PAIR_SEEN " + name + " " + phase + " " + pair);
        Files.createFile(SYNC.resolve(name + "-" + phase));
        if (phase != Phase.RESTORED) {
            waiting = 0;
            phase = Phase.values()[phase.ordinal() + 1];
            stable = 0;
        }
    }
}
