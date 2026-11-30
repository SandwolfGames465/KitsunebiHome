package com.android.cts.kitsunebihome;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.nio.channels.FileLock;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import org.json.*;

/** Private, bounded, atomic configuration and check journal. All methods are worker-only.
 * Corruption is an error, never an empty store or reset of rate/rollback state.
 */
final class UpdaterStore {
    enum Type { GITHUB, DIRECT, FDROID }
    static final class Entry {
        final String packageName, owner, repo, regex, url, approvedPin;
        final Type type;
        final String revision;
        String status="Not checked";
        long checkedAt;
        boolean updatePending;
        long availableVersion=-1, availabilityCheckedAt, metadataSucceededAt;
        String availableName="", availabilityStatus="Not checked";
        UpdaterSources.GithubCache github=new UpdaterSources.GithubCache();
        private Entry(String pkg,Type t,String o,String r,String re,String u,String pin,String rev)throws IOException {
            if(pkg==null||!pkg.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))throw new IOException("Invalid package");
            packageName=pkg;type=t;owner=o;repo=r;regex=re;url=u;approvedPin=pin;revision=rev;
            if(t==Type.GITHUB) {
                if(o==null||!o.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}")||r==null||!r.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}")||re==null||re.length()>256)throw new IOException("Invalid GitHub configuration");
            } else if(t==Type.DIRECT) UpdaterHttp.https(u);
            else new UpdaterFdroidSource.Repository(u,pin);
        }
        static Entry github(String p,String o,String r,String regex)throws IOException {
            return new Entry(p,Type.GITHUB,o,r,regex==null?"":regex,"","",UUID.randomUUID().toString());
        }
        static Entry direct(String p,String url)throws IOException {
            return new Entry(p,Type.DIRECT,"","","",url,"",UUID.randomUUID().toString());
        }
        /** Fingerprint must be supplied only after explicit approval, never populated by TOFU. */
        static Entry fdroid(String p,String url,String approvedPin)throws IOException {
            UpdaterFdroidSource.Repository repo=new UpdaterFdroidSource.Repository(url,approvedPin);
            return new Entry(p,Type.FDROID,"","","",repo.baseUrl,repo.approvedFingerprint,UUID.randomUUID().toString());
        }
        String repositoryKey(){return url+"\n"+approvedPin;}
    }
    static final class State {
        final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>();
        final HashMap<String,Long> fdroidTimestamps=new HashMap<>();
        UpdaterSources.GithubBudget budget=new UpdaterSources.GithubBudget();
        boolean nightlyEnabled;
        boolean automaticUpdatesAcknowledged;
        UpdaterAutomaticPolicy.Mode automaticUpdateMode=UpdaterAutomaticPolicy.Mode.OFF;
        String backend="app";
    }
    interface Edit {void apply(State state)throws Exception;}
    private static final ReentrantLock GATE=new ReentrantLock();
    private final File directory;
    private final Context context;
    UpdaterStore(Context c){this.directory=c.getNoBackupFilesDir();this.context=c.getApplicationContext()==null?c:c.getApplicationContext();}
    UpdaterStore(File directory){this.directory=directory;this.context=null;}
    List<Entry> entries()throws Exception{return new ArrayList<>(read().entries.values());}
    void put(final Entry e)throws Exception{edit(new Edit(){public void apply(State s)throws Exception{
        if(!s.entries.containsKey(e.packageName)&&s.entries.size()>=256)throw new IOException("Too many tracked packages");
        s.entries.put(e.packageName,e);
    }});}
    void remove(final String p)throws Exception{edit(new Edit(){public void apply(State s){s.entries.remove(p);}});}
    boolean nightlyEnabled()throws Exception{return read().nightlyEnabled;}
    // Compatibility for an explicit old settings action. Never broaden old true to any-network.
    void setNightlyEnabled(final boolean v)throws Exception{
        setAutomaticMode(v?UpdaterAutomaticPolicy.Mode.WIFI_ONLY:UpdaterAutomaticPolicy.Mode.OFF);
    }
    void setAutomaticMode(final UpdaterAutomaticPolicy.Mode mode)throws Exception {
        if(mode==null)throw new IOException("Choose an automatic update mode");
        edit(new Edit(){public void apply(State s){
            s.automaticUpdatesAcknowledged=true;s.automaticUpdateMode=mode;
            s.nightlyEnabled=mode!=UpdaterAutomaticPolicy.Mode.OFF;
        }});
    }
    void setRootEnabled(final boolean v)throws Exception{edit(new Edit(){public void apply(State s){s.backend=v?"root":"app";}});}
    void setBackend(final String backend)throws Exception {
        if(!"app".equals(backend)&&!"adb".equals(backend)&&!"root".equals(backend))throw new IOException("Unknown backend");
        edit(new Edit(){public void apply(State s){s.backend=backend;}});
    }
    void ensureSelf(final String pkg)throws Exception{
        if(read().entries.containsKey(pkg))return;
        edit(new Edit(){public void apply(State s)throws Exception{
        if(!s.entries.containsKey(pkg))s.entries.put(pkg,Entry.github(pkg,"SandwolfGames465","KitsunebiHome",""));
    }});}
    State read()throws Exception{return access(null);}
    void edit(Edit edit)throws Exception{access(edit);UpdaterAvailabilityProvider.changed(context);}
    private State access(Edit edit)throws Exception {
        if(GATE.isHeldByCurrentThread()||!GATE.tryLock())throw new IOException("Updater store busy");
        try {
            if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Private store unavailable");
            try(RandomAccessFile fd=new RandomAccessFile(new File(directory,"updater-store.lock"),"rw");
                FileLock held=fd.getChannel().tryLock()) {
                if(held==null)throw new IOException("Updater store busy");
                State state=load();
                if(edit!=null){edit.apply(state);save(state);}
                return state;
            }
        } finally {GATE.unlock();}
    }
    private AtomicFile file(){return new AtomicFile(new File(directory,"updater-store.json"));}
    private State load()throws Exception {
        File f=new File(directory,"updater-store.json");
        if(!f.exists()&&!new File(f+".bak").exists()&&!new File(f+".new").exists())return new State();
        byte[] bytes;
        try(InputStream in=file().openRead();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;
            while((n=in.read(b))!=-1){if(n==0||out.size()+n>2*1024*1024)throw new IOException("Store too large");out.write(b,0,n);}
            bytes=out.toByteArray();
        }
        JSONObject j=new JSONObject(new String(bytes,"UTF-8"));
        if(j.getInt("schema")!=1)throw new IOException("Unknown updater store");
        State s=new State();
        boolean oldNightly=j.getBoolean("nightly");
        s.automaticUpdatesAcknowledged=j.optBoolean("automaticUpdatesAcknowledged",false);
        if(j.has("automaticUpdateMode")) {
            try{s.automaticUpdateMode=UpdaterAutomaticPolicy.Mode.valueOf(j.getString("automaticUpdateMode"));}
            catch(IllegalArgumentException invalid){throw new IOException("Unknown automatic update mode",invalid);}
        } else {
            // Old booleans never represented an explicit network scope. Preserve acknowledged
            // opt-in conservatively, but an unacknowledged legacy true still needs the setup prompt.
            s.automaticUpdateMode=oldNightly?UpdaterAutomaticPolicy.Mode.WIFI_ONLY:UpdaterAutomaticPolicy.Mode.OFF;
        }
        s.nightlyEnabled=s.automaticUpdatesAcknowledged&&s.automaticUpdateMode!=UpdaterAutomaticPolicy.Mode.OFF;
        s.backend=j.getString("backend");
        if(!"app".equals(s.backend)&&!"adb".equals(s.backend)&&!"root".equals(s.backend))throw new IOException("Unknown backend");
        s.budget.blockedUntil=positive(j.getLong("blocked"));
        JSONArray attempts=j.getJSONArray("attempts");
        if(attempts.length()>60)throw new IOException("Invalid GitHub budget");
        for(int i=0;i<attempts.length();i++)s.budget.attempts.add(positive(attempts.getLong(i)));
        JSONObject stamps=j.getJSONObject("fdroid");Iterator<String> keys=stamps.keys();
        while(keys.hasNext()){String k=keys.next();if(s.fdroidTimestamps.size()>=512)throw new IOException("Too many repository pins");s.fdroidTimestamps.put(k,positive(stamps.getLong(k)));}
        JSONArray entries=j.getJSONArray("entries");if(entries.length()>256)throw new IOException("Too many tracked apps");
        for(int i=0;i<entries.length();i++){
            JSONObject o=entries.getJSONObject(i);
            Entry e=new Entry(o.getString("package"),Type.valueOf(o.getString("type")),o.getString("owner"),o.getString("repo"),o.getString("regex"),o.getString("url"),o.getString("pin"),o.getString("revision"));
            e.status=o.getString("status");e.checkedAt=positive(o.getLong("checked"));
            e.updatePending=o.optBoolean("updatePending",false);
            e.availableVersion=o.optLong("availableVersion",-1);
            if(e.availableVersion < -1)throw new IOException("Invalid available version");
            e.availableName=o.optString("availableName","");
            e.availabilityStatus=o.optString("availabilityStatus","Not checked");
            e.availabilityCheckedAt=positive(o.optLong("availabilityCheckedAt",0));
            e.metadataSucceededAt=positive(o.optLong("metadataSucceededAt",0));
            if(e.availableName.length()>512||e.availabilityStatus.length()>512)throw new IOException("Availability text too long");
            JSONObject g=o.getJSONObject("github");
            e.github.sourceKey=nullable(g,"key");e.github.etag=nullable(g,"etag");
            e.github.lastAttempt=positive(g.getLong("last"));e.github.nextBackgroundAt=positive(g.getLong("next"));e.github.retryAt=positive(g.getLong("retry"));
            if(g.has("candidate")){
                JSONObject c=g.getJSONObject("candidate");
                e.github.candidate=new UpdaterSources.Candidate(c.getString("url"),c.getString("name"),c.getString("versionName"),c.getLong("version"),c.getLong("size"),nullable(c,"sha256"));
            }
            if(s.entries.put(e.packageName,e)!=null)throw new IOException("Duplicate tracked package");
        }
        return s;
    }
    private void save(State s)throws Exception {
        JSONObject j=new JSONObject();j.put("schema",1).put("nightly",s.nightlyEnabled).put("backend",s.backend).put("blocked",s.budget.blockedUntil);
        j.put("automaticUpdatesAcknowledged",s.automaticUpdatesAcknowledged)
            .put("automaticUpdateMode",s.automaticUpdateMode.name());
        JSONArray attempts=new JSONArray();for(Long t:s.budget.attempts)attempts.put(t);j.put("attempts",attempts);
        JSONObject stamps=new JSONObject();for(Map.Entry<String,Long> t:s.fdroidTimestamps.entrySet())stamps.put(t.getKey(),t.getValue());j.put("fdroid",stamps);
        JSONArray entries=new JSONArray();
        for(Entry e:s.entries.values()){
            JSONObject o=new JSONObject();o.put("package",e.packageName).put("type",e.type.name()).put("owner",e.owner).put("repo",e.repo).put("regex",e.regex).put("url",e.url).put("pin",e.approvedPin).put("revision",e.revision).put("status",e.status).put("checked",e.checkedAt);
            o.put("updatePending",e.updatePending).put("availableVersion",e.availableVersion)
                .put("availableName",e.availableName).put("availabilityStatus",e.availabilityStatus)
                .put("availabilityCheckedAt",e.availabilityCheckedAt).put("metadataSucceededAt",e.metadataSucceededAt);
            UpdaterSources.GithubCache g=e.github;JSONObject cache=new JSONObject();
            cache.put("key",g.sourceKey).put("etag",g.etag).put("last",g.lastAttempt).put("next",g.nextBackgroundAt).put("retry",g.retryAt);
            if(g.candidate!=null){UpdaterSources.Candidate c=g.candidate;JSONObject v=new JSONObject();v.put("url",c.url).put("name",c.name).put("versionName",c.versionName).put("version",c.versionCode).put("size",c.size).put("sha256",c.sha256);cache.put("candidate",v);}
            o.put("github",cache);entries.put(o);
        }
        j.put("entries",entries);byte[] bytes=j.toString().getBytes("UTF-8");
        if(bytes.length>2*1024*1024)throw new IOException("Updater store full");
        FileOutputStream out=null;
        try{out=file().startWrite();out.write(bytes);out.getFD().sync();file().finishWrite(out);}
        catch(Exception failure){if(out!=null)file().failWrite(out);throw failure;}
    }
    private static String nullable(JSONObject o,String key)throws JSONException{return o.has(key)&&!o.isNull(key)?o.getString(key):null;}
    private static long positive(long value)throws IOException{if(value<0)throw new IOException("Invalid persisted time");return value;}
}
