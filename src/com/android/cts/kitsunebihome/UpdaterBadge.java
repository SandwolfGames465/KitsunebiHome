package com.android.cts.kitsunebihome;

import android.database.ContentObserver;
import android.os.*;
import android.view.View;
import android.widget.TextView;
import java.util.concurrent.CopyOnWriteArrayList;

/** Attached-view lifetime observers. Rendering reads volatile memory only and does not replace rows,
 * change focusability, steal D-pad focus or intercept keys/touch. Colour is not the only signal.
 */
final class UpdaterBadge implements View.OnAttachStateChangeListener,Runnable {
    static final Handler MAIN=new Handler(Looper.getMainLooper());
    static final CopyOnWriteArrayList<UpdaterBadge> ACTIVE=new CopyOnWriteArrayList<UpdaterBadge>();
    final View view;
    final boolean menu;
    final String label;
    boolean attached,registered,shown,initialized;
    final ContentObserver observer=new ContentObserver(MAIN){
        @Override public void onChange(boolean self){if(attached)UpdaterAvailability.refresh(view.getContext());}
    };
    UpdaterBadge(View v,boolean m){this(v,m,m?"Launcher menu":UpdaterSettings.LABEL);}
    UpdaterBadge(View v,boolean m,String base){view=v;menu=m;label=base;v.addOnAttachStateChangeListener(this);if(v.isAttachedToWindow())onViewAttachedToWindow(v);}
    static void bindMenu(View v){new UpdaterBadge(v,true);}
    static void bindEntry(TextView v){new UpdaterBadge(v,false);}
    static void bindEntry(TextView v,String label){new UpdaterBadge(v,false,label);}
    static void changed(){MAIN.post(new Runnable(){public void run(){for(UpdaterBadge b:ACTIVE)b.run();}});}
    @Override public void onViewAttachedToWindow(View v){
        if(attached)return;attached=true;ACTIVE.add(this);
        try{v.getContext().getContentResolver().registerContentObserver(UpdaterAvailabilityProvider.uri(v.getContext()),false,observer);registered=true;}
        catch(RuntimeException unavailable){}
        UpdaterAvailability.start(v.getContext());UpdaterAvailability.refresh(v.getContext());run();
    }
    @Override public void onViewDetachedFromWindow(View v){
        attached=false;ACTIVE.remove(this);
        if(registered){try{v.getContext().getContentResolver().unregisterContentObserver(observer);}catch(RuntimeException unavailable){}registered=false;}
    }
    public void run(){
        if(!attached)return;
        boolean pending=UpdaterAvailability.pending;
        String base=label;
        if(initialized&&shown==pending)return;
        view.setContentDescription(base+(pending?", updates available":""));
        initialized=true;
        if(menu){shown=pending;view.invalidate();return;}
        TextView row=(TextView)view;
        {
            UpdateWarningDrawable warning=pending?new UpdateWarningDrawable():null;
            int size=Math.round(16*view.getResources().getDisplayMetrics().density);
            if(warning!=null)warning.setBounds(0,0,size,size);
            row.setCompoundDrawablePadding(Math.round(8*view.getResources().getDisplayMetrics().density));
            row.setCompoundDrawablesRelative(null,null,warning,null);shown=pending;
        }
    }
}
