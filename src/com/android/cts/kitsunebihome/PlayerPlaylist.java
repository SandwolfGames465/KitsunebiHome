package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import java.io.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Private immutable playlist handoffs. Binder carries one opaque reference, never the catalog.
 * All disk operations serialize through a JVM monitor AND a stable cross-process lock file.
 * A sender's OS lease survives until verified reader acknowledgement or sender process death.
 * Cleanup cannot remove an active handoff, even after TTL or a wall-clock jump.
 */
final class PlayerPlaylist {
  static final String REF = "playlist_ref", SELECTED = "playlist_selection", FALLBACK = "playlist_selected";
  static final int MAX_ITEMS = 100000, MAX_STRING = 65536, MAX_FALLBACK = 12288;
  static final long MAX_BYTES = 64L * 1024 * 1024, MAX_TOTAL = 256L * 1024 * 1024;
  static final int MAX_FILES = 64, MAGIC = 0x4b505331;
  static final long TTL = 24L * 60 * 60 * 1000;
  private static final Object MONITOR = new Object();
  private static final Map<String, Lease> LEASES = new HashMap<String, Lease>();
  private static boolean reaping;
  static final class Item {
    final LiveData.Channel channel;
    final String subtitle;
    Item(LiveData.Channel channel, String subtitle) { this.channel = channel; this.subtitle = nn(subtitle); }
  }
  static final class Data {
    final Item[] items;
    final int index;
    final boolean live, music;
    Data(Item[] items, int index, boolean live, boolean music) throws IOException {
      if (items == null || items.length == 0 || items.length > MAX_ITEMS || index < 0 || index >= items.length)
        throw new IOException("Invalid playlist selection");
      this.items = new Item[items.length];
      for(int i=0;i<items.length;i++){
        if(items[i]==null || items[i].channel==null)throw new IOException("Missing playlist channel");
        this.items[i]=new Item(copy(items[i].channel),items[i].subtitle);
      }
      this.index = index; this.live = live; this.music = music && !live;
    }
  }
  static LiveData.Channel copy(LiveData.Channel c) {
    LiveData.Channel d=new LiveData.Channel();
    d.id=nn(c.id);d.name=nn(c.name);d.logo=nn(c.logo);d.group=nn(c.group);d.url=nn(c.url);d.tvgId=nn(c.tvgId);
    d.number=nn(c.number);d.userAgent=nn(c.userAgent);d.referrer=nn(c.referrer);d.slot=c.slot;
    d.headers.putAll(c.headers);d.options.putAll(c.options);d.properties.putAll(c.properties);
    d.warning=nn(c.warning);d.playlistSource=nn(c.playlistSource);d.guideConfiguration=nn(c.guideConfiguration);return d;
  }
  private static final class Lease implements Closeable {
    final File ack;
    final RandomAccessFile file;
    final FileLock lock;
    Lease(File path, File ack) throws IOException {
      this.ack = ack; file = new RandomAccessFile(path, "rw");
      try { lock = file.getChannel().lock(0, Long.MAX_VALUE, true); }
      catch (IOException | RuntimeException ex) { file.close(); throw ex; }
    }
    public void close() throws IOException { try { lock.release(); } finally { file.close(); } }
  }
  interface Job<T> { T run(File dir) throws IOException; }
  static void offMain() throws IOException {
    if (Looper.myLooper() == Looper.getMainLooper()) throw new IOException("Playlist I/O must run off the UI thread");
  }
  private static <T> T locked(Context context, Job<T> job) throws IOException {
    offMain();
    return diskLocked(new File(context.getFilesDir(),"player_playlists"),job);
  }
  static <T> T diskLocked(File dir, Job<T> job) throws IOException {
    synchronized (MONITOR) {
      if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot open private playlist storage");
      try (RandomAccessFile file = new RandomAccessFile(new File(dir, ".lock"), "rw");
           FileLock lock = file.getChannel().lock()) { return job.run(dir); }
    }
  }
  static String nn(String s) { return s == null ? "" : s; }
  static MessageDigest digest() {
    try { return MessageDigest.getInstance("SHA-256"); }
    catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
  }
  static String hex(byte[] bytes) {
    char[] out = new char[bytes.length * 2], alphabet = "0123456789abcdef".toCharArray();
    for (int i = 0; i < bytes.length; i++) { out[i * 2] = alphabet[(bytes[i] & 255) >>> 4]; out[i * 2 + 1] = alphabet[bytes[i] & 15]; }
    return new String(out);
  }
  static void string(DataOutput out, String s) throws IOException {
    s = nn(s);
    if (s.length() > MAX_STRING) throw new IOException("Playlist text is too long");
    byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
    if (bytes.length > MAX_STRING) throw new IOException("Playlist text is too long");
    out.writeInt(bytes.length); out.write(bytes);
  }
  static String string(DataInput in) throws IOException {
    int n = in.readInt(); if (n < 0 || n > MAX_STRING) throw new IOException("Invalid playlist text length");
    byte[] bytes = new byte[n]; in.readFully(bytes); return new String(bytes, StandardCharsets.UTF_8);
  }
  static void map(DataOutput out, Map<String, String> map) throws IOException {
    if (map.size() > 64) throw new IOException("Too many playlist options");
    out.writeInt(map.size()); for (Map.Entry<String,String> e : map.entrySet()) { string(out,e.getKey()); string(out,e.getValue()); }
  }
  static void map(DataInput in, Map<String, String> map) throws IOException {
    int n = in.readInt(); if (n < 0 || n > 64) throw new IOException("Invalid playlist option count");
    for (int i = 0; i < n; i++) { String k = string(in), v = string(in); if (map.put(k,v) != null) throw new IOException("Duplicate playlist option"); }
  }
  static void item(DataOutput out, Item item) throws IOException {
    if (item == null || item.channel == null || nn(item.channel.url).isEmpty()) throw new IOException("Missing playlist URL");
    LiveData.Channel c = item.channel;
    string(out,c.id); string(out,c.name); string(out,c.logo); string(out,c.group); string(out,c.url);
    string(out,c.tvgId); string(out,c.number); string(out,c.userAgent); string(out,c.referrer); out.writeInt(c.slot);
    map(out,c.headers); map(out,c.options); map(out,c.properties); string(out,c.warning);
    string(out,c.playlistSource); string(out,c.guideConfiguration); string(out,item.subtitle);
  }
  static Item item(DataInput in) throws IOException {
    LiveData.Channel c = new LiveData.Channel();
    c.id=string(in); c.name=string(in); c.logo=string(in); c.group=string(in); c.url=string(in);
    c.tvgId=string(in); c.number=string(in); c.userAgent=string(in); c.referrer=string(in); c.slot=in.readInt();
    map(in,c.headers); map(in,c.options); map(in,c.properties); c.warning=string(in);
    c.playlistSource=string(in); c.guideConfiguration=string(in); String subtitle=string(in);
    if (c.url.isEmpty()) throw new IOException("Missing playlist URL");
    return new Item(c,subtitle);
  }
  static String selection(Item item) throws IOException {
    MessageDigest md = digest();
    try (DataOutputStream out = new DataOutputStream(new DigestOutputStream(new OutputStream() { public void write(int b) {} public void write(byte[] b,int off,int len) {} }, md))) { item(out,item); }
    return hex(md.digest());
  }
  static byte[] fallback(Item item) {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      DataOutputStream out = new DataOutputStream(new FilterOutputStream(bytes) {
        int count;
        public void write(int b) throws IOException { if (++count > MAX_FALLBACK) throw new IOException("Selected item too large"); out.write(b); }
        public void write(byte[] b,int off,int len) throws IOException { if (len > MAX_FALLBACK-count) throw new IOException("Selected item too large"); count+=len; out.write(b,off,len); }
      });
      item(out,item); out.flush(); return bytes.toByteArray();
    } catch (IOException e) { return null; } // Never truncate a URL or authentication metadata.
  }
  static Data guide(Context context, List<LiveData.Channel> full, LiveData.Channel selected) throws IOException {
    if (full.size() > MAX_ITEMS) throw new IOException("Playlist is too large");
    Item[] items = new Item[full.size()]; int at = -1;
    for (int i = 0; i < items.length; i++) {
      if (Thread.currentThread().isInterrupted()) throw new IOException("Playlist handoff cancelled");
      LiveData.Channel ch = full.get(i);
      items[i] = new Item(ch, LiveData.nowNextText(context,ch.id));
      if (ch == selected) at = i; // Duplicate IDs remain distinct; order is never reconstructed by ID.
    }
    return new Data(items,at,true,false);
  }
  static Data media(List<String> uris, List<String> titles, int index, boolean music) throws IOException {
    if (uris.size() > MAX_ITEMS) throw new IOException("Playlist is too large");
    Item[] items = new Item[uris.size()];
    for (int i=0; i<items.length; i++) {
      LiveData.Channel ch = new LiveData.Channel(); ch.id = ""; ch.url = uris.get(i);
      ch.name = titles != null && i < titles.size() ? nn(titles.get(i)) : ""; items[i] = new Item(ch,"");
    }
    return new Data(items,index,false,music);
  }
  static Intent write(final Context context, final Data data) throws IOException {
    return locked(context, dir -> {
      cleanupLocked(dir,System.currentTimeMillis());
      long total = 0; int count = 0;
      File[] files = dir.listFiles(); if (files == null) throw new IOException("Cannot list playlist storage");
      for (File f:files) if (f.getName().endsWith(".snap")) { total += f.length(); count++; }

      final String selectedIdentity=selection(data.items[data.index]);
      final byte[] selectedFallback=fallback(data.items[data.index]);
      final String id = UUID.randomUUID().toString().replace("-","");
      File target = new File(dir,id+".snap"), temp = new File(dir,id+".tmp"), leaseFile = new File(dir,id+".lease");
      Lease lease = new Lease(leaseFile,new File(dir,id+".ack")); boolean installed = false;
      try {
        MessageDigest md=digest();
        try (FileOutputStream raw = new FileOutputStream(temp)) {
          DigestOutputStream dig = new DigestOutputStream(raw,md);
          OutputStream bounded = new FilterOutputStream(dig) {
            long size;
            public void write(int b) throws IOException { if (++size > MAX_BYTES-32) throw new IOException("Playlist snapshot is too large"); out.write(b); }
            public void write(byte[] b,int off,int len) throws IOException { if (len > MAX_BYTES-32-size) throw new IOException("Playlist snapshot is too large"); size+=len; out.write(b,off,len); }
          };
          DataOutputStream out = new DataOutputStream(new BufferedOutputStream(bounded,32768));
          out.writeInt(MAGIC); out.writeInt(1); out.writeLong(System.currentTimeMillis());
          out.writeBoolean(data.live); out.writeBoolean(data.music); out.writeInt(data.index); out.writeInt(data.items.length);
          for (Item it:data.items) { if (Thread.currentThread().isInterrupted()) throw new IOException("Playlist handoff cancelled"); item(out,it); }
          out.flush(); dig.on(false); raw.write(md.digest()); raw.getFD().sync();
        }
        // Safety eviction may remove ACKed/dead-sender snapshots, never a pending handoff.
        // Readers hold the global lock throughout verification, so no read races eviction.
        List<File> old=new ArrayList<File>();
        for(File f:files)if(f.getName().endsWith(".snap"))old.add(f);
        Collections.sort(old,(a,b)->Long.compare(a.lastModified(),b.lastModified()));
        for(File f:old){
          if(count<MAX_FILES && temp.length()<=MAX_TOTAL-total)break;
          String previous=f.getName().substring(0,f.getName().length()-5);
          if(!valid(previous) || leased(dir,previous))continue;
          long bytes=f.length();
          if(f.delete()){total-=bytes;count--;new File(dir,previous+".lease").delete();new File(dir,previous+".ack").delete();}
        }
        if(count>=MAX_FILES || temp.length()>MAX_TOTAL-total)throw new IOException("Playlist storage is full with active handoffs. Return to the guide and try again.");
        if (!temp.renameTo(target)) throw new IOException("Cannot publish playlist snapshot");
        String key = leaseFile.getAbsolutePath(); LEASES.put(key,lease); installed = true; reap();
        Intent intent = new Intent(context,PlayerActivity.class).putExtra(REF,id).putExtra("index",data.index)
          .putExtra(SELECTED,selectedIdentity).putExtra("live",data.live).putExtra("music",data.music);
        if (selectedFallback != null) intent.putExtra(FALLBACK,selectedFallback);
        return intent;
      } finally {
        temp.delete();
        if (!installed) { lease.close(); leaseFile.delete(); target.delete(); }
      }
    });
  }
  /** Only the lease-ACK watcher polls; it holds no disk/global lock while waiting. Lost ACKs fail safe. */
  private static void reap() {
    if (reaping) return; reaping=true;
    Thread thread = new Thread(() -> {
      synchronized (MONITOR) {
        try {
          while (!LEASES.isEmpty()) {
            Iterator<Lease> it = LEASES.values().iterator();
            while(it.hasNext()) { Lease lease=it.next(); if (lease.ack.exists()) { try { lease.close(); } catch(IOException ignored) {} it.remove(); } }
            if (!LEASES.isEmpty()) try { MONITOR.wait(1000); } catch(InterruptedException ignored) {}
          }
        } finally { reaping=false; }
      }
    },"playlist-handoff-leases"); thread.setDaemon(true); thread.start();
  }
  static void cancel(Context context, Intent intent) {
    if (intent == null) return;
    if(Looper.myLooper()==Looper.getMainLooper()){
      final Context app=context.getApplicationContext();
      Thread release=new Thread(()->cancel(app,intent),"playlist-handoff-cancel");release.setDaemon(true);release.start();return;
    }
    String id=intent.getStringExtra(REF); if(!valid(id)) return;
    synchronized(MONITOR) {
      Lease lease=LEASES.remove(new File(new File(context.getFilesDir(),"player_playlists"),id+".lease").getAbsolutePath());
      if(lease!=null)try{lease.close();}catch(IOException ignored){}
      MONITOR.notifyAll();
    }
  }
  static boolean valid(String id) { return id != null && id.matches("[0-9a-f]{32}"); }
  private static boolean leased(File dir,String id) throws IOException {
    File path=new File(dir,id+".lease");
    if(LEASES.containsKey(path.getAbsolutePath())) return true;
    try(RandomAccessFile f=new RandomAccessFile(path,"rw")) {
      try(FileLock lock=f.getChannel().tryLock()) { return lock==null; }
      catch(OverlappingFileLockException e) { return true; }
    }
  }
  static void cleanup(Context context, long now) throws IOException {
    locked(context,dir->{cleanupLocked(dir,now);return null;});
  }
  private static void cleanupLocked(File dir,long now) throws IOException {
    File[] files=dir.listFiles();if(files==null)throw new IOException("Cannot list playlist storage");
    for(File f:files) {
      String name=f.getName();
      if(name.endsWith(".tmp")) { f.delete();continue; } // No writer can own the global lock concurrently.
      if(!name.endsWith(".snap"))continue;
      String id=name.substring(0,name.length()-5);if(!valid(id))continue;
      if ((now-f.lastModified()>TTL || f.lastModified()>now) && !leased(dir,id)) {
        if(f.delete()){new File(dir,id+".lease").delete();new File(dir,id+".ack").delete();}
      }
    }
  }
  static Data read(final Context context,final Intent intent) throws IOException {
    offMain();
    return readReference(new File(context.getFilesDir(),"player_playlists"),intent.getStringExtra(REF),
      intent.getIntExtra("index",-1),intent.getStringExtra(SELECTED),intent.getBooleanExtra("live",false),intent.getBooleanExtra("music",false));
  }
  static Data readReference(File directory,final String id,final int index,final String selection,final boolean liveFlag,final boolean musicFlag) throws IOException {
    if(!valid(id))throw new IOException("Invalid playlist reference");
    return diskLocked(directory,dir -> {
      File file=new File(dir,id+".snap");
      long size=file.length();
      if(!file.isFile())throw new IOException("Playlist snapshot is missing. Return to the guide or library and try again.");
      if(size<58 || size>MAX_BYTES)throw new IOException("Playlist snapshot is corrupt");
      Data data;
      MessageDigest md=digest();
      try(FileInputStream raw=new FileInputStream(file)) {
        DigestInputStream dig=new DigestInputStream(new BufferedInputStream(raw,32768),md);
        DataInputStream in=new DataInputStream(dig);
        if(in.readInt()!=MAGIC || in.readInt()!=1)throw new IOException("Unsupported playlist snapshot");
        long created=in.readLong(),now=System.currentTimeMillis();
        if((now-created>TTL || created>now) && !leased(dir,id))throw new IOException("Playlist snapshot expired. Return to the guide or library.");
        boolean live=in.readBoolean(),music=in.readBoolean();int selected=in.readInt(),count=in.readInt();
        if(count<=0 || count>MAX_ITEMS || selected<0 || selected>=count || count>size/68)throw new IOException("Invalid playlist entry count");
        Item[] items=new Item[count];for(int i=0;i<count;i++)items[i]=item(in);
        dig.on(false);byte[] actual=md.digest(),expected=new byte[32];in.readFully(expected);
        if(!MessageDigest.isEqual(actual,expected)||in.read()!=-1)throw new IOException("Playlist snapshot checksum failed");
        data=new Data(items,selected,live,music);
      } catch(EOFException e) { throw new IOException("Playlist snapshot is truncated",e); }
      if(index!=data.index || !selection(data.items[data.index]).equals(selection) || liveFlag!=data.live || musicFlag!=data.music)
        throw new IOException("Playlist selection does not match its snapshot");
      // Acknowledged only after checksum and exact selection validation, never on a failed read.
      try(FileOutputStream ack=new FileOutputStream(new File(dir,id+".ack"))){ack.getFD().sync();}
      Lease local=LEASES.remove(new File(dir,id+".lease").getAbsolutePath());if(local!=null)local.close();MONITOR.notifyAll();
      return data;
    });
  }
  static void validate(Intent intent,Item selected,int index,boolean live,boolean music) throws IOException {
    if(index!=intent.getIntExtra("index",-1) || !selection(selected).equals(intent.getStringExtra(SELECTED))
        || live!=intent.getBooleanExtra("live",false) || music!=intent.getBooleanExtra("music",false))
      throw new IOException("Playlist selection does not match its snapshot");
  }
  static Data selectedOnly(Intent intent) throws IOException {
    byte[] bytes=intent.getByteArrayExtra(FALLBACK);
    if(bytes==null || bytes.length==0 || bytes.length>MAX_FALLBACK)throw new IOException("No bounded selected-item fallback");
    DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes));Item selected=item(in);
    if(in.read()!=-1)throw new IOException("Invalid selected-item fallback");
    int index=intent.getIntExtra("index",-1);
    if(index<0 || index>=MAX_ITEMS)throw new IOException("Invalid selected index");
    validate(intent,selected,index,intent.getBooleanExtra("live",false),intent.getBooleanExtra("music",false));
    return new Data(new Item[]{selected},0,intent.getBooleanExtra("live",false),intent.getBooleanExtra("music",false));
  }
}
