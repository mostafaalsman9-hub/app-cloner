package com.mano.cloner;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.text.InputType;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    private static final String ACTION_RESULT = "com.mano.cloner.INSTALL_RESULT";
    private static final String PREFS = "clones";
    private static final char[] KEYPASS = "clone2026".toCharArray();
    private static final int BG = 0xFF0E1116, CARD = 0xFF161B22, ACCENT = 0xFF3D7BFF,
            TEXT = 0xFFF2F5F9, MUTED = 0xFF8B98A9, LINE = 0xFF232B36;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout spaceBox;
    private TextView logView;
    private String pendingLabel;

    private final BroadcastReceiver installResult = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivity(confirm); } catch (Exception e) { log("مش قادر أفتح شاشة التثبيت: " + e); }
                }
                log("المثبّت طلب تأكيد — دوس \"تثبيت\".");
            } else if (status == PackageInstaller.STATUS_SUCCESS) {
                log("تم التثبيت ✓ النسخة بقت تطبيق عادي على الموبايل.");
                refreshSpace();
            } else {
                String hint;
                switch (status) {
                    case PackageInstaller.STATUS_FAILURE_INVALID: hint = "ملف النسخة مش مقبول من أندرويد."; break;
                    case PackageInstaller.STATUS_FAILURE_CONFLICT: hint = "في نسخة قديمة بنفس الاسم على الموبايل."; break;
                    case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: hint = "النسخة مش متوافقة مع الجهاز."; break;
                    case PackageInstaller.STATUS_FAILURE_STORAGE: hint = "مساحة التخزين مش كافية."; break;
                    case PackageInstaller.STATUS_FAILURE_BLOCKED: hint = "أندرويد أو مدير الجهاز منع التثبيت."; break;
                    default: hint = "كود " + status;
                }
                log("التثبيت فشل: " + hint + (msg == null ? "" : "\n" + msg));
            }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        buildUi();
        IntentFilter f = new IntentFilter(ACTION_RESULT);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(installResult, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(installResult, f);
        }
        refreshSpace();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(installResult); } catch (Exception ignored) { }
        super.onDestroy();
    }

    // ---------- UI ----------

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(3), 1f);
        return t;
    }

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), LINE);
        l.setBackground(g);
        l.setPadding(dp(14), dp(14), dp(14), dp(14));
        return l;
    }

    private Button action(String label, final boolean filled) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setTextSize(16);
        btn.setAllCaps(false);
        btn.setTextColor(filled ? Color.WHITE : TEXT);
        GradientDrawable g = new GradientDrawable();
        g.setColor(filled ? ACCENT : CARD);
        g.setCornerRadius(dp(14));
        if (!filled) g.setStroke(dp(1), LINE);
        btn.setBackground(g);
        btn.setPadding(dp(16), dp(14), dp(16), dp(14));
        return btn;
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(18), dp(28), dp(18), dp(28));
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = text("مُستنسِخ", 30, TEXT, true);
        root.addView(title);
        TextView sub = text("تنسخ أي تطبيق وتشغّله مرتين على نفس الموبايل. من غير روت، من غير إعلانات، وكل نسخة ليها ملفاتها وكوكيزها لوحدها.", 14, MUTED, false);
        sub.setPadding(0, dp(6), 0, dp(18));
        root.addView(sub);

        Button fromApps = action("استنسخ تطبيق من الموبايل", true);
        fromApps.setOnClickListener(v -> pickApp());
        root.addView(fromApps, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button fromFile = action("استنسخ من ملف APK", false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        fromFile.setOnClickListener(v -> pickApkFile());
        root.addView(fromFile, lp);

        TextView realHead = text("اللي التطبيقات بتشوفه فعلاً", 18, TEXT, true);
        realHead.setPadding(0, dp(24), 0, dp(10));
        root.addView(realHead);
        root.addView(realCard());

        TextView spaceHead = text("المساحة", 18, TEXT, true);
        spaceHead.setPadding(0, dp(24), 0, dp(10));
        root.addView(spaceHead);
        spaceBox = card();
        root.addView(spaceBox);

        TextView logHead = text("سجل العملية", 18, TEXT, true);
        logHead.setPadding(0, dp(22), 0, dp(10));
        root.addView(logHead);
        LinearLayout logCard = card();
        logView = text("جاهز.", 13, MUTED, false);
        logView.setTypeface(Typeface.MONOSPACE);
        logCard.addView(logView);
        root.addView(logCard);

        TextView notes = text(notesText(), 12, MUTED, false);
        notes.setPadding(0, dp(22), 0, 0);
        root.addView(notes);

        setContentView(scroll);
    }

    private String notesText() {
        return "إيه اللي بيشتغل فعلاً:\n"
                + "• كل نسخة تطبيق حقيقي لوحده: ليها أيقونة واسم، وتقدر تضيفها للشاشة الرئيسية من درج التطبيقات (اضغط عليها مطولاً واسحبها).\n"
                + "• ملفاتها وكوكيزها وحساباتها منفصلة تماماً عن الأصل، فتقدر تدخل بحساب تاني.\n"
                + "• التطبيقات اللي بتسأل عن الدولة أول مرة هتسألك تاني في النسخة الجديدة لأنها بتبدأ من الصفر.\n\n"
                + "إيه اللي مش ممكن من غير روت:\n"
                + "• السيريال والماك: أندرويد نفسه بيمنع أي تطبيق يشوفهم (السيريال بيرجع unknown والماك عشوائي)، فمفيش حاجة تتغيّر أصلاً.\n"
                + "• تحديد دولة وهمية لكل تطبيق: محتاج VPN لكل تطبيق أو روت، مش حاجة التطبيق يقدر يعملها.\n\n"
                + "• كل نسخة بتاخد اسم منسّق ولون وأيقونة خاصة بيها (لو التطبيق سامح)، عشان تفرّقها عن الأصل بسرعة.\n"
                + "• هوية الجهاز (سيريال/ماك/دولة) لكل مساحة: مُستنسِخ بيولّدها ويعرضها للتعليم، ومش بتأثر على التطبيقات المثبتة.\n\n"
                + "تطبيقات هترفض تشتغل كنسخة: اللي بتتحقق من توقيع التطبيق — واتساب، فيسبوك، انستجرام، تطبيقات جوجل، البنوك، وبلاي ستور. النسخة بتتوقّع بمفتاح مختلف، فالتطبيق بيكتشف إنه اتعدّل ويقفل. جرّب على التطبيقات العادية." ;
    }

    private void log(String line) {
        ui.post(() -> {
            String old = logView.getText().toString();
            if ("جاهز.".equals(old)) old = "";
            logView.setText(old + line + "\n");
        });
    }

    // ---------- space ----------

    private void refreshSpace() {
        spaceBox.removeAllViews();
        Set<String> saved = getSharedPreferences(PREFS, MODE_PRIVATE).getStringSet("list", new HashSet<String>());
        List<String> alive = new ArrayList<>();
        for (String entry : saved) {
            String pkg = entry.split("\\|")[0];
            try {
                getPackageManager().getPackageInfo(pkg, 0);
                alive.add(entry);
            } catch (Exception gone) {
                // uninstalled
            }
        }
        if (alive.isEmpty()) {
            spaceBox.addView(text("لسه مفيش نسخ. اعمل أول نسخة من الزرار اللي فوق.", 14, MUTED, false));
            return;
        }
        for (String entry : alive) {
            final String pkg = entry.split("\\|")[0];
            final String label = entry.contains("|") ? entry.substring(entry.indexOf('|') + 1) : pkg;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            ImageView icon = new ImageView(this);
            try {
                icon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));
            } catch (Exception e) {
                icon.setImageResource(android.R.drawable.sym_def_app_icon);
            }
            row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), 0, 0, 0);
            col.addView(text(label, 15, TEXT, true));
            col.addView(text(pkg, 11, MUTED, false));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button idBtn = action("الهوية", false);
            idBtn.setTextSize(12);
            idBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
            idBtn.setOnClickListener(v -> identityDialog(pkg, label));
            row.addView(idBtn);
            row.setOnClickListener(v -> {
                Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i == null) { log("مش لاقي شاشة تشغيل لـ " + pkg); return; }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(i); } catch (Exception e) { log("مش قادر أفتحه: " + e); }
            });
            row.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle(label)
                        .setMessage("تحب تعمل إيه في النسخة دي؟")
                        .setPositiveButton("إلغاء التثبيت", (d, w) -> {
                            Intent un = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg));
                            try { startActivity(un); } catch (Exception e) { log("مش قادر أفتح شاشة الإلغاء: " + e); }
                        })
                        .setNegativeButton("تفاصيل التطبيق", (d, w) -> {
                            Intent st = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
                            try { startActivity(st); } catch (Exception e) { log("مش قادر أفتح الإعدادات: " + e); }
                        })
                        .setNeutralButton("إغلاق", null)
                        .show();
                return true;
            });
            spaceBox.addView(row);
        }
    }

    private void remember(String pkg, String label) {
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        Set<String> set = new HashSet<>(sp.getStringSet("list", new HashSet<String>()));
        set.add(pkg + "|" + label);
        sp.edit().putStringSet("list", set).apply();
    }

    // ---------- picking ----------

    private void pickApp() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> ris;
        try {
            ris = pm.queryIntentActivities(main, 0);
        } catch (Exception e) {
            log("مش قادر أقرأ قائمة التطبيقات: " + e);
            return;
        }
        final List<String> names = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : ris) {
            String p = ri.activityInfo.packageName;
            if (p == null || p.equals(getPackageName()) || !seen.add(p)) continue;
            names.add(String.valueOf(ri.loadLabel(pm)) + "\n" + p);
            pkgs.add(p);
        }
        if (names.isEmpty()) { log("مفيش تطبيقات ظاهرة."); return; }
        String[] items = names.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("اختار التطبيق اللي عايز تنسخه")
                .setItems(items, (d, which) -> confirmClone(pkgs.get(which), names.get(which).split("\n")[0]))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void pickApkFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try {
            startActivityForResult(i, 77);
        } catch (Exception e) {
            log("مفيش تطبيق بيختار ملفات: " + e);
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 77 && res == RESULT_OK && data != null && data.getData() != null) {
            final Uri uri = data.getData();
            log("بقرأ الملف المختار…");
            new Thread(() -> {
                try {
                    File work = workDir();
                    File src = new File(work, "input.apk");
                    copyUri(uri, src);
                    byte[] man = ZipRewrite.readEntry(src, "AndroidManifest.xml");
                    if (man == null) throw new Exception("الملف ده مش APK صالح");
                    final String oldPkg = Axml.packageOf(man);
                    if (oldPkg == null) throw new Exception("مش لاقي اسم الباكدج جوه الملف");
                    ui.post(() -> confirmCloneFile(src, oldPkg));
                } catch (Exception e) {
                    log("فشل: " + msg(e));
                }
            }).start();
        }
    }

    private void confirmClone(final String pkg, final String label) {
        final int n = nextIndex(pkg);
        final EditText input = new EditText(this);
        input.setText(Theme.suggest(label, n));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.selectAll();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(text("اسم النسخة على الموبايل", 12, MUTED, false));
        box.addView(input);
        final CheckBox idBox = identityCheckBox();
        box.addView(idBox);
        TextView note = text("هتاخد كمان لون وأيقونة خاصة بيها عشان تفرّقها عن الأصل.\n"
                + "لو التطبيق بيمنع تغيير أيقونته، هتفضل أيقونته الأصلية.", 11, MUTED, false);
        note.setPadding(0, dp(8), 0, 0);
        box.addView(note);
        new AlertDialog.Builder(this)
                .setTitle("نسخة من " + label)
                .setView(box)
                .setPositiveButton("اعمل النسخة", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) name = Theme.suggest(label, n);
                    startClone(pkg, name, null, n, idBox.isChecked());
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void confirmCloneFile(final File src, final String oldPkg) {
        final String base = oldPkg.substring(oldPkg.lastIndexOf('.') + 1);
        final int n = 1;
        final EditText input = new EditText(this);
        input.setText(Theme.suggest(base, n));
        input.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(8), dp(20), dp(4));
        box.addView(text(oldPkg, 11, MUTED, false));
        box.addView(text("اسم النسخة على الموبايل", 12, MUTED, false));
        box.addView(input);
        final CheckBox idBox = identityCheckBox();
        box.addView(idBox);
        new AlertDialog.Builder(this)
                .setTitle("نسخة من ملف APK")
                .setView(box)
                .setPositiveButton("اعمل النسخة", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) name = Theme.suggest(base, n);
                    startClone(null, name, src, n, idBox.isChecked());
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ---------- clone ----------

    private File workDir() {
        File w = new File(getCacheDir(), "cloner");
        if (!w.exists()) w.mkdirs();
        return w;
    }

    private CheckBox identityCheckBox() {
        CheckBox c = new CheckBox(this);
        c.setText("هوية وهمية جوه التطبيق (تجريبي)");
        c.setTextColor(TEXT);
        c.setTextSize(13);
        c.setChecked(true);
        c.setPadding(0, dp(10), 0, 0);
        return c;
    }

    private void startClone(final String installedPkg, final String label, final File apkFile,
                            final int slot, final boolean fakeInside) {
        log("— بدأت العملية —");
        new Thread(() -> {
            try {
                if (!getPackageManager().canRequestPackageInstalls()) {
                    log("لازم تسمح بتثبيت تطبيقات من مُستنسِخ. بفتح الإعدادات…");
                    ui.post(() -> {
                        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()));
                        try { startActivity(i); } catch (Exception e) { log("افتح الإعدادات يدوي: تثبيت تطبيقات غير معروفة"); }
                    });
                }
                File work = workDir();
                List<File> inputs = new ArrayList<>();
                String basePkg;
                if (apkFile != null) {
                    basePkg = Axml.packageOf(ZipRewrite.readEntry(apkFile, "AndroidManifest.xml"));
                    inputs.add(apkFile);
                } else {
                    ApplicationInfo ai = getPackageManager().getApplicationInfo(installedPkg, 0);
                    basePkg = ai.packageName;
                    File base = new File(ai.sourceDir);
                    if (!base.canRead()) {
                        throw new Exception("أندرويد مش سامحلي أقرأ ملف التطبيق ده. حمّل ملف APK بتاعه واستنسخه من الزرار التاني.");
                    }
                    inputs.add(base);
                    // Every split has to travel with the base, otherwise the installer refuses the whole session.
                    java.util.LinkedHashSet<String> splitPaths = new java.util.LinkedHashSet<>();
                    if (ai.splitSourceDirs != null) {
                        for (String sp : ai.splitSourceDirs) if (sp != null) splitPaths.add(sp);
                    }
                    if (ai.splitPublicSourceDirs != null) {
                        for (String sp : ai.splitPublicSourceDirs) if (sp != null) splitPaths.add(sp);
                    }
                    for (String sp : splitPaths) {
                        File f = new File(sp);
                        if (!f.canRead()) {
                            throw new Exception("مش قادر أقرأ جزء من التطبيق (" + f.getName() + "). النسخة محتاجة كل أجزاء التطبيق، ومفيش فايدة أثبّت الجزء الأساسي لوحده.");
                        }
                        inputs.add(f);
                    }
                    int declaredSplits = ai.splitNames == null ? 0 : ai.splitNames.length;
                    if (declaredSplits > 0 && splitPaths.isEmpty()) {
                        throw new Exception("التطبيق ده متقسم " + declaredSplits + " أجزاء، وأندرويد مش مديني ملفات الأجزاء دي. مش هينفع أعمل نسخة منه من هنا.");
                    }
                }
                int n = nextIndex(basePkg);
                String newPkg = CloneEngine.clonePackage(basePkg, n);
                String newLabel = label;
                log("الاسم الجديد: " + newLabel + "  (" + newPkg + ")");
                if (inputs.size() > 1) {
                    log("التطبيق متقسم " + inputs.size() + " ملفات — هننسخهم كلهم ونثبّتهم في جلسة واحدة.");
                    for (File f : inputs) log("   • " + f.getName() + "  (" + (f.length() / 1048576) + " م.ب)");
                }

                KeyStore ks = KeyStore.getInstance("PKCS12");
                try (InputStream in = getAssets().open("clone.p12")) { ks.load(in, KEYPASS); }

                Map<String, String> identity = null;
                byte[] rtDex = null;
                if (fakeInside) {
                    identity = identityValues(basePkg);
                    try (InputStream in = getAssets().open("fakedevice.dex")) {
                        rtDex = ZipRewrite.readAll(in);
                    } catch (Throwable t) {
                        log("• ملف الهوية مش موجود جوه مُستنسِخ: " + t);
                    }
                    if (rtDex != null) {
                        log("هوية وهمية: هتتحقن جوه كود التطبيق (سيريال، ماك، Android ID، موديل، دولة).");
                    }
                }
                List<CloneEngine.Cloned> out = CloneEngine.clone(inputs, newPkg, newLabel, work, ks, KEYPASS,
                        Theme.colorFor(slot), slot, new BitmapPaint(), identity, rtDex, this::log);
                List<File> apks = new ArrayList<>();
                for (CloneEngine.Cloned c : out) apks.add(c.file);
                log("بثبّت النسخة…");
                installApks(apks, newPkg, newLabel);
            } catch (Throwable t) {
                log("فشل: " + msg(t));
            }
        }).start();
    }

    private int nextIndex(String pkg) {
        for (int n = 1; n < 30; n++) {
            try {
                getPackageManager().getPackageInfo(pkg + ".cln" + n, 0);
            } catch (Exception free) {
                return n;
            }
        }
        return 30;
    }

    private void installApks(List<File> files, String newPkg, String label) throws Exception {
        PackageInstaller pi = getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(newPkg);
        long total = 0;
        for (File f : files) total += f.length();
        sp.setSize(total);
        int id = pi.createSession(sp);
        PackageInstaller.Session s = pi.openSession(id);
        try {
            for (int k = 0; k < files.size(); k++) {
                File f = files.get(k);
                String name = (k == 0 ? "base" : "split_" + k) + ".apk";
                try (InputStream in = new FileInputStream(f);
                     OutputStream out = s.openWrite(name, 0, f.length())) {
                    byte[] buf = new byte[1 << 16];
                    int r;
                    while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                }
            }
            log("اتبعت " + files.size() + " ملف للتثبيت (جلسة " + id + ").");
            Intent i = new Intent(ACTION_RESULT).setPackage(getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent cb = PendingIntent.getBroadcast(this, id, i, flags);
            s.commit(cb.getIntentSender());
        } finally {
            s.close();
        }
        remember(newPkg, label);
    }

    private void copyUri(Uri uri, File dst) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(dst)) {
            if (in == null) throw new Exception("مش قادر أفتح الملف");
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        }
    }

    // ---------- simulated device identity ----------

    private LinearLayout realCard() {
        LinearLayout c = card();
        String serial;
        try {
            serial = Build.getSerial();
        } catch (Throwable t) {
            serial = "مش متاح للتطبيقات";
        }
        if (serial == null || serial.equals(Build.UNKNOWN)) serial = "unknown";
        String mac = "02:00:00:00:00:00";
        try {
            java.util.Enumeration<java.net.NetworkInterface> en = java.net.NetworkInterface.getNetworkInterfaces();
            while (en != null && en.hasMoreElements()) {
                java.net.NetworkInterface ni = en.nextElement();
                if (!ni.getName().startsWith("wlan")) continue;
                byte[] hw = ni.getHardwareAddress();
                if (hw == null) continue;
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < hw.length; i++) { if (i > 0) sb.append(':'); sb.append(String.format("%02X", hw[i])); }
                mac = sb.toString();
                break;
            }
        } catch (Throwable ignored) { }
        String aid = "—";
        try {
            aid = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable ignored) { }

        c.addView(text("ده اللي أي تطبيق مثبّت على الموبايل بيقراه — ومفيش تطبيق عادي يقدر يغيّره:", 12, MUTED, false));
        c.addView(row2("السيريال", serial));
        c.addView(row2("عنوان الماك", mac));
        c.addView(row2("Android ID", aid));
        c.addView(row2("الموديل", Build.MANUFACTURER + " " + Build.MODEL));
        TextView note = text("السيريال بيرجع unknown لأي تطبيق عادي، والماك اللي بيظهر هو قيمة ثابتة مش الماك الحقيقي. الـ Android ID كمان بيختلف من تطبيق لتطبيق. عشان كده التطبيقات أصلاً مش شايفة حاجة تتغيّر.", 11, MUTED, false);
        note.setPadding(0, dp(8), 0, 0);
        c.addView(note);
        return c;
    }

    private LinearLayout row2(String k, String v) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setPadding(0, dp(6), 0, 0);
        TextView a = text(k, 13, MUTED, false);
        TextView b = text(v == null ? "—" : v, 13, TEXT, true);
        b.setTypeface(Typeface.MONOSPACE);
        b.setPadding(dp(10), 0, 0, 0);
        l.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f));
        l.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f));
        return l;
    }

    private String[] loadIdentity(String pkg) {
        String raw = getSharedPreferences("identity", MODE_PRIVATE).getString(pkg, null);
        if (raw != null) {
            String[] parts = raw.split(";");
            if (parts.length == 4) return parts;
        }
        long seed = (pkg + System.currentTimeMillis()).hashCode();
        String[] id = {SimIdentity.serial(seed), SimIdentity.mac(seed), SimIdentity.androidId(seed), "EG"};
        saveIdentity(pkg, id);
        return id;
    }

    /** Placeholder -> value map for the identity helper injected into the clone. */
    private Map<String, String> identityValues(String pkg) {
        String[] id = loadIdentity(pkg);
        String[] prof = SimIdentity.profile(pkg.hashCode());
        Map<String, String> m = new HashMap<>();
        m.put("@@id_serial@@", id[0]);
        m.put("@@id_mac@@", id[1]);
        m.put("@@id_android_id@@", id[2]);
        m.put("@@id_country@@", id[3]);
        m.put("@@id_manufacturer@@", prof[0]);
        m.put("@@id_brand@@", prof[1]);
        m.put("@@id_model@@", prof[2]);
        m.put("@@id_device@@", prof[3]);
        m.put("@@id_product@@", prof[4]);
        m.put("@@id_hardware@@", prof[5]);
        m.put("@@id_board@@", prof[6]);
        return m;
    }

    private void saveIdentity(String pkg, String[] id) {
        getSharedPreferences("identity", MODE_PRIVATE).edit()
                .putString(pkg, id[0] + ";" + id[1] + ";" + id[2] + ";" + id[3]).apply();
    }

    private void identityDialog(final String pkg, final String label) {
        final String[] id = loadIdentity(pkg);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(20), dp(12), dp(20), dp(8));

        box.addView(text(label, 16, TEXT, true));
        box.addView(text(pkg, 11, MUTED, false));

        TextView simHead = text("القيم المحاكاة (مُستنسِخ بيولّدها وبيعرضها)", 13, ACCENT, true);
        simHead.setPadding(0, dp(14), 0, dp(4));
        box.addView(simHead);
        box.addView(row2("السيريال", id[0]));
        box.addView(row2("الماك", id[1]));
        box.addView(row2("Android ID", id[2]));
        box.addView(row2("الدولة", SimIdentity.countryName(id[3]) + " (" + id[3] + ")"));
        box.addView(row2("المنطقة الزمنية", SimIdentity.zone(id[3])));
        String[] prof = SimIdentity.profile(pkg.hashCode());
        box.addView(row2("الموديل", prof[1] + " " + prof[2]));

        TextView realHead = text("الحقيقة", 13, ACCENT, true);
        realHead.setPadding(0, dp(14), 0, dp(4));
        box.addView(realHead);
        TextView real = text("لما تعمل نسخة ومربّع «هوية وهمية جوه التطبيق» مفعّل، مُستنسِخ بيدخل القيم دي جوه كود النسخة نفسها، فالتطبيق بيقراها بدل قيم الموبايل الحقيقية.\n"
                + "اللي مش بيتغطى: التطبيقات اللي بتتحقق من نفسها أو بتسأل خدمات جوجل عن الجهاز (زي واتساب وفيسبوك والبنوك) هتفضل شايفة الحقيقة أو ترفض النسخة. وقراءة السيريال بطرق غير مباشرة (reflection) برضه بتوصل للقيمة الحقيقية.", 12, MUTED, false);
        box.addView(real);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("هوية الجهاز — محاكاة")
                .setView(sv)
                .setPositiveButton("توليد من جديد", (d, w) -> {
                    String[] fresh = {SimIdentity.serial(System.nanoTime()), SimIdentity.mac(System.nanoTime()),
                            SimIdentity.androidId(System.nanoTime()), id[3]};
                    saveIdentity(pkg, fresh);
                    identityDialog(pkg, label);
                })
                .setNegativeButton("تغيير الدولة", (d, w) -> countryPicker(pkg, label))
                .setNeutralButton("إغلاق", null)
                .show();
    }

    private void countryPicker(final String pkg, final String label) {
        new AlertDialog.Builder(this)
                .setTitle("اختار الدولة (محاكاة)")
                .setItems(SimIdentity.COUNTRY_NAMES, (d, which) -> {
                    String[] id = loadIdentity(pkg);
                    id[3] = SimIdentity.COUNTRY_CODES[which];
                    saveIdentity(pkg, id);
                    identityDialog(pkg, label);
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private String msg(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) m = t.getClass().getSimpleName();
        return m;
    }
}
