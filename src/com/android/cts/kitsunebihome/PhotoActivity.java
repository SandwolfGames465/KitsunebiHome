package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Internal local-storage photo viewer. All enumeration, EXIF and decoding stays on one bounded worker. */
public final class PhotoActivity extends Activity {
  final Handler main=new Handler(Looper.getMainLooper());
  final ThreadPoolExecutor io=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<Runnable>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
  ImageView image; TextView label; Bitmap bitmap;
  ArrayList<String> paths=new ArrayList<String>(); int index; volatile int generation;
  boolean started; String selected;
  static boolean imageFile(File f){return FileOps.mimeFor(f.getName()).startsWith("image/");}
  static int sample(int width,int height){
    int n=1;
    while(width/n>2048 || height/n>2048 || (long)(width/n)*(height/n)>2097152L) {
      if(n>=65536) break; n*=2;
    }
    return n;
  }
  static File checked(String path,java.util.List<File> roots)throws IOException {
    File f=new File(path).getCanonicalFile();
    if(FileOps.rootOf(f,roots)==null || !f.isFile() || !f.canRead() || !imageFile(f)) throw new IOException("Photo unavailable. Check storage permission.");
    return f;
  }
  static Bitmap decode(File f)throws IOException{
    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
    try(InputStream in=new FileInputStream(f)){BitmapFactory.decodeStream(in,null,o);}
    if(o.outWidth<=0||o.outHeight<=0||o.outWidth>1000000||o.outHeight>1000000)throw new IOException("Unsupported photo");
    o.inSampleSize=sample(o.outWidth,o.outHeight);o.inJustDecodeBounds=false;o.inPreferredConfig=Bitmap.Config.RGB_565;
    Bitmap b;
    try(InputStream in=new FileInputStream(f)){b=BitmapFactory.decodeStream(in,null,o);}
    if(b==null)throw new IOException("Cannot decode this photo");
    try{
      int ex=new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
      Matrix m=new Matrix();
      switch(ex){
        case 2:m.setScale(-1,1);break;case 3:m.setRotate(180);break;case 4:m.setScale(1,-1);break;
        case 5:m.setRotate(90);m.postScale(-1,1);break;case 6:m.setRotate(90);break;
        case 7:m.setRotate(270);m.postScale(-1,1);break;case 8:m.setRotate(270);break;
      }
      if(!m.isIdentity()){Bitmap rotated=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);if(rotated!=b)b.recycle();b=rotated;}
    }catch(IOException ignored){}catch(OutOfMemoryError ignored){} // decoded orientation is preferable to losing the photo
    return b;
  }
  @Override public void onCreate(Bundle state){
    super.onCreate(state);
    Uri u=getIntent().getData();
    selected=state!=null?state.getString("photo"):u!=null&&"file".equals(u.getScheme())?u.getPath():null;
    if(selected==null){finish();return;}
    LinearLayout all=new LinearLayout(this);all.setOrientation(LinearLayout.VERTICAL);all.setBackgroundColor(0xff080f1a);
    image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setContentDescription("Photo");
    all.addView(image,new LinearLayout.LayoutParams(-1,0,1));
    label=new TextView(this);label.setTextColor(-1);label.setTextSize(16);label.setPadding(16,8,16,8);label.setMaxLines(2);all.addView(label);
    LinearLayout controls=new LinearLayout(this);
    button(controls,"Previous",new Runnable(){public void run(){move(-1);}});
    button(controls,"Close",new Runnable(){public void run(){finish();}});
    button(controls,"Next",new Runnable(){public void run(){move(1);}});
    all.addView(controls);setContentView(all);
    image.setOnTouchListener(new View.OnTouchListener(){float x; public boolean onTouch(View v,android.view.MotionEvent e){
      if(e.getActionMasked()==android.view.MotionEvent.ACTION_DOWN){x=e.getX();return true;}
      if(e.getActionMasked()==android.view.MotionEvent.ACTION_UP){float dx=e.getX()-x;if(Math.abs(dx)>64*getResources().getDisplayMetrics().density)move(dx<0?1:-1);v.performClick();return true;}return true;
    }});
  }
  void button(LinearLayout row,String s,final Runnable r){Button b=new Button(this);b.setText(s);b.setFocusable(true);b.setOnClickListener(new View.OnClickListener(){public void onClick(View v){r.run();}});row.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
  void move(int d){if(paths.isEmpty())return;int n=Math.max(0,Math.min(paths.size()-1,index+d));if(n==index)return;index=n;selected=paths.get(index);load(false);}
  void release(){if(image!=null)image.setImageDrawable(null);if(bitmap!=null){bitmap.recycle();bitmap=null;}}
  void load(final boolean scan){
    final int token=++generation;final String want=selected;label.setText("Opening photo…");release();
    io.execute(new Runnable(){public void run(){
      Bitmap b=null;String err=null;ArrayList<String> list=null;
      try{
        java.util.List<File> roots=FilesPage.roots(PhotoActivity.this);
        File f=checked(want,roots);
        if(scan){
          list=new ArrayList<String>();File[] siblings=f.getParentFile().listFiles();
          if(siblings!=null){Arrays.sort(siblings);for(File sibling:siblings)if(imageFile(sibling)&&sibling.isFile()&&list.size()<4096)list.add(sibling.getAbsolutePath());}
          if(!list.contains(f.getPath()))list.add(f.getPath());
        }
        if(token!=generation)return;
        b=decode(checked(f.getPath(),roots));
      }catch(Exception e){err="Photo unavailable. Check storage permission or reconnect storage.";}catch(OutOfMemoryError e){err="Not enough memory to open this photo.";}
      final Bitmap result=b;final String error=err;final ArrayList<String> found=list;
      main.post(new Runnable(){public void run(){
        if(token!=generation||!started||isFinishing()){if(result!=null)result.recycle();return;}
        if(found!=null){paths=found;index=Math.max(0,paths.indexOf(want));}
        bitmap=result;image.setImageBitmap(result);
        label.setText(error!=null?error:new File(want).getName()+"  ("+(index+1)+" / "+paths.size()+")");
        image.setContentDescription(new File(want).getName());
      }});
    }});
  }
  @Override protected void onStart(){super.onStart();started=true;if(selected!=null&&image!=null)load(true);}
  @Override protected void onStop(){started=false;generation++;io.getQueue().clear();release();super.onStop();}
  @Override protected void onDestroy(){generation++;io.shutdownNow();super.onDestroy();}
  @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("photo",selected);}
  @Override public boolean onKeyDown(int key,KeyEvent e){
    if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_MEDIA_PREVIOUS){move(-1);return true;}
    if(key==KeyEvent.KEYCODE_DPAD_RIGHT||key==KeyEvent.KEYCODE_MEDIA_NEXT){move(1);return true;}
    if(key==KeyEvent.KEYCODE_BUTTON_B||key==KeyEvent.KEYCODE_ESCAPE){finish();return true;}
    return super.onKeyDown(key,e);
  }
}
