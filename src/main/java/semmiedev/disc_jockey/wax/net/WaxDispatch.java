package semmiedev.disc_jockey.wax.net;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/** 服务端分块摊发: 每 tick 每任务最多 2 块, 避免 setTheItem 一次性发包风暴. */
public final class WaxDispatch {
    private static final int CHUNK = 1048576;
    private static final int PER_TICK = 2;
    private static final List<Job> JOBS = new ArrayList<>();

    private WaxDispatch() {}

    public static void enqueue(UUID id, List<ServerPlayer> players, byte[] data, int total) {
        JOBS.add(new Job(id, new ArrayList<>(players), data, total));
    }

    public static void tick() {
        if (JOBS.isEmpty()) return;
        Iterator<Job> it = JOBS.iterator();
        while (it.hasNext()) {
            Job job = it.next();
            int sent = 0;
            while (job.next < job.total && sent < PER_TICK) {
                int start = job.next * CHUNK;
                int end = Math.min(start + CHUNK, job.data.length);
                byte[] chunk = Arrays.copyOfRange(job.data, start, end);
                for (ServerPlayer p : job.players) {
                    if (!p.isRemoved()) {
                        ServerPlayNetworking.send(p, new WaxChunkSignal(job.id, job.next, chunk));
                    }
                }
                job.next++;
                sent++;
            }
            if (job.next >= job.total) it.remove();
        }
    }

    private static final class Job {
        final UUID id;
        final List<ServerPlayer> players;
        final byte[] data;
        final int total;
        int next;
        Job(UUID id, List<ServerPlayer> players, byte[] data, int total) {
            this.id = id; this.players = players; this.data = data; this.total = total;
        }
    }
}