package android.content;
public abstract class Context { public static final String CONNECTIVITY_SERVICE="connectivity";
 public Object cm; public int perm=0;
 public int checkCallingOrSelfPermission(String p){return perm;}
 public Context getApplicationContext(){return this;}
 public Object getSystemService(String n){return cm;}}