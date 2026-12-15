package dev.teto.pair;

import dev.ryanhcode.sable.sublevel.SubLevel;
import org.joml.Vector3d;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Compare independently sampled peaks, not simultaneous ticks across asynchronous clients. */
final class PairFlights {
    private final Map<UUID, Peak> peaks = new HashMap<>();
    private final Map<UUID, Received> received = new HashMap<>();
    private final Vector3d wing = new Vector3d();

    private static final class Peak {
        double altitude;
        double pointer;
        int samples;
        double roll;
    }

    private static final class Received {
        double altitude = Double.NEGATIVE_INFINITY;
        int tick;
        int samples;
    }

    void receive(UUID id, int tick, double altitude) {
        var peak = received.computeIfAbsent(id, key -> new Received());
        peak.samples++;
        if (altitude > peak.altitude) {
            peak.altitude = altitude;
            peak.tick = tick;
        }
    }

    void sample(SubLevel body, double pointer) {
        var pose = body.logicalPose();
        var peak = peaks.computeIfAbsent(body.getUniqueId(), id -> new Peak());
        peak.samples++;
        if (pose.position().y() >= peak.altitude) peak.pointer = pointer;
        peak.altitude = Math.max(peak.altitude, pose.position().y());
        pose.orientation().transform(wing.set(1, 0, 0));
        peak.roll = Math.max(peak.roll, Math.toDegrees(Math.atan2(wing.y, wing.x)));
    }

    void publish() throws IOException {
        var lines = new StringBuilder();
        for (var entry : peaks.entrySet()) {
            var peak = entry.getValue();
            if (!(peak.altitude > 165 && peak.roll > 20)) throw new AssertionError("No banked climb: "
                    + entry.getKey() + " y=" + peak.altitude + " roll=" + peak.roll);
            lines.append(entry.getKey()).append(' ').append(peak.altitude).append(' ').append(peak.roll).append('\n');
        }
        Files.writeString(Pair.SYNC.resolve("flights"), lines);
    }

    void verify(String name, int expected) throws IOException {
        var flights = Files.readAllLines(Pair.SYNC.resolve("flights"));
        if (flights.size() != expected || peaks.size() != expected) {
            throw new AssertionError(name + " client=" + peaks.size() + " server=" + flights.size() + " expected=" + expected);
        }
        double heightError = 0;
        String worst = null;
        double rollError = 0;
        for (var flight : flights) {
            var fields = flight.split(" ");
            var id = UUID.fromString(fields[0]);
            var peak = peaks.get(id);
            if (peak == null) throw new AssertionError("Missing flight on " + name + ": " + flight);
            double delta = peak.altitude - Double.parseDouble(fields[1]);
            var snapshots = received.get(id);
            if (snapshots == null) throw new AssertionError("Missing snapshots on " + name + ": " + id);
            if (worst == null || Math.abs(delta) > heightError || Double.isNaN(delta)) {
                worst = fields[0] + " server=" + fields[1] + " client=" + peak.altitude
                        + " clientMinusServer=" + delta + " samples=" + peak.samples
                        + " received=" + snapshots.altitude + " receivedTick=" + snapshots.tick
                        + " pointerAtLogicalPeak=" + peak.pointer + " snapshots=" + snapshots.samples;
            }
            heightError = Math.max(heightError, Math.abs(delta));
            rollError = Math.max(rollError, Math.abs(peak.roll - Double.parseDouble(fields[2])));
        }
        System.out.println("TETO_PAIR_FLIGHTS " + name + " " + peaks.size() + "/" + expected
                + " maxHeightError=" + heightError + " maxRollError=" + rollError + " worst=" + worst);
        if (!(heightError <= 1 && rollError <= 5)) throw new AssertionError("Divergent flight on " + name + ": highest altitude error " + worst);
    }
}
