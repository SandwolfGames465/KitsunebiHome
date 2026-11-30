package com.android.cts.kitsunebihome;
import java.io.*;import java.util.*;import java.nio.file.*;
class FileOpsTest {
 static int n;static void ok(boolean b){n++;if(!b)throw new AssertionError("check "+n);}
 static void fails(Runnable r){n++;try{r.run();}catch(RuntimeException e){if(e.getCause() instanceof IOException)return;throw e;}throw new AssertionError("expected failure "+n);}
 interface T{void go()throws Exception;}
 static void bad(T t){n++;try{t.go();}catch(IOException e){return;}catch(Exception e){throw new AssertionError(e);}throw new AssertionError("expected IOException at "+n);}
 static void w(File f,String s)throws Exception{f.getParentFile().mkdirs();Files.write(f.toPath(),s.getBytes("UTF-8"));}
 static String r(File f)throws Exception{return new String(Files.readAllBytes(f.toPath()),"UTF-8");}
 public static void main(String[] x)throws Exception{
  final File base=Files.createTempDirectory("fo").toFile().getCanonicalFile();
  final File root=new File(base,"root"),root2=new File(base,"sd"),outside=new File(base,"outside");root.mkdirs();root2.mkdirs();outside.mkdirs();
  final List<File> roots=Arrays.asList(root,root2);
  ok(FileOps.badName("a/b")!=null);ok(FileOps.badName("..")!=null);ok(FileOps.badName("")!=null);ok(FileOps.badName(" x")!=null);ok(FileOps.badName("a\nb")!=null);ok(FileOps.badName("a\\b")!=null);ok(FileOps.badName("movie.mkv")==null);
  ok(!FileOps.safeForLibrary("a\tb"));ok(!FileOps.safeForLibrary("a\nb"));ok(FileOps.safeForLibrary("/x/y"));
  ok(FileOps.isRoot(root,roots));ok(!FileOps.isRoot(new File(root,"a"),roots));
  bad(()->FileOps.rename(root,"z",roots));bad(()->FileOps.delete(root2,roots,FileOps.NEVER));
  ok(FileOps.rootOf(new File(root,"../outside"),roots)==null);
  bad(()->FileOps.list(outside,roots));
  w(new File(root,"a.txt"),"A");w(new File(root,"d/b.txt"),"B");w(new File(root,"d/e/c.txt"),"C");
  List<FileOps.Entry> es=FileOps.list(root,roots);ok(es.size()==2&&es.get(0).dir);
  // rename
  bad(()->FileOps.rename(new File(root,"a.txt"),"d",roots));bad(()->FileOps.rename(new File(root,"a.txt"),"x/y",roots));
  File rn=FileOps.rename(new File(root,"a.txt"),"a2.txt",roots);ok(rn.exists()&&!new File(root,"a.txt").exists());
  FileOps.rename(rn,"a.txt",roots);
  // mkdir
  FileOps.mkdir(root,"nd",roots);bad(()->FileOps.mkdir(root,"nd",roots));bad(()->FileOps.mkdir(root,"../q",roots));bad(()->FileOps.mkdir(outside,"q",roots));
  // copy
  File cp=FileOps.copy(new File(root,"a.txt"),root2,roots,FileOps.NEVER);ok(r(cp).equals("A"));
  bad(()->FileOps.copy(new File(root,"a.txt"),root2,roots,FileOps.NEVER));ok(r(new File(root2,"a.txt")).equals("A"));
  w(new File(root2,"a.txt"),"keep");bad(()->FileOps.copy(new File(root,"a.txt"),root2,roots,FileOps.NEVER));ok(r(new File(root2,"a.txt")).equals("keep"));
  FileOps.copy(new File(root,"d"),root2,roots,FileOps.NEVER);ok(r(new File(root2,"d/e/c.txt")).equals("C"));
  ok(!hasTmp(root2));
  bad(()->FileOps.copy(new File(root,"d"),new File(root,"d/e"),roots,FileOps.NEVER));
  bad(()->FileOps.copy(new File(root,"d"),new File(root,"d"),roots,FileOps.NEVER));
  bad(()->FileOps.copy(new File(root,"a.txt"),outside,roots,FileOps.NEVER));
  bad(()->FileOps.copy(root,root2,roots,FileOps.NEVER));
  // cancellation leaves no partial
  w(new File(root,"big/1"),"1");w(new File(root,"big/2"),"2");
  final int[] calls={0};
  bad(()->FileOps.copy(new File(root,"big"),root2,roots,new FileOps.Cancel(){public boolean cancelled(){return ++calls[0]>2;}}));
  ok(!new File(root2,"big").exists());ok(!hasTmp(root2));ok(new File(root,"big/2").exists());
  // move
  FileOps.move(new File(root,"big"),root2,roots,FileOps.NEVER);ok(!new File(root,"big").exists()&&r(new File(root2,"big/1")).equals("1"));
  w(new File(root,"clash"),"x");w(new File(root2,"clash"),"y");bad(()->FileOps.move(new File(root,"clash"),root2,roots,FileOps.NEVER));ok(new File(root,"clash").exists()&&r(new File(root2,"clash")).equals("y"));
  bad(()->FileOps.move(new File(root,"d"),new File(root,"d/e"),roots,FileOps.NEVER));ok(new File(root,"d/e/c.txt").exists());
  // symlinks
  boolean sym=true;try{Files.createSymbolicLink(new File(root,"lnk").toPath(),outside.toPath());}catch(Exception e){sym=false;}
  if(sym){
   w(new File(outside,"secret"),"S");
   ok(FileOps.isLink(new File(root,"lnk")));
   bad(()->FileOps.list(new File(root,"lnk"),roots));
   bad(()->FileOps.copy(new File(root,"a.txt"),new File(root,"lnk"),roots,FileOps.NEVER));
   bad(()->FileOps.move(new File(root,"lnk"),root2,roots,FileOps.NEVER));
   FileOps.delete(new File(root,"lnk"),roots,FileOps.NEVER);ok(new File(outside,"secret").exists());
   // symlink loop inside folder: copy skips link, delete does not follow
   Files.createSymbolicLink(new File(root,"d/loop").toPath(),root.toPath());
   File sub=new File(root2,"sub");sub.mkdir();bad(()->FileOps.copy(new File(root,"d"),sub,roots,FileOps.NEVER));ok(!new File(sub,"d").exists()&&!hasTmp(sub));bad(()->FileOps.move(new File(root,"d"),sub,roots,FileOps.NEVER));FileOps.delete(new File(root,"d"),roots,FileOps.NEVER);ok(!new File(root,"d").exists()&&root.exists()&&new File(root,"a.txt").exists()&&new File(outside,"secret").exists());
  }
    w(new File(root,"v/a.mkv"),"v");w(new File(root,"v/s/b.mp4"),"v");w(new File(root,"v/n.txt"),"t");
  ok(FileOps.videosIn(new File(root,"v"),500,6,FileOps.NEVER).size()==2);ok(FileOps.videosIn(new File(root,"v"),1,6,FileOps.NEVER).size()==1);
  if(sym){Files.createSymbolicLink(new File(root,"v/s/l").toPath(),root.toPath());ok(FileOps.videosIn(new File(root,"v"),500,6,FileOps.NEVER).size()==2);
   File t2=new File(root2,"t2");t2.mkdir();bad(()->FileOps.copy(new File(root,"v"),t2,roots,FileOps.NEVER));ok(!new File(t2,"v").exists()&&!hasTmp(t2));
   bad(()->FileOps.move(new File(root,"v"),t2,roots,FileOps.NEVER));ok(new File(root,"v/a.mkv").exists());}
  System.out.println("OK "+n);
 }
 static boolean hasTmp(File d){for(String s:d.list())if(s.contains(".kbtmp"))return true;return false;}
}
