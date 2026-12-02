package com.android.cts.kitsunebihome;
class HomeEntryTest {
 static int n;static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 static class Fake implements HomeEntry.Env {
  boolean grid,src=true,att=true;java.util.Set<Integer> have=new java.util.HashSet<>();int focused=-1,scrolled=-1;boolean refuse,active=true;int escaped;
  public boolean gridHasFocus(){return grid;} public boolean sourceHasFocus(){return src;} public boolean sourceAttached(){return att;}
  public boolean positionAttached(int p){return have.contains(p);}
  public boolean focus(int p){if(refuse)return false;focused=p;grid=true;src=false;return true;}
  public void scrollTo(int p){scrolled=p;}
  public boolean ownerActive(){return active;} public void escape(){escaped++;}
 }
 public static void main(String[] x){
  HomeEntry en;Fake f;
  // direct: target attached, focus result reported
  f=new Fake();f.have.add(4);en=new HomeEntry(new FocusPolicy.Pending());
  ok(en.enter(f,4)&&f.focused==4&&f.scrolled==-1&&en.pending.pos<0);
  f=new Fake();f.have.add(4);f.refuse=true;en=new HomeEntry(new FocusPolicy.Pending());
  ok(!en.enter(f,4)&&en.pending.pos<0&&!en.entering);
  // delayed: source keeps focus, layout resolves
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());
  ok(en.enter(f,9)&&f.scrolled==9&&en.pending.pos==9);
  en.onLayout(f);ok(f.focused==-1&&en.pending.pos==9);
  f.have.add(9);en.onLayout(f);ok(f.focused==9&&en.pending.pos<0&&!en.entering);
  // focus moves off source before layout: no reclaim
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);
  f.src=false;f.have.add(9);en.onLayout(f);ok(f.focused==-1&&en.pending.pos<0&&!en.entering);
  // source detached: no reclaim
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);
  f.att=false;f.have.add(9);en.onLayout(f);ok(f.focused==-1&&en.pending.pos<0);
  // rapid 5 up/down: re-enter replaces target, final resolves once
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());
  for(int i=0;i<5;i++){en.enter(f,9+(i+1)%2);en.onLayout(f);}
  f.have.add(10);en.onLayout(f);ok(f.focused==10&&en.pending.pos<0);
  // after giving up (tries exhausted) nothing left pending
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);
  for(int i=0;i<6;i++)en.onLayout(f);ok(en.pending.pos<0&&f.focused==-1);
  // grid already focused (normal in-grid pending) resolves without source
  f=new Fake();f.grid=true;f.src=false;en=new HomeEntry(new FocusPolicy.Pending());en.pending.set(3);f.have.add(3);
  en.onLayout(f);ok(f.focused==3);
  // grid lost focus on exit with plain pending: cleared
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.pending.set(3);f.have.add(3);f.src=true;
  en.onLayout(f);ok(f.focused==-1&&en.pending.pos<0);
  // bounded: target never attaches, source still focused and owner active -> escape exactly once
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);
  for(int i=0;i<10;i++)en.onLayout(f);
  ok(f.escaped==1&&en.pending.pos<0&&!en.entering);
  // user navigated away (source lost focus): drop quietly, no escape
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);f.src=false;
  for(int i=0;i<10;i++)en.onLayout(f);
  ok(f.escaped==0&&f.focused==-1&&en.pending.pos<0);
  // owner replaced: no late escape
  f=new Fake();en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);f.active=false;
  for(int i=0;i<10;i++)en.onLayout(f);
  ok(f.escaped==0);
  // target attaches but refuses focus: escape once
  f=new Fake();f.refuse=true;en=new HomeEntry(new FocusPolicy.Pending());en.enter(f,9);f.have.add(9);
  en.onLayout(f);ok(f.escaped==1&&en.pending.pos<0);
  System.out.println("home entry: "+n+" checks passed");
 }}
