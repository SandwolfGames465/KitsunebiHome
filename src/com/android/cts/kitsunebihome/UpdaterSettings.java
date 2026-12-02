package com.android.cts.kitsunebihome;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Native TV OSD. This view never downloads, probes root/ADB, installs or clears a journal. */
final class UpdaterSettings {
    static final String LABEL = "Kitsunebi Updater";
    static final String APP = "app", ADB = "adb", ROOT = "root";
    static final String GITHUB = "github", DIRECT = "direct", FDROID = "fdroid";

    /** All calls are main-thread, cached/nonblocking. Mutations enqueue work and recheck
     * trust, installer-of-record, permissions and the durable barrier in the real controller.
     * Approval may launch ONLY an already-persisted Android installer approval intent.
     * No automatic privilege escalation or force-clear/retry of an unknown operation. */
    interface Controller {
        Snapshot snapshot();
        void update(String packageName);
        void updateAll();
        void add(SourceDraft source);
        void setBackend(String backend);
        void setNightly(boolean enabled);
        default void setAutomaticMode(UpdaterAutomaticPolicy.Mode mode) {
            throw new UnsupportedOperationException("Automatic update modes unavailable");
        }
        void approve(String packageName);
    }

    static final class AppRow {
        final String packageName, label, source, status, fingerprints;
        final boolean play, canApprove;
        AppRow(String packageName, String label, String source, String status,
               String fingerprints, boolean play, boolean canApprove) {
            this.packageName = packageName; this.label = label; this.source = source;
            this.status = status; this.fingerprints = fingerprints;
            this.play = play; this.canApprove = canApprove;
        }
    }
    static final class Snapshot {
        final List<AppRow> apps;
        final String status, backend, accessStatus;
        final boolean busy, nightly;
        final UpdaterAutomaticPolicy.Mode automaticMode;
        Snapshot(List<AppRow> apps, String status, boolean busy, boolean nightly,
                 String backend, String accessStatus) {
            this(apps,status,busy,nightly?UpdaterAutomaticPolicy.Mode.WIFI_ONLY:UpdaterAutomaticPolicy.Mode.OFF,backend,accessStatus);
        }
        Snapshot(List<AppRow> apps,String status,boolean busy,UpdaterAutomaticPolicy.Mode mode,
                 String backend,String accessStatus) {
            this.automaticMode=mode; boolean nightly=mode!=UpdaterAutomaticPolicy.Mode.OFF;
            this.apps = Collections.unmodifiableList(new ArrayList<AppRow>(apps));
            this.status = status; this.busy = busy; this.nightly = nightly;
            this.backend = backend; this.accessStatus = accessStatus;
        }
    }
    static final class SourceDraft {
        final String packageName, type, location, assetRegex, repositoryFingerprint;
        SourceDraft(String pkg, String type, String location, String assetRegex,
                    String repositoryFingerprint, boolean repositoryConfirmed) {
            if (FDROID.equals(type) && !repositoryConfirmed)
                throw new IllegalArgumentException("Confirm the repository fingerprint before adding this source.");
            this.packageName = clean(pkg);
            if (!this.packageName.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))
                throw new IllegalArgumentException("Enter the exact installed package name.");
            if (!GITHUB.equals(type) && !DIRECT.equals(type) && !FDROID.equals(type))
                throw new IllegalArgumentException("Choose a supported source.");
            this.type = type; this.location = clean(location);
            if (GITHUB.equals(type)) {
                if (!this.location.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_][A-Za-z0-9_.-]{0,99}"))
                    throw new IllegalArgumentException("Use owner/repository for GitHub.");
            } else requireHttps(this.location);
            this.assetRegex = clean(assetRegex);
            if (this.assetRegex.length() > 256) throw new IllegalArgumentException("Asset regex is too long.");
            this.repositoryFingerprint = FDROID.equals(type) ? fingerprint(repositoryFingerprint) : "";
        }
    }

    static String clean(String value) { return value == null ? "" : value.trim(); }
    static String fingerprint(String value) {
        String pin = clean(value).replace(":", "").replace(" ", "").toLowerCase(Locale.US);
        if (!pin.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("A certificate SHA-256 fingerprint needs 64 hexadecimal digits.");
        return pin;
    }
    static void requireHttps(String value) {
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawFragment() != null)
                throw new IllegalArgumentException("Use an HTTPS URL without credentials or a fragment.");
        } catch (java.net.URISyntaxException e) {
            throw new IllegalArgumentException("Enter a valid HTTPS URL.");
        }
    }
    static String displayFingerprint(String value) {
        StringBuilder b = new StringBuilder();
        String pin = fingerprint(value).toUpperCase(Locale.US);
        for (int i = 0; i < pin.length(); i += 2) {
            if (i != 0) b.append(' ');
            b.append(pin.substring(i, i + 2));
        }
        return b.toString();
    }
    static String appStatus(AppRow app) {
        return app.play ? "Skipped, managed by Google Play" : clean(app.status).isEmpty()
                ? "Not checked" : app.status;
    }
    static boolean canUpdate(Snapshot s, AppRow app) { return !s.busy && !app.play; }
    static String backendName(String backend) {
        return ADB.equals(backend) ? "ADB loopback" : ROOT.equals(backend) ? "Root" : "Android installer";
    }

    static OsdDialog show(Context c, Controller controller) {
        Page page = new Page(c, controller);
        page.show();
        return page;
    }

    /** Polls cached state only while shown. Updates labels in place, preserving D-pad focus. */
    static final class Page extends OsdDialog {
        final Context context;
        final Controller controller;
        final LinearLayout content, apps;
        final TextView state, backend, nightly, updateAll, add;
        final List<TextView> appViews = new ArrayList<TextView>();
        final List<String> appKeys = new ArrayList<String>();
        Snapshot latest;
        boolean renderedApps;
        final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable ticker = new Runnable() { public void run() {
            if (!isShowing()) return;
            refresh();
            handler.postDelayed(this, 1000);
        }};
        Page(final Context c, final Controller controller) {
            super(c); this.context = c; this.controller = controller;
            content = column(c);
            TextView title = note(c, LABEL); title.setTextColor(OsdDialog.ORANGE); title.setTextSize(22);
            content.addView(title);
            state = note(c, "Reading updater state"); state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            content.addView(state);
            content.addView(note(c, "Updates must match the installed app's exact current signing certificates. Google Play apps are always skipped."));
            action(c, content, "Check for updates (metadata only)", new Runnable() { public void run() {
                UpdaterAvailability.submit(c, null, true); refresh();
            }});
            content.addView(note(c, "Background checks do not download APKs or install. Direct APK URLs cannot report a version without an explicit Update."));
            updateAll = action(c, content, "Update All", new Runnable() { public void run() {
                Snapshot s = controller.snapshot();
                if (!s.busy) controller.updateAll();
                refresh();
            }});
            nightly = action(c, content, "", new Runnable() { public void run() {
                childAction(new Runnable() { public void run() {
                    UpdaterAutomaticDialog.show(c,controller.snapshot().automaticMode,false,
                        new UpdaterAutomaticDialog.Choice(){public void save(UpdaterAutomaticPolicy.Mode mode){
                            controller.setAutomaticMode(mode);refresh();
                        }});
                }});
            }});
            backend = action(c, content, "", new Runnable() { public void run() {
                childAction(new Runnable() { public void run() { chooseBackend(c, Page.this, controller); }});
            }});
            add = action(c, content, "Add update source", new Runnable() { public void run() {
                if (controller.snapshot().busy) return;
                childAction(new Runnable() { public void run() { chooseSource(c, Page.this, controller); }});
            }});
            TextView heading = note(c, "TRACKED APPS"); heading.setTextColor(OsdDialog.ORANGE); content.addView(heading);
            apps = column(c); content.addView(apps);
            action(c, content, "Back", new Runnable() { public void run() { back(); }});
            setContentView(OsdDialog.page(c, content, 620));
            body = content;
            firstFocus = updateAll;
        }
        @Override public void show() {
            super.show();
            if (isShowing()) getWindow().setLayout(OsdDialog.panelWidth(context, 620), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        @Override protected void onStart() {
            super.onStart(); refresh(); handler.removeCallbacks(ticker); handler.postDelayed(ticker, 1000);
        }
        @Override protected void onStop() { handler.removeCallbacks(ticker); super.onStop(); }
        @Override public void dismiss() { handler.removeCallbacks(ticker); super.dismiss(); }
        void refresh() {
            try {
                latest = controller.snapshot();
                nightly.setEnabled(true);
                state.setText((latest.busy ? "Busy. " : "") + clean(latest.status) + "\n" + UpdaterAvailability.status
                    + (latest.busy ? "\nAn unfinished or unknown operation blocks new installs and reboot. Recovery must verify completion; no force-clear is available." : ""));
                updateAll.setEnabled(!latest.busy);
                updateAll.setAlpha(latest.busy ? 0.5f : 1f);
                add.setEnabled(!latest.busy);
                add.setAlpha(latest.busy ? 0.5f : 1f);
                nightly.setText("Automatic updates  " + latest.automaticMode.label
                    + "\nAround 2 AM local. Metered networks follow your selected mode.");
                backend.setText("Install method  " + backendName(latest.backend) + "\n" + clean(latest.accessStatus));
                backend.setEnabled(!latest.busy);
                List<String> keys = new ArrayList<String>();
                for (AppRow app : latest.apps) keys.add(app.packageName);
                if (!renderedApps || !keys.equals(appKeys)) {
                    renderedApps = true;
                    Object focused = getCurrentFocus() == null ? null : getCurrentFocus().getTag();
                    apps.removeAllViews(); appViews.clear(); appKeys.clear(); appKeys.addAll(keys);
                    for (final AppRow app : latest.apps) {
                        TextView row = action(context, apps, "", new Runnable() { public void run() {
                            childAction(new Runnable() { public void run() { showApp(context, Page.this, controller, app.packageName); }});
                        }});
                        row.setTag(app.packageName); appViews.add(row);
                        if (app.packageName.equals(focused)) row.requestFocus();
                    }
                    if (latest.apps.isEmpty()) apps.addView(note(context, "No tracked apps. Add a source to begin."));
                }
                for (int i = 0; i < latest.apps.size(); i++) {
                    AppRow app = latest.apps.get(i);
                    appViews.get(i).setText((clean(app.label).isEmpty() ? app.packageName : app.label)
                        + "\n" + app.packageName + "\n" + app.source + "\n" + appStatus(app));
                }
            } catch (RuntimeException e) {
                state.setText("Updater state unavailable. No install was requested.");
                updateAll.setEnabled(false); add.setEnabled(false); backend.setEnabled(false); nightly.setEnabled(false);
            }
        }
    }

    static AppRow find(Snapshot snapshot, String pkg) {
        for (AppRow row : snapshot.apps) if (row.packageName.equals(pkg)) return row;
        return null;
    }
    static void showApp(final Context c, final Page parent, final Controller controller, final String pkg) {
        Snapshot s = controller.snapshot(); final AppRow app = find(s, pkg);
        if (app == null) { parent.refresh(); return; }
        LinearLayout body = column(c);
        body.addView(note(c, app.packageName + "\n" + app.source + "\n" + appStatus(app)));
        TextView pins = note(c, "Installed current APK certificate SHA-256\n" + app.fingerprints);
        pins.setTypeface(Typeface.MONOSPACE); body.addView(pins);
        final OsdDialog d = new OsdDialog.Builder(c).setTitle(app.label).setView(body).setPositiveButton("Back", null).create();
        TextView update = action(c, body, "Update", new Runnable() { public void run() {
            Snapshot fresh = controller.snapshot(); AppRow now = find(fresh, pkg);
            if (now != null && canUpdate(fresh, now)) controller.update(pkg);
            d.back(); parent.refresh();
        }});
        update.setEnabled(canUpdate(s, app));
        if (app.canApprove && !app.play) action(c, body, "Review downloaded update with Android installer", new Runnable() { public void run() {
            AppRow now = find(controller.snapshot(), pkg);
            if (now != null && now.canApprove && !now.play) controller.approve(pkg);
            d.back(); parent.refresh();
        }});
        d.firstFocus = update.isEnabled() ? update : d.getButton(DialogInterface.BUTTON_POSITIVE);
        d.show();
    }
    static void chooseBackend(final Context c, final Page parent, final Controller controller) {
        final String[] values = {APP, ADB, ROOT};
        final String[] labels = {"Android installer, approval may be required", "ADB loopback, explicit authorization required", "Root, explicit authorization required"};
        final OsdDialog[] dialog = new OsdDialog[1];
        dialog[0] = new OsdDialog.Builder(c).setTitle("Install method")
            .setMessage("No silent fallback to root or ADB. Access is checked when work runs.")
            .setItems(labels, new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
                if (!controller.snapshot().busy) controller.setBackend(values[which]);
                parent.refresh(); dialog[0].back();
            }}).setNegativeButton("Back", null).create();
        dialog[0].show();
    }
    static void chooseSource(final Context c, final Page parent, final Controller controller) {
        final String[] types = {GITHUB, DIRECT, FDROID, GITHUB};
        new OsdDialog.Builder(c).setTitle("Add update source")
            .setItems(new String[]{"GitHub release", "Direct HTTPS APK", "F-Droid repository", "KitsunebiHome GitHub releases"},
                new DialogInterface.OnClickListener() { public void onClick(DialogInterface d, int which) {
                    showForm(c, parent, controller, types[which], which == 3);
                }}).setNegativeButton("Back", null).show();
    }
    static void showForm(final Context c, final Page parent, final Controller controller,
                         final String type, boolean self) {
        final LinearLayout body = column(c);
        final EditText pkg = field(c, body, "Installed package name", self ? c.getPackageName() : "", false);
        final EditText location = field(c, body, GITHUB.equals(type) ? "GitHub owner/repository" : FDROID.equals(type) ? "F-Droid HTTPS repository URL" : "Direct HTTPS APK URL",
            self ? "SandwolfGames465/KitsunebiHome" : "", false);
        final EditText regex = GITHUB.equals(type) ? field(c, body, "APK asset regex (optional, RE2 syntax)", self ? "KitsunebiHome\\.apk" : "", false) : null;
        body.addView(note(c, "APK trust comes from Android's currently installed app certificates, not from the download. No manual APK fingerprint entry is required."));
        final EditText repo = FDROID.equals(type) ? field(c, body, "Approved repository signing certificate SHA-256", "", true) : null;
        final TextView error = note(c, ""); error.setTextColor(0xffffb38a); body.addView(error);
        final OsdDialog form = new OsdDialog.Builder(c).setTitle("Add " + (self ? "KitsunebiHome" : type) + " source")
            .setView(body).setNegativeButton("Back", null).create();
        TextView review = action(c, body, FDROID.equals(type) ? "Review repository fingerprint" : "Add source", new Runnable() { public void run() {
            try {
                final SourceDraft draft = new SourceDraft(pkg.getText().toString(), type, location.getText().toString(),
                    regex == null ? "" : regex.getText().toString(),
                    repo == null ? "" : repo.getText().toString(), true);
                if (!FDROID.equals(type)) {
                    if (controller.snapshot().busy) { error.setText("Updater busy. Wait for verified recovery before changing sources."); return; }
                    controller.add(draft); form.back(); parent.refresh(); return;
                }
                form.childAction(new Runnable() { public void run() {
                    confirm(c, controller, draft, new Runnable() { public void run() {
                        form.back(); parent.refresh();
                    }});
                }});
            } catch (RuntimeException e) { error.setText(e instanceof IllegalArgumentException ? e.getMessage() : "Source was not added. Check the package, source and updater state."); }
        }});
        form.firstFocus = pkg; form.show();
    }
    static void confirm(final Context c, final Controller controller, final SourceDraft draft, final Runnable saved) {
        LinearLayout body = column(c);
        body.addView(note(c, draft.packageName + "\n" + draft.type + "\n" + draft.location));
        if (!FDROID.equals(draft.type)) throw new IllegalArgumentException("Only F-Droid repositories need fingerprint approval.");
        String pins = "Repository certificate SHA-256\n" + displayFingerprint(draft.repositoryFingerprint);
        body.addView(note(c, "Compare this fingerprint with a trusted repository publisher channel, not a fingerprint offered by an untrusted download."));
        TextView fingerprints = note(c, pins); fingerprints.setTypeface(Typeface.MONOSPACE);
        body.addView(fingerprints);
        final CheckBox accepted = new CheckBox(c); accepted.setText("I verified this repository fingerprint through a trusted channel");
        accepted.setTextColor(0xffffffff); accepted.setFocusable(true); body.addView(accepted);
        final TextView error = note(c, ""); body.addView(error);
        final OsdDialog dialog = new OsdDialog.Builder(c).setTitle("Approve repository fingerprint")
            .setView(body).setNegativeButton("Back", null).create();
        action(c, body, "Approve and add source", new Runnable() { public void run() {
            if (!accepted.isChecked()) { error.setText("Verify the repository fingerprint and tick the confirmation first."); return; }
            if (controller.snapshot().busy) { error.setText("Updater busy. Wait for verified recovery before changing sources."); return; }
            try {
                controller.add(draft); dialog.back(); saved.run();
            } catch (RuntimeException e) { error.setText("Source was not added. Check the package, source and updater state."); }
        }});
        dialog.firstFocus = accepted; dialog.show();
    }
    static LinearLayout column(Context c) {
        LinearLayout layout = new LinearLayout(c); layout.setOrientation(LinearLayout.VERTICAL); return layout;
    }
    static TextView note(Context c, String text) {
        TextView view = new TextView(c); view.setText(text); view.setTextColor(0xffffffff); view.setTextSize(16);
        view.setPadding(OsdDialog.dpx(c, 16), OsdDialog.dpx(c, 10), OsdDialog.dpx(c, 16), OsdDialog.dpx(c, 10));
        return view;
    }
    static TextView action(Context c, LinearLayout parent, String label, final Runnable callback) {
        TextView view = OsdDialog.styledRow(c, label);
        view.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { callback.run(); }});
        parent.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return view;
    }
    static EditText field(Context c, LinearLayout parent, String label, String value, boolean multiline) {
        parent.addView(note(c, label));
        EditText edit = new EditText(c); edit.setTextColor(0xffffffff); edit.setText(value); edit.setHint(label);
        edit.setContentDescription(label); edit.setSelectAllOnFocus(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
        edit.setSingleLine(!multiline); if (multiline) { edit.setMinLines(2); edit.setMaxLines(6); }
        edit.setFocusable(true); edit.setFocusableInTouchMode(true);
        parent.addView(edit, new LinearLayout.LayoutParams(-1, -2)); return edit;
    }
}
