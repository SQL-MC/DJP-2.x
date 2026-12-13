package semmiedev.disc_jockey.gui;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import semmiedev.disc_jockey.Note;
import semmiedev.disc_jockey.Song;
import semmiedev.disc_jockey.gui.hud.BlocksOverlay;
public final class ProjectorAction {
  static void L(String s){ System.out.println("[DJ66] "+s); }
  static final ScheduledExecutorService EX=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"DJ66-Printer");t.setDaemon(true);return t;});
  static volatile boolean BUSY=false; static volatile int DONE=0,TOTAL=0;
  static void mainThread(Minecraft mc,Runnable r){
    try{ for(Method m:mc.getClass().getMethods()) if((m.getName().equals("execute")||m.getName().equals("tell"))&&m.getParameterCount()==1&&m.getParameterTypes()[0]==Runnable.class){m.invoke(mc,r);return;} }catch(Throwable t){L("mainThread "+t);}
    L("mainThread FALLBACK"); r.run();
  }
  static void later(Minecraft mc,Runnable r,long ms){EX.schedule(()->{try{mainThread(mc,r);}catch(Throwable t){L("later "+t);}},ms,TimeUnit.MILLISECONDS);}
  public static void msg(Minecraft mc,Component c,boolean b){
    L("MSG "+c.getString());
    try{ Object p=mc.player; if(p!=null) for(Class<?> k=p.getClass();k!=null;k=k.getSuperclass()) for(Method m:k.getDeclaredMethods())
      if((m.getName().equals("displayClientMessage")||m.getName().equals("sendSystemMessage"))&&m.getParameterCount()>=1){
        try{ m.setAccessible(true); if(m.getParameterCount()==1)m.invoke(p,c); else m.invoke(p,c,b); return; }catch(Throwable t){L("msg "+t);} }
    }catch(Throwable t){L("msg outer "+t);}
  }
  public static boolean perm(Minecraft mc,int level){
    try{ Object p=mc.player; if(p!=null) for(Class<?> k=p.getClass();k!=null;k=k.getSuperclass()) for(Method m:k.getDeclaredMethods())
      if((m.getName().equals("hasPermissions")||m.getName().equals("getPermissionLevel"))&&m.getParameterCount()<=1){
        try{ m.setAccessible(true); Object r=m.getParameterCount()==0?m.invoke(p):m.invoke(p,level);
             if(r instanceof Number)return ((Number)r).intValue()>=level; if(r instanceof Boolean)return (Boolean)r; }catch(Throwable t){L("perm "+t);} }
    }catch(Throwable t){L("perm outer "+t);} return false;
  }
  static Object call(Object o,String[] names,Object... a){
    if(o==null)return null;
    for(Class<?> k=o.getClass();k!=null;k=k.getSuperclass()) for(Method m:k.getDeclaredMethods()){
      boolean ok=false; for(String n:names) if(m.getName().equals(n)){ok=true;break;}
      if(!ok||m.getParameterCount()!=a.length)continue;
      try{ m.setAccessible(true); return m.invoke(o,a); }catch(Throwable t){L("call "+names[0]+" "+t);} }
    L("NO METHOD "+names[0]); return null;
  }
  static int num(Object o,int def){ return o instanceof Number?((Number)o).intValue():def; }
  static Object field(Object o,String... names){
    if(o==null)return null;
    for(Class<?> k=o.getClass();k!=null;k=k.getSuperclass()) for(Field f:k.getDeclaredFields()){
      for(String n:names) if(f.getName().equals(n)){ try{f.setAccessible(true);return f.get(o);}catch(Throwable t){L("field "+n+" "+t);} } }
    return null;
  }
  static boolean isCreative(LocalPlayer p){
    Object r=call(p,new String[]{"isCreative"}); if(r instanceof Boolean)return (Boolean)r;
    Object ab=call(p,new String[]{"getAbilities"}); Object ib=field(ab,"instabuild");
    return ib instanceof Boolean&&(Boolean)ib;
  }
  static boolean isHotbar(int slot){
    try{ Class<?> c=Class.forName("net.minecraft.world.entity.player.Inventory");
      for(Method m:c.getDeclaredMethods()) if(m.getName().equals("isHotbarSlot")&&m.getParameterCount()==1){
        m.setAccessible(true); Object r=m.invoke(null,slot); return r instanceof Boolean&&(Boolean)r; } }catch(Throwable t){L("isHotbar "+t);}
    return slot>=0&&slot<9;
  }
  static Object inventory(LocalPlayer p){ return call(p,new String[]{"getInventory"}); }
  static int countItem(Object v,ItemStack w){
    Object items=call(v,new String[]{"getNonEquipmentItems"});
    if(items instanceof List){ int n=0; for(Object o:(List<?>)items) if(o instanceof ItemStack){ ItemStack s=(ItemStack)o;
      if(!s.isEmpty()&&s.getItem()==w.getItem())n+=s.getCount(); } return n; }
    int sz=num(call(v,new String[]{"getContainerSize"}),36),n=0;
    for(int i=0;i<sz;i++){ Object r=call(v,new String[]{"getItem"},i); if(r instanceof ItemStack){ ItemStack s=(ItemStack)r;
      if(!s.isEmpty()&&s.getItem()==w.getItem())n+=s.getCount(); } } return n;
  }
  static void putInHand(Minecraft mc,LocalPlayer p,Object v,ItemStack want){
    boolean creative=isCreative(p);
    int slot=num(call(v,new String[]{"findSlotMatchingItem"},want),-1);
    if(creative){
      if(isHotbar(slot))call(v,new String[]{"setSelectedSlot"},slot);
      else if(slot<0){
        int s=num(call(v,new String[]{"getSuitableHotbarSlot"}),0);
        call(v,new String[]{"setSelectedSlot"},s);
        Object items=call(v,new String[]{"getNonEquipmentItems"});
        if(items instanceof List){ List<Object> li=(List<Object>)items;
          Object old=s<li.size()?li.get(s):null;
          if(old instanceof ItemStack&&!((ItemStack)old).isEmpty()){
            int free=num(call(v,new String[]{"getFreeSlot"}),-1); if(free>=0&&free<li.size())li.set(free,old); }
          if(s<li.size())li.set(s,want.copy()); }
      }else call(v,new String[]{"pickSlot"},slot);
      ItemStack held=p.getItemInHand(InteractionHand.MAIN_HAND);
      int sel=num(call(v,new String[]{"getSelectedSlot"}),0);
      call(mc.gameMode,new String[]{"handleCreativeModeItemAdd"},held,36+sel);
      L("CREATIVE PULL slot="+sel+" item="+want.getItem());
    }else if(isHotbar(slot)){ call(v,new String[]{"setSelectedSlot"},slot); L("SURVIVAL slot="+slot); }
    else{ call(v,new String[]{"setPickedItemToHand"},want); L("SURVIVAL nonhotbar"); }
  }
  static void rotate(Minecraft mc,LocalPlayer p,BlockPos target){
    try{
      double dx=target.getX()+0.5-p.getX(),dz=target.getZ()+0.5-p.getZ(),dy=target.getY()+0.5-(p.getY()+1.6);
      float yaw=(float)(Math.atan2(dz,dx)*180.0/Math.PI)-90.0f;
      float pitch=(float)(-Math.atan2(dy,Math.sqrt(dx*dx+dz*dz))*180.0/Math.PI);
      call(p,new String[]{"setYRot"},yaw); call(p,new String[]{"setXRot"},pitch);
      try{ Class<?> c=Class.forName("net.minecraft.network.protocol.game.ServerboundMovePlayerPacket$Rot");
        for(Constructor<?> ct:c.getDeclaredConstructors()) if(ct.getParameterCount()==4){
          try{ ct.setAccessible(true); Object rot=ct.newInstance(yaw,pitch,false,false);
               Object conn=field(p,"connection"); if(conn!=null){call(conn,new String[]{"send"},rot);L("ROT sent");} break;
          }catch(Throwable t){L("Rot ctor "+t);} }
      }catch(Throwable t){L("ROT "+t);}
    }catch(Throwable t){L("rotate "+t);}
  }
  static Block wax(Block b){
    try{
      String s=b.toString(); int a=s.indexOf("minecraft:");
      String path="";
      if(a>=0){ int e=a+10; while(e<s.length()){ char ch=s.charAt(e);
        if((ch>='a'&&ch<='z')||(ch>='0'&&ch<='9')||ch=='_'||ch=='/')e++; else break; }
        path=s.substring(a+10,e); }
      else path=s.toLowerCase();
      L("WAX PATH "+path);
      if(!path.contains("copper")||path.contains("waxed"))return b;
      String fld="WAXED_"+path.toUpperCase().replace('.','_');
      Block w=(Block)Blocks.class.getField(fld).get(null);
      if(w!=null&&w!=Blocks.AIR){L("WAX OK "+path+" -> "+fld);return w;}
      L("WAX MISS "+fld);
    }catch(Throwable t){L("WAX FAIL "+t);}
    return b;
  }
  static void clear(Minecraft mc,BlockPos pos){
    try{
      L("DIG "+pos+" was="+mc.level.getBlockState(pos).getBlock());
      call(mc.gameMode,new String[]{"startDestroyBlock"},pos,Direction.UP);
      call(mc.gameMode,new String[]{"stopDestroyBlock"});
    }catch(Throwable t){L("DIG FAIL "+t);}
  }
  static void use(Minecraft mc,ItemStack want,BlockPos anchor,Direction dir){
    try{
      LocalPlayer p=mc.player;
      putInHand(mc,p,inventory(p),want);
      rotate(mc,p,anchor);
      Vec3 c=Vec3.atCenterOf(anchor);
      Vec3 loc=c.add(dir.getStepX()*0.5,dir.getStepY()*0.5,dir.getStepZ()*0.5);
      mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,new BlockHitResult(loc,dir,anchor,false));
      L("USE "+want.getItem()+" anchor="+anchor+" dir="+dir+" -> "+anchor.relative(dir));
    }catch(Throwable t){L("USE FAIL "+t);}
  }
  static void closeGui(Minecraft mc){
    try{ for(Method m:Class.forName("semmiedev.disc_jockey.Main").getMethods())
      if(m.getName().equals("setScreenCompatStatic")&&m.getParameterCount()==2){m.invoke(null,mc,null);L("close via Main");return;} }catch(Throwable t){L("close Main "+t);}
    try{ for(Method m:mc.getClass().getMethods()) if(m.getName().equals("setScreen")&&m.getParameterCount()==1){m.invoke(mc,(Object)null);L("close via setScreen");return;} }catch(Throwable t){L("close mc "+t);}
    L("close FAIL");
  }
  public static void onClick(Object songObj){
    L("ENTER song="+songObj); if(BUSY){L("BUSY, ignore");return;} BUSY=true;
    try{
      Minecraft mc=Minecraft.getInstance();
      if(mc==null||mc.player==null||mc.level==null){L("ABORT null mc/player/level");BUSY=false;return;}
      if(!(songObj instanceof Song)){L("NOT A SONG");BUSY=false;return;}
      Song song=(Song)songObj; int ver=song.formatVersion&0xFF;
      Map<NoteBlockInstrument,TreeSet<Integer>> used=new LinkedHashMap<>();
      if(song.notes!=null) for(long n:song.notes){
        int raw=(int)((n>>Note.INSTRUMENT_SHIFT)&0xFF); int nid=((Note.extractNoteId(n)%25)+25)%25;
        NoteBlockInstrument inst=Note.fromNbs(ver,raw); if(inst==null)continue;
        used.computeIfAbsent(inst,k->new TreeSet<>()).add(nid);
      }
      L("MAP inst="+used.size()+" notes="+(song.notes==null?0:song.notes.length)+" ver="+ver);
      final BlockPos djCenter=mc.player.blockPosition(); final int djY=djCenter.getY();
      final List<int[]> ring=new ArrayList<>();
      for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){ int d2=dx*dx+dz*dz; if(d2<=1||d2>16)continue; ring.add(new int[]{dx,dz,d2}); }
      ring.sort(Comparator.comparingInt(a->a[2]));
      final int perLayer=ring.size();
      final List<Block> jobBase=new ArrayList<>();
      for(Map.Entry<NoteBlockInstrument,TreeSet<Integer>> e:used.entrySet()){
        final Block raw=Note.INSTRUMENT_BLOCKS.get(e.getKey());
        final Block b=wax((raw==null||raw==Blocks.AIR)?Blocks.DIRT:raw);
        for(Integer nid:e.getValue())jobBase.add(b);
      }
      int jobs=jobBase.size();
      int djLayers=(jobs+perLayer-1)/perLayer; if(djLayers<1)djLayers=1;
if(djLayers>2){L("LAYER CAP 2, jobs="+jobs+" perLayer="+perLayer+" remaining="+(jobs-2*perLayer));djLayers=2;
        msg(mc,Component.translatable("disc_jockey.projectoraction.nbs_too_large"),false);} 
      L("RING r=4 cells="+perLayer+" jobs="+jobs+" layers="+djLayers+" (note zone locked to r<=4)");
      List<Runnable> acts=new ArrayList<>(); Map<Block,Integer> need=new LinkedHashMap<>();
      for(int L=0;L<djLayers;L++){
        final int from=L*perLayer,to=Math.min(jobs,from+perLayer);
        for(int i=from;i<to;i++)need.merge(jobBase.get(i),1,Integer::sum);
        need.merge(Blocks.NOTE_BLOCK,to-from,Integer::sum);
        if(L==0){
          for(int i=from;i<to;i++){
            final int[] c=ring.get(i-from); final Block b=jobBase.get(i);
            final BlockPos g=djCenter.offset(c[0],-1,c[1]);
            acts.add(()->use(mc,b.asItem().getDefaultInstance(),g,Direction.UP));
          }
          for(int i=from;i<to;i++){
            final int[] c=ring.get(i-from);
            final BlockPos ip=djCenter.offset(c[0],0,c[1]);
            acts.add(()->use(mc,Blocks.NOTE_BLOCK.asItem().getDefaultInstance(),ip,Direction.UP));
          }
          L("LAYER L=0 inst y="+djY+" note y="+(djY+1)+" cells="+(to-from)+" (ground UP, verified)");
        }else{
          for(int h=-1;h<=2;h++){
            final BlockPos a=djCenter.offset(5,h,0);
            acts.add(()->use(mc,Blocks.DIRT.asItem().getDefaultInstance(),a,Direction.UP));
          }
          final BlockPos seed=djCenter.offset(5,3,0);
          final Set<BlockPos> cellSet=new HashSet<>();
          final Map<BlockPos,Block> cellBase=new HashMap<>();
          for(int i=from;i<to;i++){
            final int[] c=ring.get(i-from);
            BlockPos ip=djCenter.offset(c[0],3,c[1]);
            cellSet.add(ip); cellBase.put(ip,jobBase.get(i));
          }
          final Set<BlockPos> done=new HashSet<>(); done.add(seed);
          final Deque<BlockPos> frontier=new ArrayDeque<>(); frontier.add(seed);
          final List<Object[]> order=new ArrayList<>();
          while(!frontier.isEmpty()){
            BlockPos a=frontier.poll();
            for(Direction d:new Direction[]{Direction.EAST,Direction.WEST,Direction.SOUTH,Direction.NORTH}){
              BlockPos t=a.relative(d);
              if(!cellSet.contains(t)||done.contains(t))continue;
              done.add(t); order.add(new Object[]{a,d,t}); frontier.add(t);
            }
          }
          L("BRIDGE seed="+seed+" cells="+cellSet.size()+" reachable="+order.size()+" (BFS horizontal, y=Y+3)");
          for(Object[] o:order){
            final BlockPos a=(BlockPos)o[0]; final Direction d=(Direction)o[1]; final BlockPos t=(BlockPos)o[2];
            final Block b=cellBase.get(t);
            acts.add(()->use(mc,b.asItem().getDefaultInstance(),a,d));
          }
          for(Object[] o:order){
            final BlockPos t=(BlockPos)o[2];
            acts.add(()->use(mc,Blocks.NOTE_BLOCK.asItem().getDefaultInstance(),t,Direction.UP));
          }
          for(int h=3;h>=0;h--){
            final BlockPos cp=djCenter.offset(5,h,0);
            acts.add(()->clear(mc,cp));
          }
          acts.add(()->L("PILLAR DOWN / y=Y+2 stays AIR"));
          L("LAYER L=1 inst y="+(djY+3)+" note y="+(djY+4)+" cells="+(to-from)+" / bridge, no note-box clicks");
        }
      }
      L("PLANE layers="+djLayers+" acts="+acts.size()+" / N-I-A-N-I same plane per layer");
      boolean creative=isCreative(mc.player); Object v=inventory(mc.player); int missing=0;
      List<ItemStack> mi=new ArrayList<>(); List<Integer> ma=new ArrayList<>();
      for(Map.Entry<Block,Integer> e:need.entrySet()){
        ItemStack w=e.getKey().asItem().getDefaultInstance(); int have=countItem(v,w),ms=Math.max(0,e.getValue()-have);
        L("MAT "+e.getKey()+" need="+e.getValue()+" have="+have+" miss="+ms);
        if(ms>0){mi.add(w);ma.add(ms);missing+=ms;}
      }
      try{ BlocksOverlay.amountOfNoteBlocks=missing; BlocksOverlay.itemStacks=mi.toArray(new ItemStack[0]);
        int[] arr=new int[ma.size()]; for(int i=0;i<ma.size();i++)arr[i]=ma.get(i); BlocksOverlay.amounts=arr; L("overlay set"); }
      catch(Throwable t){L("overlay "+t);}
      msg(mc,Component.literal("[DJ] need="+acts.size()+" missing="+missing+" creative="+creative),false);
      if(acts.isEmpty()){L("NOTHING TO PLACE");closeGui(mc);BUSY=false;return;}
      if(!creative&&missing>0)L("SURVIVAL short="+missing+" -> show diff, DO NOT cancel");
      TOTAL=acts.size(); DONE=0; L("QUEUED "+TOTAL+" / 100ms / ZERO commands / ZERO sneak / ZERO client setBlock");
      for(int i=0;i<TOTAL;i++){ final Runnable a=acts.get(i);
        later(mc,()->{try{a.run();}catch(Throwable t){L("ACTION FAIL "+t);}DONE++;if(DONE>=TOTAL){BUSY=false;L("QUEUE DONE "+DONE+"/"+TOTAL);}},100L*(i+1)); }
      closeGui(mc); L("EXIT ok (queue keeps running)");
    }catch(Throwable t){L("FATAL "+t);t.printStackTrace();BUSY=false;}
  }
}