package com.android.cts.kitsunebihome;

import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Downloaded candidates awaiting explicit per-item installer handoff. Not installer ownership. */
final class UpdaterPending {
    private static final Object LOCK=new Object();
    private static final int MAX_ENTRIES=32, MAX_INDEX=98304;
    private final Context context;
    private final File directory;
    private final AtomicFile index;
    static final class Item {
        final String id,packageName,revision,hash;
        final long version,size,created;
        Item(String id,String pkg,String revision,String hash,long version,long size,long created){
            this.id=id;packageName=pkg;this.revision=revision;this.hash=hash;
            this.version=version;this.size=size;this.created=created;
        }
    }
    UpdaterPending(Context c)throws IOException{
        context=c.getApplicationContext()==null?c:c.getApplicationContext();
        directory=new File(c.getNoBackupFilesDir(),"updater-pending");
        if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Pending directory unavailable");
        index=new AtomicFile(new File(directory,"index.json"));
    }
    List<Item> list()throws IOException {synchronized(LOCK){return Collections.unmodifiableList(read());}}
    /** The verified stream is consumed only on this deferred path. A queue row grants no install authority. */
    Item enqueue(UpdaterCandidate candidate,String revision,long now)throws Exception{
        if(revision==null||revision.isEmpty()||revision.length()>256||now<0)throw new IOException("Missing source revision");
        synchronized(LOCK){
            List<Item> items=read();Item previous=null;long bytes=candidate.size;
            for(Item i:items){if(i.packageName.equals(candidate.packageName))previous=i;else bytes+=i.size;}
            if(previous==null&&items.size()>=MAX_ENTRIES||bytes>2*UpdaterCandidate.MAX_BYTES)
                throw new IOException("Pending update queue full");
            candidate.recheckInstalled(context);
            Item next=new Item(UUID.randomUUID().toString(),candidate.packageName,revision,candidate.sha256,
                candidate.versionCode,candidate.size,now);
            File target=file(next);boolean saved=false;
            try{
                MessageDigest hash=MessageDigest.getInstance("SHA-256");long count=0;
                try(InputStream in=candidate.openStream();FileOutputStream out=new FileOutputStream(target)){
                    byte[] b=new byte[65536];int n;
                    while((n=in.read(b))!=-1){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Pending copy cancelled");
                        if(n==0||(count+=n)>next.size)throw new IOException("Pending copy exceeds size");
                        hash.update(b,0,n);out.write(b,0,n);
                    }
                    out.getFD().sync();
                }
                if(count!=next.size||!next.hash.equals(hex(hash.digest()))||!target.setReadOnly())
                    throw new IOException("Pending copy verification failed");
                if(previous!=null)items.remove(previous);items.add(next);write(items);saved=true;
                if(previous!=null)file(previous).delete();
                return next;
            }finally{if(!saved)target.delete();}
        }
    }
    /** Always reopens and cryptographically verifies against CURRENT installed app trust and version. */
    UpdaterCandidate verify(Context c,String id,String currentRevision)throws Exception{
        synchronized(LOCK){
            Item selected=find(read(),id);
            if(selected==null||!selected.revision.equals(currentRevision))throw new IOException("Pending source changed");
            try(InputStream in=new FileInputStream(file(selected))){
                UpdaterCandidate candidate=UpdaterCandidate.verify(c,in,selected.packageName,selected.size,selected.hash);
                if(candidate.versionCode!=selected.version){candidate.close();throw new IOException("Pending version changed");}
                return candidate;
            }
        }
    }
    /** Remove only the exact queued item after an explicit discard or independently accepted handoff. */
    void remove(String id)throws IOException{synchronized(LOCK){
        List<Item> items=read();Item selected=find(items,id);if(selected==null)return;
        items.remove(selected);write(items);file(selected).delete();
    }}
    private Item find(List<Item> items,String id){
        for(Item i:items)if(i.id.equals(id))return i;return null;
    }
    private File file(Item item){return new File(directory,item.id+".apk");}
    private List<Item> read()throws IOException{
        List<Item> result=new ArrayList<>();
        try(InputStream in=index.openRead();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;
            while((n=in.read(b))!=-1){if(n==0||out.size()+n>MAX_INDEX)throw new IOException("Pending index too large");out.write(b,0,n);}
            JSONObject root=new JSONObject(out.toString("UTF-8"));
            if(root.getInt("version")!=1)throw new IOException("Unknown pending schema");
            JSONArray rows=root.getJSONArray("items");
            if(rows.length()>MAX_ENTRIES)throw new IOException("Too many pending items");
            Set<String> ids=new HashSet<>(),packages=new HashSet<>();
            for(int i=0;i<rows.length();i++){
                JSONObject j=rows.getJSONObject(i);
                String id=j.getString("id"),pkg=j.getString("package"),revision=j.getString("revision"),hash=j.getString("hash");
                long version=j.getLong("version"),size=j.getLong("size"),created=j.getLong("created");
                if(!UUID.fromString(id).toString().equals(id)||!pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+")
                    ||revision.isEmpty()||revision.length()>256||!hash.matches("[a-f0-9]{64}")
                    ||version<1||size<1||size>UpdaterCandidate.MAX_BYTES||created<0
                    ||!ids.add(id)||!packages.add(pkg))throw new IOException("Invalid pending item");
                result.add(new Item(id,pkg,revision,hash,version,size,created));
            }
            return result;
        }catch(FileNotFoundException empty){
            if(index.getBaseFile().exists()||new File(directory,"index.json.bak").exists())throw empty;return result;
        }catch(JSONException|IllegalArgumentException invalid){throw new IOException("Pending index corrupt",invalid);}
    }
    private void write(List<Item> items)throws IOException{
        FileOutputStream out=null;
        try{
            JSONArray rows=new JSONArray();
            for(Item i:items){JSONObject j=new JSONObject();j.put("id",i.id);j.put("package",i.packageName);
                j.put("revision",i.revision);j.put("hash",i.hash);j.put("version",i.version);
                j.put("size",i.size);j.put("created",i.created);rows.put(j);}
            JSONObject root=new JSONObject();root.put("version",1);root.put("items",rows);
            byte[] bytes=root.toString().getBytes("UTF-8");
            if(bytes.length>MAX_INDEX)throw new IOException("Pending index full");
            out=index.startWrite();out.write(bytes);index.finishWrite(out);
        }catch(Exception failure){if(out!=null)index.failWrite(out);throw new IOException("Pending index save failed",failure);}
    }
    private static String hex(byte[] b){
        StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.US,"%02x",v&255));return s.toString();
    }
}
