package semmiedev.disc_jockey.wax.gui;

import semmiedev.disc_jockey.wax.audio.WaxAudioDecoder;
import semmiedev.disc_jockey.wax.net.WaxUploadChunk;
import semmiedev.disc_jockey.wax.net.WaxImportDone;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.ScrollableLayout.ReserveStrategy;
import net.minecraft.client.gui.layouts.FrameLayout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

public class WaxImportScreen extends Screen {
   private static final int MAX_SIZE = 67108864;
   private static final int CS = 1048576;
   private static final int MAX_FORM_WIDTH = 300;
   private static final int CONTROL_HEIGHT = 20;
   private static final int MARGIN = 8;
   private static final int PADDING = 10;
   private static final int SCROLLBAR_SPACE = 10;
   private static final Component NO_FILE = Component.translatable("gui.wax.status.no_file");
   private static final Component TOO_LARGE = Component.translatable("gui.wax.status.too_large", new Object[]{64});
   private static final Component UNSUPPORTED = Component.translatable("gui.wax.status.unsupported");
   private static final String CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
   private static final SecureRandom RNG = new SecureRandom();
   private EditBox nameField;
   private Path selectedFile;
   private Component statusText = Component.empty();
   private boolean loop = true;
   private int range = 64;
   private int refDistance = 16;
   private int loopDelay;
   private StringWidget fileLabel;
   private MultiLineTextWidget statusLabel;
   private ScrollableLayout viewport;
   private final String discId;

   public WaxImportScreen() {
      super(Component.translatable("gui.wax.import.title"));
      StringBuilder sb = new StringBuilder(6);

      for (int i = 0; i < 6; i++) {
         sb.append(
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
               .charAt(RNG.nextInt("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".length()))
         );
      }

      this.discId = sb.toString();
   }

