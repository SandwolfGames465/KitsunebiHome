package com.android.cts.kitsunebihome;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Only sanitized bytes reach this app-private spool. A successful POST alone acknowledges it. */
final class VlcLogSpool {
  static final int CHUNK = 6_000_000, POST_LIMIT = 16_000_000;
  private final File dir;
  private File sending;
  private long lost;

  VlcLogSpool(File dir) { this.dir=dir; }
  private File[] files() {
    File[] list=dir.listFiles((d,n)->n.matches("[0-9]{19}-[0-9a-f-]+-[0-9]{12}\\.log"));
    if(list==null)return new File[0];
    Arrays.sort(list,(a,b)->{
      int order=Long.compare(a.lastModified(),b.lastModified());
      return order!=0?order:a.getName().compareTo(b.getName());
    });
    return list;
  }
  synchronized void prune(long session) {
    String prefix=String.format(java.util.Locale.US,"%019d-",session);
    for(File f:files())if(!f.getName().startsWith(prefix))f.delete();
    File partial=new File(dir,"pending");if(partial.exists())partial.delete();
    File[] keep=files();for(int n=0;n<keep.length-2;n++)if(keep[n].delete())lost++;
  }
  synchronized void put(String name,String header,byte[] body) throws IOException {
    File[] old=files();
    File discard=old.length>=2?(old[0].equals(sending)?old[1]:old[0]):null;
    byte[] prefix=(header+"Offline spool chunks dropped before this chunk="+(lost+(discard==null?0:1))+"\n\n")
        .getBytes(StandardCharsets.UTF_8);
    if(prefix.length+body.length>=POST_LIMIT)throw new IOException("VLC chunk too large");
    if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("VLC spool directory");
    File tmp=new File(dir,"pending");
    try {
      try(FileOutputStream out=new FileOutputStream(tmp)){
        out.write(prefix);out.write(body);out.getFD().sync();
      }
      if(!tmp.renameTo(new File(dir,name)))throw new IOException("VLC spool rename");
      if(discard!=null&&!discard.delete())throw new IOException("VLC spool rollover");
      if(discard!=null)lost++;
    } finally { if(tmp.exists())tmp.delete(); }
  }
  synchronized File claim() {
    if(sending!=null)return null;
    File[] list=files();return list.length==0?null:(sending=list[0]);
  }
  synchronized void release(File file,boolean ack){
    if(file.equals(sending)){if(ack)file.delete();sending=null;}
  }
  synchronized void clear(){for(File f:files())f.delete();new File(dir,"pending").delete();lost=0;}
  static byte[] read(File f) throws IOException {
    long size=f.length();if(size<1||size>=POST_LIMIT)throw new IOException("VLC spool size");
    byte[] data=new byte[(int)size];
    try(DataInputStream in=new DataInputStream(new FileInputStream(f))){in.readFully(data);}
    return data;
  }
}
