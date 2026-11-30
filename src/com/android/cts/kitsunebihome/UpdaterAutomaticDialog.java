package com.android.cts.kitsunebihome;

import android.content.Context;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;

/** Existing crisp orange OSD, four native focusable radio rows and an explicit Save action. */
final class UpdaterAutomaticDialog {
    interface Choice {void save(UpdaterAutomaticPolicy.Mode mode);}
    static Dialog show(Context c,UpdaterAutomaticPolicy.Mode initial,final boolean setup,final Choice choice) {
        final UpdaterAutomaticPolicy.Mode[] modes=UpdaterAutomaticPolicy.Mode.values();
        String[] labels=new String[modes.length];
        for(int i=0;i<labels.length;i++)labels[i]=modes[i].label;
        final UpdaterAutomaticPolicy.Mode[] selected={setup?UpdaterAutomaticPolicy.Mode.OFF:initial};
        final boolean[] saved={false};
        if(setup){
            // Setup must also work before SAW/accessibility permission exists. This dialog
            // belongs only to the resumed Activity, unlike the overlay Control Panel.
            final AlertDialog dialog=new AlertDialog.Builder(c,android.R.style.Theme_Material_Dialog_Alert).setTitle("Automatic updates")
                .setView(UpdaterSettings.note(c,"Around 2 AM. Wi-Fi only includes unmetered Ethernet. Limited cell data updates only KitsunebiHome on metered networks. Manual checks always work. Auto Reboot is separate."))
                .setSingleChoiceItems(labels,0,new DialogInterface.OnClickListener(){
                    public void onClick(DialogInterface d,int which){selected[0]=modes[which];}
                }).setPositiveButton("Save",new DialogInterface.OnClickListener(){
                    public void onClick(DialogInterface d,int which){saved[0]=true;choice.save(selected[0]);}
                }).setNegativeButton("Keep off",null).create();
            dialog.setOnDismissListener(new DialogInterface.OnDismissListener(){
                public void onDismiss(DialogInterface d){if(!saved[0])choice.save(UpdaterAutomaticPolicy.Mode.OFF);}
            });
            dialog.show();return dialog;
        }
        final OsdDialog dialog=new OsdDialog.Builder(c).setTitle("Automatic updates")
            .setMessage("Check for updates is always available. Automatic installs run around 2 AM. Wi-Fi only means unmetered, including Ethernet. Limited cell data updates only KitsunebiHome on metered networks. Auto Reboot is separate.")
            .setSingleChoiceItems(labels,selected[0].ordinal(),new DialogInterface.OnClickListener(){
                public void onClick(DialogInterface d,int which){selected[0]=modes[which];}
            })
            .setPositiveButton("Save",new DialogInterface.OnClickListener(){
                public void onClick(DialogInterface d,int which){saved[0]=true;choice.save(selected[0]);}
            }).setNegativeButton(setup?"Keep off":"Cancel",null)
            .setOnDismissListener(new DialogInterface.OnDismissListener(){
                public void onDismiss(DialogInterface d){
                    // Back, outside, cancel and lifecycle dismissal never accept a highlighted mode.
                    if(setup&&!saved[0])choice.save(UpdaterAutomaticPolicy.Mode.OFF);
                }
            }).create();
        dialog.show();return dialog;
    }
}