   protected void init() {
      if (!semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled()) { this.onClose(); return; }
      String songName = this.nameField == null ? "" : this.nameField.getValue();
      int fullWidth = Math.max(1, Math.min(440, this.width - 40));
      int controlWidth = Math.max(1, (fullWidth - 14) / 2);
      String[] tracks = vanillaTracks();
      LinearLayout root = LinearLayout.vertical().spacing(10);
      root.addChild(this.wrappedText(this.title, fullWidth).setCentered(true), settings -> settings.alignHorizontallyCenter());

      LinearLayout columns = LinearLayout.horizontal().spacing(14);
      LinearLayout left = LinearLayout.vertical().spacing(6);
      LinearLayout right = LinearLayout.vertical().spacing(6);

      Component nameLabel = Component.translatable("gui.wax.song_name");
      left.addChild(this.wrappedText(nameLabel, controlWidth));
      this.nameField = new EditBox(this.font, 0, 0, controlWidth, 20, nameLabel);
      this.nameField.setMaxLength(32);
      this.nameField.setValue(songName);
      String hint = Component.translatable("gui.wax.name_hint").getString();
      this.nameField.setHint(Component.literal(this.font.plainSubstrByWidth(hint, Math.max(0, controlWidth - 10))).withStyle(ChatFormatting.DARK_GRAY));
      left.addChild(this.nameField);

      left.addChild(this.wrappedText(Component.translatable("gui.wax.audio_file"), controlWidth));
      this.fileLabel = new StringWidget(Component.empty(), this.font).setMaxWidth(Math.max(1, controlWidth - 1));
      this.updateFileLabel();
      left.addChild(this.fileLabel);
      left.addChild(Button.builder(Component.translatable("gui.wax.import_button"), button -> this.openFileDialog()).bounds(0, 0, controlWidth, 20).build());
      left.addChild(this.wrappedText(Component.translatable("gui.wax.mono_only").withStyle(ChatFormatting.GRAY), controlWidth));

      WaxImportScreen.IntSlider refSlider = new WaxImportScreen.IntSlider(
         controlWidth, 0, 128, 8, "gui.wax.value.blocks", value -> this.refDistance = Math.min(value, this.range), () -> this.refDistance
      );
      WaxImportScreen.IntSlider rangeSlider = new WaxImportScreen.IntSlider(controlWidth, 16, 256, 16, "gui.wax.value.blocks", value -> {
         this.range = value;
         this.refDistance = Math.min(this.refDistance, this.range);
         refSlider.refresh();
      }, () -> this.range);
      this.addSlider(right, "gui.wax.range", rangeSlider, controlWidth);
      this.addSlider(right, "gui.wax.ref_distance", refSlider, controlWidth);
      WaxImportScreen.IntSlider delaySlider = new WaxImportScreen.IntSlider(
         controlWidth, 0, 60, 5, "gui.wax.value.seconds", value -> this.loopDelay = value, () -> this.loopDelay
      );
      delaySlider.active = this.loop;
      right.addChild(CycleButton.onOffBuilder(this.loop).create(0, 0, controlWidth, 20, Component.translatable("gui.wax.loop"), (button, value) -> {
         this.loop = value;
         delaySlider.active = value;
      }));
      this.addSlider(right, "gui.wax.loop_delay", delaySlider, controlWidth);

      int statusHeight = Math.max(
         this.wrappedText(NO_FILE, controlWidth).getHeight(),
         Math.max(this.wrappedText(TOO_LARGE, controlWidth).getHeight(), this.wrappedText(UNSUPPORTED, controlWidth).getHeight())
      );
      FrameLayout statusRow = new FrameLayout(controlWidth, statusHeight);
      this.statusLabel = this.wrappedText(this.statusText, controlWidth);
      statusRow.addChild(this.statusLabel, settings -> settings.align(0.0F, 0.0F));
      left.addChild(statusRow);

      columns.addChild(left);
      columns.addChild(right);
      root.addChild(columns);

      LinearLayout buttons = LinearLayout.horizontal().spacing(6);
      int bw = Math.max(1, (fullWidth - 18) / 4);
      buttons.addChild(Button.builder(Component.translatable("gui.wax.confirm"), button -> this.confirm()).bounds(0, 0, bw, 20).build());
      buttons.addChild(Button.builder(
          Component.literal(this.vanillaPick < 0 ? "Vanilla" : "Vanilla: " + tracks[this.vanillaPick]), // DJ_263_NATIVE
         button -> {
             if (tracks.length == 0) { this.setStatus(Component.literal("No minecraft:music.* sound events found")); return; } // DJ_263_NATIVE
             this.vanillaPick = (this.vanillaPick + 1) % tracks.length; // DJ_263_NATIVE: 原生循环切换, 不进 CDScreen
            int vi = (this.vanillaPick >= 0 && this.vanillaPick < tracks.length) ? this.vanillaPick : 0; // DJ_263_CLAMP
            button.setMessage(Component.literal("Vanilla: " + tracks[this.vanillaPick]));
            this.setStatus(Component.literal("Selected: " + tracks[this.vanillaPick] + " -> Confirm to burn"));
         }
      ).bounds(0, 0, bw, 20).build());
      buttons.addChild(CycleButton.onOffBuilder(semmiedev.disc_jockey.wax.core.WaxToggle.isEnabled())
         .create(0, 0, bw, 20, Component.literal("Custom Discs"), (button, value) -> {
            semmiedev.disc_jockey.wax.core.WaxToggle.setEnabled(value);
            this.setStatus(Component.literal("Custom Discs: " + (value ? "ON" : "OFF")));
         }));
        buttons.addChild(Button.builder(Component.literal("Songs (GUI)"), b -> { this.setStatus(Component.literal("\u5f00\u59cb\u52a0\u8f7d\u2026")); semmiedev.disc_jockey.Main.openScreenOnNextTick(new semmiedev.disc_jockey.gui.screen.DiscJockeyCDScreen(this)); }).bounds(0, 0, bw, 20).build()); // DJ_263_GUI2
      root.addChild(buttons);

      this.viewport = new ScrollableLayout(this.minecraft, root, Math.max(1, this.height - 36));
      this.viewport.arrangeElements();
      FrameLayout.centerInRectangle(this.viewport, 0, 0, this.width, this.height);
      this.viewport.visitWidgets(x$0 -> this.addRenderableWidget(x$0));
   }

   private MultiLineTextWidget wrappedText(Component text, int controlWidth) {
      return new MultiLineTextWidget(text, this.font).setMaxWidth(controlWidth);
   }

   private void addSlider(LinearLayout form, String labelKey, WaxImportScreen.IntSlider slider, int controlWidth) {
      LinearLayout row = LinearLayout.vertical().spacing(3);
      row.addChild(this.wrappedText(Component.translatable(labelKey), controlWidth));
      row.addChild(slider);
      form.addChild(row);
   }

   private int vanillaPick = -1;

   private static String[] CACHED_TRACKS;

