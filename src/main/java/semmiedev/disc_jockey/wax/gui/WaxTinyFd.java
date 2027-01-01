package semmiedev.disc_jockey.wax.gui;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** DJ_264_NEO: place the bundled tinyfd native where LWJGL Library can reach it. */
public final class WaxTinyFd {
   private static boolean done;
   private static final String RES = "/windows/x64/org/lwjgl/tinyfd/lwjgl_tinyfd.dll";
   private static final String BUNDLED = "windows/x64/org/lwjgl/tinyfd/lwjgl_tinyfd.dll";

   public static synchronized void ensure() {
      if (done) return;
      done = true;
      try {
         String ex = System.getProperty("org.lwjgl.system.SharedLibraryExtractPath");
         String lp = System.getProperty("java.library.path");
         System.out.println("[wax] tinyfd ensure start extractPath=" + ex + " libraryPath=" + lp);
         byte[] dll;
         try (InputStream in = WaxTinyFd.class.getResourceAsStream(RES)) {
            if (in == null) { System.out.println("[wax] tinyfd resource NOT FOUND " + RES); return; }
            dll = in.readAllBytes();
         }
         System.out.println("[wax] tinyfd resource bytes=" + dll.length);
         if (ex != null && !ex.isEmpty()) put(dll, Path.of(ex).resolve(BUNDLED));
         if (lp != null) {
            for (String d : lp.split(";")) {
               if (d.isEmpty()) continue;
               put(dll, Path.of(d).resolve(BUNDLED));
               put(dll, Path.of(d).resolve("lwjgl_tinyfd.dll"));
            }
         }
         System.out.println("[wax] tinyfd ensure done");
      } catch (Throwable t) {
         System.out.println("[wax] tinyfd ensure FAILED " + t);
      }
   }

   private static void put(byte[] data, Path target) {
      try {
         Files.createDirectories(target.getParent());
         if (Files.exists(target) && Files.size(target) == data.length) {
            System.out.println("[wax] tinyfd already " + target);
            return;
         }
         Files.write(target, data);
         System.out.println("[wax] tinyfd placed " + target + " (" + data.length + ")");
      } catch (Throwable t) {
         System.out.println("[wax] tinyfd place failed " + target + " : " + t);
      }
   }
}
