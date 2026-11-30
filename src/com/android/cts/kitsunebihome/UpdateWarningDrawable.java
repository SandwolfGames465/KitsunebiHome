package com.android.cts.kitsunebihome;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Original vector paths, no bitmap or borrowed artwork. Red warning triangle and white bang. */
final class UpdateWarningDrawable extends Drawable {
    static final int RED=0xffe52e37;
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path triangle=new Path();
    int alpha=255;
    UpdateWarningDrawable(){triangle.moveTo(12,1);triangle.lineTo(23,22);triangle.lineTo(1,22);triangle.close();}
    @Override public void draw(Canvas c){
        Rect b=getBounds();int save=c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
        paint.setColor(RED);paint.setAlpha(alpha);paint.setStyle(Paint.Style.FILL);c.drawPath(triangle,paint);
        paint.setColor(Color.WHITE);paint.setAlpha(alpha);c.drawRect(11,7,13,14.5f,paint);c.drawCircle(12,18,1.15f,paint);
        c.restoreToCount(save);
    }
    /** Overlay without changing the three-line button's 48dp hit target, routing or padding. */
    static void drawBadge(Canvas canvas,Rect bounds){
        int save=canvas.save();
        float size=bounds.width()*.50f;
        canvas.translate(bounds.right-size,bounds.top);
        canvas.scale(size/24f,size/24f);
        // Cached original vector instance has no per-frame paths/paints/allocations.
        MENU.setBounds(0,0,24,24);MENU.draw(canvas);
        canvas.restoreToCount(save);
    }
    private static final UpdateWarningDrawable MENU=new UpdateWarningDrawable();
    @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
