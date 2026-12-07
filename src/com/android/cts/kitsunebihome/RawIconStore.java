package com.android.cts.kitsunebihome;

import java.io.*;
import java.nio.*;
import java.security.*;
import java.util.*;

/** Canonical bounded raw container. No Android APIs, filesystem callers own worker confinement.
 * Sorted keys and contiguous payloads allow constant-memory validation and streaming rewrites. */
final class RawIconStore {
  static final int HEADER=160, DESCRIPTOR=160, VERSION=1, MAX_DIMENSION=1024;
  static final int MAX_ENTRIES=1048576, MAX_PAYLOAD=8*1024*1024;
  static final long MAX_BYTES=96L*1024*1024, MAGIC=0x4b49545241573031L;
  static final int ARGB8888=1, ALPHA=1, PREMULTIPLIED=2;
  interface Filter { boolean keep(Entry entry); }
  interface BeforeCommit { boolean ready(long generation); }
  static MessageDigest digest() {
    try{return MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
  }
  static void require(boolean value)throws IOException {if(!value)throw new IOException("Invalid raw icon container");}
  static int compare(byte[] a,byte[] b) {
    for(int n=0;n<a.length;n++){int d=(a[n]&255)-(b[n]&255);if(d!=0)return d;}return 0;
  }
  static byte[] unhex(String value)throws IOException {
    require(value.length()==64);byte[] out=new byte[32];
    for(int n=0;n<32;n++){int a=Character.digit(value.charAt(n*2),16),b=Character.digit(value.charAt(n*2+1),16);require(a>=0&&b>=0);out[n]=(byte)((a<<4)|b);}return out;
  }
  static String hex(byte[] value) {
    char[] out=new char[value.length*2],digits="0123456789abcdef".toCharArray();
    for(int n=0;n<value.length;n++){out[n*2]=digits[(value[n]>>>4)&15];out[n*2+1]=digits[value[n]&15];}return new String(out);
  }
  static final class Entry {
    byte[] namespace,identity,checksum;
    long offset,length,recency;
    int width,height,stride,config,flags;
    byte[] pixels;
    String name(){return hex(namespace)+"_"+hex(identity);}
    Entry copy(){Entry e=new Entry();e.namespace=namespace;e.identity=identity;e.checksum=checksum;e.offset=offset;e.length=length;e.recency=recency;e.width=width;e.height=height;e.stride=stride;e.config=config;e.flags=flags;e.pixels=pixels;return e;}
    void validate()throws IOException {
      require(namespace!=null&&namespace.length==32&&identity!=null&&identity.length==32&&checksum!=null&&checksum.length==32);
      require(width>=1&&width<=MAX_DIMENSION&&height>=1&&height<=MAX_DIMENSION);
      require(config==ARGB8888&&(flags&~3)==0&&stride>=width*4&&stride%4==0);
      require(length==(long)stride*height&&length>0&&length<=MAX_PAYLOAD&&recency>=0);
    }
    byte[] encode()throws IOException {
      validate();ByteBuffer b=ByteBuffer.allocate(DESCRIPTOR).order(ByteOrder.BIG_ENDIAN);
      b.put(namespace).put(identity).putLong(offset).putLong(length).putInt(width).putInt(height).putInt(stride).putInt(config).putInt(flags).putInt(0).putLong(recency).put(checksum);
      return b.array();
    }
    static Entry decode(byte[] bytes)throws IOException {
      ByteBuffer b=ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);Entry e=new Entry();
      e.namespace=new byte[32];e.identity=new byte[32];e.checksum=new byte[32];
      b.get(e.namespace).get(e.identity);e.offset=b.getLong();e.length=b.getLong();e.width=b.getInt();e.height=b.getInt();e.stride=b.getInt();e.config=b.getInt();e.flags=b.getInt();
      require(b.getInt()==0);e.recency=b.getLong();b.get(e.checksum);
      while(b.hasRemaining())require(b.get()==0);e.validate();return e;
    }
  }
  static int compare(Entry a,Entry b) {int d=compare(a.namespace,b.namespace);return d==0?compare(a.identity,b.identity):d;}
  static final class Snapshot implements Closeable {
    final RandomAccessFile file;
    final int count,order;
    final long generation,total,dataOffset,latest;
    final byte[] probe;
    Snapshot(File path,int expectedOrder,byte[] expectedProbe,long bound)throws IOException {
      RandomAccessFile input=new RandomAccessFile(path,"r");
      try {
        long length=input.length();require(length>=HEADER&&length<=MAX_BYTES&&length<=bound);
        byte[] header=new byte[HEADER];input.readFully(header);
        require(MessageDigest.isEqual(digest().digest(Arrays.copyOf(header,128)),Arrays.copyOfRange(header,128,160)));
        ByteBuffer b=ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN);
        require(b.getLong()==MAGIC&&b.getInt()==VERSION&&b.getInt()==HEADER&&b.getInt()==DESCRIPTOR);
        count=b.getInt();generation=b.getLong();total=b.getLong();long indexOffset=b.getLong(),indexLength=b.getLong();dataOffset=b.getLong();order=b.getInt();probe=new byte[16];b.get(probe);
        require(count>=0&&count<=MAX_ENTRIES&&generation>0&&total==length);
        require(indexOffset==HEADER&&indexLength==(long)count*DESCRIPTOR&&indexLength<=length-HEADER&&dataOffset==HEADER+indexLength);
        require(order==expectedOrder&&Arrays.equals(probe,expectedProbe));
        while(b.position()<96)require(b.get()==0);
        byte[] expectedIndex=new byte[32];b.get(expectedIndex);MessageDigest indexHash=digest();
        Entry previous=null;long offset=dataOffset,newest=0;byte[] record=new byte[DESCRIPTOR];
        for(int n=0;n<count;n++) {
          input.readFully(record);indexHash.update(record);Entry e=Entry.decode(record);
          require(e.offset==offset&&e.length<=length-offset);offset+=e.length;
          require(previous==null||compare(previous,e)<0);previous=e;newest=Math.max(newest,e.recency);
        }
        require(offset==length&&MessageDigest.isEqual(indexHash.digest(),expectedIndex));latest=newest;file=input;
      }catch(IOException|RuntimeException bad){input.close();throw bad;}
    }
    Entry entry(int n)throws IOException {
      require(n>=0&&n<count);byte[] bytes=new byte[DESCRIPTOR];file.seek(HEADER+(long)n*DESCRIPTOR);file.readFully(bytes);return Entry.decode(bytes);
    }
    Entry find(String name)throws IOException {
      require(name.matches("[0-9a-f]{64}_[0-9a-f]{64}"));Entry needle=new Entry();needle.namespace=unhex(name.substring(0,64));needle.identity=unhex(name.substring(65));
      int lo=0,hi=count-1;
      while(lo<=hi){int mid=lo+(hi-lo)/2;Entry e=entry(mid);int d=compare(e,needle);if(d==0)return e;if(d<0)lo=mid+1;else hi=mid-1;}return null;
    }
    boolean validPayload(Entry e,byte[] scratch)throws IOException {
      file.seek(e.offset);MessageDigest hash=digest();long left=e.length;
      while(left>0){int n=(int)Math.min(left,scratch.length);file.readFully(scratch,0,n);hash.update(scratch,0,n);left-=n;}
      return MessageDigest.isEqual(hash.digest(),e.checksum);
    }
    byte[] pixels(Entry e)throws IOException {
      require(e.length<=MAX_PAYLOAD);byte[] out=new byte[(int)e.length];file.seek(e.offset);file.readFully(out);
      require(MessageDigest.isEqual(digest().digest(out),e.checksum));return out;
    }
    public void close()throws IOException {file.close();}
  }
  /** A cursor merges at most eight pending records with an existing on-disk sorted table.
   * No per-record maps, whole index buffers, whole payload snapshot, or count-based preallocation. */
  static final class Cursor {
    final Snapshot old;final List<Entry> pending;final Filter filter;final long cutoff;
    int oldIndex,pendingIndex;Entry oldNext;
    Cursor(Snapshot old,List<Entry> pending,Filter filter,long cutoff){this.old=old;this.pending=pending;this.filter=filter;this.cutoff=cutoff;}
    Entry next()throws IOException {
      while(true) {
        if(oldNext==null&&old!=null&&oldIndex<old.count)oldNext=old.entry(oldIndex++);
        Entry add=pendingIndex<pending.size()?pending.get(pendingIndex):null,value;
        if(oldNext==null&&add==null)return null;
        int d=oldNext==null?1:add==null?-1:compare(oldNext,add);
        if(d<0){value=oldNext;oldNext=null;}
        else{value=add;pendingIndex++;if(d==0)oldNext=null;}
        if(filter.keep(value)&&value.recency>=cutoff)return value;
      }
    }
  }
  static final class Totals {long bytes=HEADER,min=Long.MAX_VALUE,max;int count;}
  static Totals totals(Snapshot old,List<Entry> pending,Filter filter,long cutoff)throws IOException {
    Totals totals=new Totals();Cursor c=new Cursor(old,pending,filter,cutoff);
    for(Entry e;(e=c.next())!=null;){totals.bytes+=DESCRIPTOR+e.length;totals.count++;totals.min=Math.min(totals.min,e.recency);totals.max=Math.max(totals.max,e.recency);}
    return totals;
  }
  static byte[] header(long generation,long total,int count,int order,byte[] probe,byte[] indexHash) {
    ByteBuffer b=ByteBuffer.allocate(HEADER).order(ByteOrder.BIG_ENDIAN);
    b.putLong(MAGIC).putInt(VERSION).putInt(HEADER).putInt(DESCRIPTOR).putInt(count).putLong(generation).putLong(total).putLong(HEADER).putLong((long)count*DESCRIPTOR).putLong(HEADER+(long)count*DESCRIPTOR).putInt(order).put(probe);
    b.position(96);b.put(indexHash);b.put(digest().digest(Arrays.copyOf(b.array(),128)));return b.array();
  }
  /** Writes and syncs only the unpublished temp. The owner performs the epoch-guarded rename.
   * Entries are copied in bounded chunks and rehashed, never decoded or color converted. */
  static long replace(File temporary,Snapshot old,List<Entry> additions,Filter filter,long bytes,int entries,long generation,int order,byte[] probe)throws IOException {
    require(bytes>=HEADER&&bytes<=MAX_BYTES&&entries>0&&entries<=MAX_ENTRIES&&generation>0&&probe.length==16);
    require(additions.size()<=8);
    List<Entry> pending=new ArrayList<Entry>(additions);Collections.sort(pending,RawIconStore::compare);
    Entry prev=null;
    for(Entry e:pending){e.validate();require(e.pixels!=null&&e.length==e.pixels.length&&MessageDigest.isEqual(digest().digest(e.pixels),e.checksum));require(prev==null||compare(prev,e)<0);prev=e;}
    // Bound corruption bookkeeping too. A widely corrupt snapshot is discarded in full.
    byte[] scratch=new byte[16384];Set<String> corrupt=new HashSet<String>();
    if(old!=null)for(int n=0;n<old.count;n++) {
      Entry e=old.entry(n);
      if(!old.validPayload(e,scratch)){corrupt.add(e.name());if(corrupt.size()>8){old=null;break;}}
    }
    Filter verified=e->filter.keep(e)&&(e.pixels!=null||!corrupt.contains(e.name()));
    Totals total=totals(old,pending,verified,0);long cutoff=0;
    if(total.bytes>bytes||total.count>entries) {
      long lo=total.min,hi=total.max==Long.MAX_VALUE?Long.MAX_VALUE:total.max+1;
      while(lo<hi){long mid=lo+(hi-lo)/2;Totals test=totals(old,pending,verified,mid);if(test.bytes<=bytes&&test.count<=entries)hi=mid;else lo=mid+1;}
      cutoff=lo;total=totals(old,pending,verified,cutoff);
    }
    require(total.bytes<=bytes&&total.count<=entries);
    try(RandomAccessFile out=new RandomAccessFile(temporary,"rw")) {
      out.setLength(0);out.write(new byte[HEADER]);
      MessageDigest indexHash=digest();long offset=HEADER+(long)total.count*DESCRIPTOR;int index=0;
      Cursor cursor=new Cursor(old,pending,verified,cutoff);
      for(Entry e;(e=cursor.next())!=null;) {
        MessageDigest payloadHash=digest();out.seek(offset);
        if(e.pixels!=null){out.write(e.pixels);payloadHash.update(e.pixels);}
        else {
          require(old!=null);old.file.seek(e.offset);long left=e.length;
          while(left>0){int n=(int)Math.min(left,scratch.length);old.file.readFully(scratch,0,n);out.write(scratch,0,n);payloadHash.update(scratch,0,n);left-=n;}
        }
        require(MessageDigest.isEqual(payloadHash.digest(),e.checksum));Entry next=e.copy();next.offset=offset;byte[] record=next.encode();
        out.seek(HEADER+(long)index*DESCRIPTOR);out.write(record);indexHash.update(record);offset+=e.length;index++;
      }
      require(index==total.count&&offset==total.bytes&&out.length()==total.bytes);
      out.seek(0);out.write(header(generation,total.bytes,total.count,order,probe,indexHash.digest()));out.getFD().sync();
    }
    try(Snapshot checked=new Snapshot(temporary,order,probe,bytes)){require(checked.generation==generation);}
    return generation;
  }
}
