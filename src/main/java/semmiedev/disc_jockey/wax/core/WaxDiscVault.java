package semmiedev.disc_jockey.wax.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public class WaxDiscVault {
   private static Path getDir(MinecraftServer server) {
      Path dir = server.getWorldPath(LevelResource.ROOT).resolve("custom_disc/discs");

      try {
         Files.createDirectories(dir);
      } catch (IOException var3) {
      }

      return dir;
   }

   public static boolean save(MinecraftServer server, String id, byte[] data) {
      try {
         Path file = getDir(server).resolve(id + ".dat");
         if (Files.exists(file)) {
            return false;
         }

         Files.write(file, data);
         return true;
      } catch (IOException e) {
         return false;
      }
   }

   public static byte[] load(MinecraftServer server, String id) {
      try {
         return Files.readAllBytes(getDir(server).resolve(id + ".dat"));
      } catch (IOException e) {
         return new byte[0];
      }
   }
}
