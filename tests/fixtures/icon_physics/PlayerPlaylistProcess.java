package com.android.cts.kitsunebihome;
import java.io.*;
import java.nio.channels.*;
/** Deliberately plain fresh JVM. No Robolectric state, LiveData cache, or parent static maps. */
public final class PlayerPlaylistProcess {
  public static void main(String[] args) throws Exception {
    if ("lease".equals(args[0])) {
      try(RandomAccessFile f=new RandomAccessFile(args[1],"rw");FileLock lock=f.getChannel().lock(0,Long.MAX_VALUE,true)){
        System.out.println("LOCKED");System.out.flush();System.in.read();
      }
    } else {
      PlayerPlaylist.Data data=PlayerPlaylist.readReference(new File(args[1]),args[2],Integer.parseInt(args[3]),args[4],
        Boolean.parseBoolean(args[5]),Boolean.parseBoolean(args[6]));
      PlayerPlaylist.Item selected=data.items[data.index];
      System.out.println("READ "+data.items.length+" "+data.index+" "+PlayerPlaylist.selection(selected));
      System.out.println(selected.channel.headers.get("X-Fixture"));
    }
  }
}
