package android.os;
import java.util.*;
public class Handler { public static class E{long t;Runnable r;} public List<E> q=new ArrayList<>();
 public boolean post(Runnable r){return postDelayed(r,0);} 
 public boolean postDelayed(Runnable r,long d){E e=new E();e.t=SystemClock.now+d;e.r=r;q.add(e);return true;}
 public void removeCallbacks(Runnable r){for(Iterator<E> i=q.iterator();i.hasNext();) if(i.next().r==r) i.remove();}
 public void runDue(){ boolean any=true; while(any){any=false; for(E e:new ArrayList<>(q)) if(e.t<=SystemClock.now && q.remove(e)){e.r.run();any=true;}}}
 public void advance(long ms){ long end=SystemClock.now+ms; while(true){ long nx=Long.MAX_VALUE; for(E e:q) nx=Math.min(nx,e.t); if(nx>end) break; SystemClock.now=Math.max(SystemClock.now,nx); runDue(); } SystemClock.now=end; } }