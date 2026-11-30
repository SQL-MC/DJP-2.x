package semmiedev.disc_jockey.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.input.MouseButtonEvent;
import semmiedev.disc_jockey.util.BlitCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import semmiedev.disc_jockey.Main;
import semmiedev.disc_jockey.Song;
import semmiedev.disc_jockey.Util;
import semmiedev.disc_jockey.mixin.EntryListWidgetAccessor;

public class SongListWidget extends AbstractSelectionList<SongListWidget.SongEntry> {
    
    public static java.util.function.Consumer<semmiedev.disc_jockey.Song> onProjectRequest = null;

    public SongListWidget(Minecraft client, int width, int height, int top, int itemHeight) {
        super(client, width, height, top, itemHeight);
    }

    public void safeClearEntries() {
        this.clearEntries();
    }

    public void safeReplaceEntries(java.util.Collection<SongListWidget.SongEntry> entries) {
        this.replaceEntries(entries);
    }

    @SuppressWarnings("unchecked")
    public java.util.List<SongListWidget.SongEntry> getModifiableChildren() {
        return (java.util.List<SongListWidget.SongEntry>) ((EntryListWidgetAccessor) this).getChildrenList();
    }

    
    public boolean revealSong(semmiedev.disc_jockey.Song target) {
        if (target == null) return false;
        java.util.List<SongListWidget.SongEntry> djKids = getModifiableChildren();
        for (int djI = 0; djI < djKids.size(); djI++) {
            SongListWidget.SongEntry djE = djKids.get(djI);
            if (djE == null || djE.song == null) continue;
            if (djE.song == target || (target.fileName != null && target.fileName.equals(djE.song.fileName))) {
                setSelected(djE);
                double djWant = (double) (djI * getItemHeight());
                for (Class<?> djC = getClass(); djC != null; djC = djC.getSuperclass()) {
                    try { java.lang.reflect.Method djM = djC.getDeclaredMethod("setScrollAmount", double.class); djM.setAccessible(true); djM.invoke(this, djWant); return true; } catch (Throwable djIgnored) {}
                }
                for (Class<?> djC = getClass(); djC != null; djC = djC.getSuperclass()) {
                    try { java.lang.reflect.Field djF = djC.getDeclaredField("scrollAmount"); djF.setAccessible(true); djF.setDouble(this, djWant); return true; } catch (Throwable djIgnored) {}
                }
                return true;
            }
        }
        return false;
    }
    public int getItemHeight() {
        return this.defaultEntryHeight;
    }

    @Override
    public int getRowWidth() {
        return width - 40;
    }

    @Override
    protected int scrollBarX() {
        return getX() + width - 12;
    }

    @Override
    public void setSelected(@Nullable SongListWidget.SongEntry entry) {
        SongListWidget.SongEntry selectedEntry = getSelected();
        if (selectedEntry != null) selectedEntry.selected = false;
        if (entry != null) entry.selected = true;
        super.setSelected(entry);
    }

    
    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
        SongEntry selected = this.getSelected();
        if (selected != null && selected.song != null) {
            
            output.add(NarratedElementType.TITLE, Component.literal(safeName(selected.song)));
        } else {
            output.add(NarratedElementType.TITLE, Component.translatable("disc_jockey.screen.select_song"));
        }
    }

    
    public static String safeName(Song s) {
        if (s == null) return "Untitled";
        String n = safePart(s.name);
        String f = safePart(s.fileName);
        String base = (f != null) ? stripExt(f) : null;
        if (n != null && !n.isEmpty()) {
            if (base != null && !base.isEmpty()) return n + " (" + base + ")";
            return n;
        }
        return (base != null && !base.isEmpty()) ? base : "Untitled";
    }

    
    private static String safePart(String t) {
        if (t == null) return null;
        String trimmed = t.trim();
        if (trimmed.isEmpty()) return null;
        for (int i = 0; i < trimmed.length(); i++) {
            if (trimmed.charAt(i) != '_') return trimmed;
        }
        return null; // 全是 '_'
    }

    private static String stripExt(String name) {
        return (name == null) ? "" : name.replaceAll("\\.(?i)(nbs|mid)$", "");
    }

    public static class SongEntry extends Entry<SongEntry> {
        private static final Identifier ICONS = Identifier.fromNamespaceAndPath(Main.MOD_ID, "textures/gui/icons.png");

        public final int index;
        public final Song song;

        public boolean selected, favorite;
        public SongListWidget songListWidget;
        private long lastClickedAt = Util.TIMESTAMP_UNINITIALIZED;

        
        
        

        public SongEntry(Song song, int index) {
            this.song = song;
            this.index = index;
        }

        @Override
        public void extractContent(GuiGraphicsExtractor context, int mouseX, int mouseY, boolean hovered, float deltaTicks) {
            
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.font == null) return;

            int x = this.getX();
            int y = this.getY();
            int entryWidth = this.getWidth();
            int entryHeight = this.getHeight();

            if (selected) {
                context.fill(x, y, x + entryWidth, y + entryHeight, 0xFFFFFF);
                context.fill(x + 1, y + 1, x + entryWidth - 1, y + entryHeight - 1, 0x000000);
            }

            
            
            context.fill(x + 15, y + 2, x + 28, y + 14, 0xFF1B5E20);
            context.text(mc.font, net.minecraft.network.chat.Component.literal("\u25b6"), x + 17, y + 2, selected ? 0xFFFFFFFF : 0xFF808080);
            context.text(mc.font, safeName(song), x + entryWidth / 2, y + 5, selected ? 0xFFFFFFFF : 0xFF808080);

            
            BlitCompat.blit(context, ICONS,
                    x + 2, y + 2,
                    (favorite ? 26 : 0) + (isOverFavoriteButton(mouseX, mouseY) || isOverProjectorButton(mouseX, mouseY) ? 13 : 0), 0,
                    13, 12,
                    52, 12);
        }

        public Component getNarrateText() {
            
            return Component.literal(safeName(song));
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
            double mouseX = click.x();
            double mouseY = click.y();
            int button = click.button();

            
            System.out.println("[DJ66] click x=" + mouseX + " y=" + mouseY + " proj=" + isOverProjectorButton(mouseX, mouseY) + " star=" + isOverFavoriteButton(mouseX, mouseY));
            if (isOverProjectorButton(mouseX, mouseY)) {
                System.out.println("[DJ66] HIT song=" + song);
                semmiedev.disc_jockey.gui.ProjectorAction.onClick(song);
                return true;
            }
            if (isOverFavoriteButton(mouseX, mouseY)) {
                favorite = !favorite;
                if (favorite) {
                    Main.config.favorites.add(song.fileName);
                } else {
                    Main.config.favorites.remove(song.fileName);
                }
                return true;
            }

            
            if (songListWidget == null) return false;

            if (songListWidget.getSelected() == this && lastClickedAt != -1L && Util.now() - lastClickedAt <= 350) {
                Main.SONG_PLAYER.start(this.song);
            } else {
                songListWidget.setSelected(this);
                lastClickedAt = Util.now();
            }
            return true;
        }

        private boolean isOverFavoriteButton(double mouseX, double mouseY) {
            int x = this.getX();
            int y = this.getY();
            return mouseX > x + 2 && mouseX < x + 15 && mouseY > y + 2 && mouseY < y + 14;
        }

        private boolean isOverProjectorButton(double mouseX, double mouseY) {
            int x = this.getX();
            int y = this.getY();
            return mouseX > x + 15 && mouseX < x + 28 && mouseY > y + 2 && mouseY < y + 14;
        }
    }
}