   /** 运行时枚举全部 minecraft:music.* / minecraft:music_disc.*, 不硬编码. */
   public static String[] vanillaTracks() {
      if (CACHED_TRACKS != null) return CACHED_TRACKS;
      java.util.Set<String> ids = new java.util.LinkedHashSet<>();
      try {
         Object reg = net.minecraft.core.registries.BuiltInRegistries.class.getField("SOUND_EVENT").get(null);
         for (java.lang.reflect.Method mm : reg.getClass().getMethods()) {
            if (mm.getParameterCount() != 0 || !java.util.Set.class.isAssignableFrom(mm.getReturnType())) continue;
            Object set = mm.invoke(reg);
            if (!(set instanceof java.util.Set<?>)) continue;
            for (Object k : (java.util.Set<?>) set) {
               if (k == null) continue;
               String v = k.toString();
               int colon = v.indexOf(':');
               String p = colon >= 0 ? v.substring(colon + 1) : v;
               if (colon >= 0 && (p.startsWith("music.") || p.startsWith("music_disc."))) ids.add(v);
            }
         }
      } catch (Throwable ignored) {}
      if (ids.isEmpty()) {
         try {
            for (java.lang.reflect.Field f : Class.forName("net.minecraft.sounds.SoundEvents").getFields()) {
               if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
               String nm = f.getName();
               if (!nm.startsWith("MUSIC_")) continue;
               String rest = nm.substring(6).toLowerCase();
               String p = rest.startsWith("disc_") ? "music_disc." + rest.substring(5) : "music." + rest;
               ids.add("minecraft:" + p);
            }
         } catch (Throwable ignored) {}
      }
      java.util.List<String> list = new java.util.ArrayList<>(ids);
      java.util.Collections.sort(list);
      CACHED_TRACKS = list.toArray(new String[0]);
      return CACHED_TRACKS;
   }

   /** music_disc.* 若在 ITEM 注册表有对应物品, 直接给原版唱片, 不写 written_disc. */
   public static boolean hasVanillaDiscItem(String identifier) {
      String p = identifier.contains(":") ? identifier.substring(identifier.indexOf(':') + 1) : identifier;
      if (!p.startsWith("music_disc.")) return false;
      String itemName = p.replace('.', '_');
      try {
         return net.minecraft.core.registries.BuiltInRegistries.ITEM
            .get(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", itemName)).isPresent();
      } catch (Throwable ignored) { return false; }
   }
   private void updateFileLabel() {
      boolean hasFile = this.selectedFile != null;
      Component file = hasFile
         ? Component.literal(this.selectedFile.getFileName().toString()).withStyle(ChatFormatting.GREEN)
         : Component.translatable("gui.wax.file_none").withStyle(ChatFormatting.GRAY);
      this.fileLabel.setMessage(file);
      this.fileLabel.setTooltip(hasFile ? Tooltip.create(file) : null);
   }

   private void setStatus(Component status) {
      this.statusText = status.copy().withStyle(ChatFormatting.RED);
      this.statusLabel.setMessage(this.statusText);
   }

   private void openFileDialog() {
      semmiedev.disc_jockey.wax.gui.WaxTinyFd.ensure();
      MemoryStack mem = MemoryStack.stackPush();

      label78: {
         label79: {
            label80: {
               try {
                  PointerBuffer f = mem.mallocPointer(4);
                  f.put(mem.UTF8("*.ogg")).put(mem.UTF8("*.mp3")).put(mem.UTF8("*.wav")).put(mem.UTF8("*.nbs")).flip();
                  String path = TinyFileDialogs.tinyfd_openFileDialog(
                     Component.translatable("gui.wax.dialog_title").getString(),
                     System.getProperty("user.home"),
                     f,
                     Component.translatable("gui.wax.dialog_filter").getString(),
                     false
                  );
                  if (path == null) {
                     break label79;
                  }

                  Path fp = Path.of(path);

                  byte[] data;
                  try {
                     data = Files.readAllBytes(fp);
                  } catch (IOException e) {
                     break label78;
                  }

                  if (data.length > 67108864) {
                     this.setStatus(TOO_LARGE);
                     break label80;
                  }

                  this.selectedFile = fp;
                  String n = fp.getFileName().toString();
                  String lower = n.toLowerCase();
                  if (lower.endsWith(".ogg") || lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".nbs")) {
                     n = n.substring(0, n.length() - 4);
                  }

                  this.nameField.setValue(n);
                  this.updateFileLabel();
                  this.setStatus(Component.empty());
               } catch (Throwable var10) {
                  if (mem != null) {
                     try {
                        mem.close();
                     } catch (Throwable var8) {
                        var10.addSuppressed(var8);
                     }
                  }

                  throw var10;
               }

               if (mem != null) {
                  mem.close();
               }

               return;
            }

            if (mem != null) {
               mem.close();
            }

            return;
         }

         if (mem != null) {
            mem.close();
         }

         return;
      }

      if (mem != null) {
         mem.close();
      }
   }

