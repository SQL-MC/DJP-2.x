package semmiedev.disc_jockey.wax.net;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class WaxTransferBuffer {
   private static final long TIMEOUT_MS = 10000L;
   private static final int MAX_TOTAL = 67108864;
   private static final Map<UUID, WaxTransferBuffer.Entry> buffers = new HashMap<>();

   public static boolean accept(UUID id, int index, int total, byte[] chunk) {
      WaxTransferBuffer.Entry entry = buffers.computeIfAbsent(id, k -> new WaxTransferBuffer.Entry(new byte[total][], System.currentTimeMillis(), total, 0));
      if (entry.chunks.length == total && index >= 0 && index < total) {
         if (entry.chunks[index] != null) {
            return true;
         }

         entry.chunks[index] = chunk;
         int received = 0;

         for (byte[] c : entry.chunks) {
            if (c != null) {
               received++;
            }
         }

         buffers.put(id, new WaxTransferBuffer.Entry(entry.chunks, entry.startTime, total, received));
         return received == total;
      } else {
         return false;
      }
   }

   public static byte[] assemble(UUID id) {
      WaxTransferBuffer.Entry entry = buffers.remove(id);
      if (entry != null && entry.received == entry.expected) {
         int totalSize = 0;

         for (byte[] c : entry.chunks) {
            totalSize += c.length;
         }

         if (totalSize > 67108864) {
            return null;
         }

         byte[] full = new byte[totalSize];
         int offset = 0;

         for (int i = 0; i < entry.expected; i++) {
            System.arraycopy(entry.chunks[i], 0, full, offset, entry.chunks[i].length);
            offset += entry.chunks[i].length;
         }

         return full;
      } else {
         return null;
      }
   }

   public static void cleanExpired() {
      long now = System.currentTimeMillis();
      buffers.entrySet().removeIf(e -> now - e.getValue().startTime > 10000L);
   }

   private record Entry(byte[][] chunks, long startTime, int expected, int received) {
   }
}
