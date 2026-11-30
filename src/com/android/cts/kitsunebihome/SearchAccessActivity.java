package com.android.cts.kitsunebihome;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

/** Explicit user-driven SAF picker. No broad permission silently requested or network tree accepted. */
public class SearchAccessActivity extends Activity {
  @Override protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    if (saved != null) return;
    try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 71); }
    catch (RuntimeException e) { Toast.makeText(this, "No folder picker is available", Toast.LENGTH_LONG).show(); finish(); }
  }
  @Override protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request != 71) return;
    if (result == RESULT_OK && data != null) {
      Uri tree = data.getData();
      if (!SearchIndex.treeAllowed(tree)) Toast.makeText(this, "Choose internal storage, SD or USB. Private and network folders are excluded.", Toast.LENGTH_LONG).show();
      else try {
        int flags = data.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (flags == 0) throw new SecurityException();
        getContentResolver().takePersistableUriPermission(tree, flags);
        SearchIndex.get(this).refresh(true, null);
        Toast.makeText(this, "Local folder added to search", Toast.LENGTH_SHORT).show();
      } catch (RuntimeException e) { Toast.makeText(this, "Folder access could not be saved", Toast.LENGTH_LONG).show(); }
    }
    finish();
  }
}