   private void confirm() {
      if (this.selectedFile == null && this.vanillaPick >= 0) {
         String[] tracks = vanillaTracks();
         if (tracks.length == 0) { this.setStatus(Component.literal("No minecraft:music.* sound events found")); return; }
         String trackId = tracks[this.vanillaPick];
         if (hasVanillaDiscItem(trackId)) {
            String itemName = trackId.substring(trackId.indexOf(':') + 1).replace('.', '_');
            semmiedev.disc_jockey.wax.net.WaxNetBridge.toServer(new semmiedev.disc_jockey.wax.net.WaxVanillaRequest(itemName));
            this.setStatus(Component.literal("Given: " + itemName));
            this.onClose();
            return;
         }
         byte[] data = semmiedev.disc_jockey.wax.audio.WaxVanillaPlay.wrap(trackId);
         String song = this.nameField.getValue().trim();
         if (song.isEmpty()) { song = trackId; }
         if (song.length() > 32) { song = song.substring(0, 32); }
         int ref = Math.min(this.refDistance, this.range);
         UUID uid = UUID.randomUUID();
         int total = (int)Math.ceil(data.length / 1048576.0);
         for (int i = 0; i < total; i++) {
            int s = i * 1048576;
            int e = Math.min(s + 1048576, data.length);
            byte[] c = new byte[e - s];
            System.arraycopy(data, s, c, 0, c.length);
            semmiedev.disc_jockey.wax.net.WaxNetBridge.toServer(new WaxUploadChunk(uid, i, total, c));
         }
         semmiedev.disc_jockey.wax.net.WaxNetBridge.toServer(new WaxImportDone(uid, song, this.range, ref, this.discId, this.loop, this.loopDelay));
         this.onClose();
         return;
      }
      if (this.selectedFile == null) {
         this.setStatus(NO_FILE);
      } else {
         String song = this.nameField.getValue().trim();
         if (song.isEmpty()) {
            song = Component.translatable("item.wax.written_disc").getString();
         }

         if (song.length() > 32) {
            song = song.substring(0, 32);
         }

         byte[] data;
         try {
            data = Files.readAllBytes(this.selectedFile);
         } catch (IOException e) {
            return;
         }

         if (this.selectedFile.getFileName().toString().toLowerCase().endsWith(".nbs")) {
            data = semmiedev.disc_jockey.wax.audio.WaxNbsBridge.wrap(data);
         }

         if (!WaxAudioDecoder.isSupported(data)) {
            this.setStatus(UNSUPPORTED);
         } else {
            int ref = Math.min(this.refDistance, this.range);
            UUID id = UUID.randomUUID();
            int total = (int)Math.ceil(data.length / 1048576.0);

            for (int i = 0; i < total; i++) {
               int s = i * 1048576;
               int e = Math.min(s + 1048576, data.length);
               byte[] c = new byte[e - s];
               System.arraycopy(data, s, c, 0, c.length);
               semmiedev.disc_jockey.wax.net.WaxNetBridge.toServer(new WaxUploadChunk(id, i, total, c));
            }

            semmiedev.disc_jockey.wax.net.WaxNetBridge.toServer(new WaxImportDone(id, song, this.range, ref, this.discId, this.loop, this.loopDelay));
            this.onClose();
         }
      }
   }

   public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float delta) {
      int x = this.viewport.getX() - 10;
      int y = this.viewport.getY() - 10;
      int panelWidth = this.viewport.getWidth() + 20;
      int panelHeight = this.viewport.getHeight() + 20;
      gfx.fill(x, y, x + panelWidth, y + panelHeight, 0xE00B2430);
      gfx.fill(x, y, x + panelWidth, y + 18, 0xE0173A48);
      gfx.outline(x, y, panelWidth, panelHeight, 0xFF39D0C0);
      super.extractRenderState(gfx, mouseX, mouseY, delta);
   }

   public boolean isPauseScreen() {
      return false;
   }

   private static class IntSlider extends AbstractSliderButton {
      private final int min;
      private final int max;
      private final int step;
      private final String valueKey;
      private final IntConsumer setter;
      private final IntSupplier getter;

      IntSlider(int width, int min, int max, int step, String valueKey, IntConsumer setter, IntSupplier getter) {
         super(0, 0, width, 20, Component.empty(), (double)(getter.getAsInt() - min) / (max - min));
         this.min = min;
         this.max = max;
         this.step = step;
         this.valueKey = valueKey;
         this.setter = setter;
         this.getter = getter;
         this.updateMessage();
      }

      void refresh() {
         this.value = (double)(this.getter.getAsInt() - this.min) / (this.max - this.min);
         this.updateMessage();
      }

      protected void updateMessage() {
         this.setMessage(Component.translatable(this.valueKey, new Object[]{this.getter.getAsInt()}));
      }

      protected void applyValue() {
         int chosen = Math.round((float)(this.min + this.value * (this.max - this.min)) / this.step) * this.step;
         chosen = Math.max(this.min, Math.min(this.max, chosen));
         this.setter.accept(chosen);
         int applied = this.getter.getAsInt();
         if (applied != chosen) {
            this.value = (double)(applied - this.min) / (this.max - this.min);
         }
      }
   }
}
