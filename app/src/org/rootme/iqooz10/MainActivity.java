package org.rootme.iqooz10;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONObject;

import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuRemoteProcess;

/**
 * RootMeIqooZ10 - runs the lpe exploit through Shizuku, without adb from a PC.
 *
 * Shizuku (started over adb or wireless adb) executes commands as uid 2000 /
 * u:r:shell:s0, which is exactly the context the exploit expects.  The binary
 * is embedded in assets, so nothing has to be pushed to the device.
 *
 * UI is modelled on GhostLock: black page, #242424 cards with 24dp corners,
 * colored status hero, big blue pill button, log in a modal sheet.
 */
public class MainActivity extends Activity {

    private static final String TAG = "RootMeIqooZ10";
    private static final int REQ_PERM = 0x51;

    private static final String DIR = "/data/local/tmp/lpe";
    private static final String BIN = DIR + "/lpe";
    private static final String MARKER = DIR + "/.last-run-boot";
    private static final String PIDF = DIR + "/.run.pid";
    private static final String LOGDIR = DIR + "/logs";
    private static final String ROOT_SCRIPT = DIR + "/root_logs.sh";
    private static final String SDCARD_ROOT = "/sdcard/RootMeIqooZ10-logs";
    private static final String PKG_FILE = "/data/local/tmp/su_manager_pkg";
    private static final String UPDATE_API =
            "https://api.github.com/repos/melon4ik666/RootMeIqooZ10/releases/latest";
    private static final String UPDATE_URL =
            "https://github.com/melon4ik666/RootMeIqooZ10/releases/latest";

    /**
     * KernelSU-family managers, in auto-detect order.  GhostLock only probes
     * its four packages; we keep those and add the other popular forks.
     * The exploit reads the chosen package from PKG_FILE.
     *
     * repo is the GitHub repository that publishes the manager APK;
     * assetMust / assetNot / tagPrefix narrow the APK asset down to a build
     * whose package is pkg.  An empty repo means automatic download is not
     * available and page is opened in the browser instead.
     */
    private static final class ManagerInfo {
        final String label;
        final String pkg;
        final String repo;
        final String assetMust;
        final String assetNot;
        final String tagPrefix;
        final String page;

        ManagerInfo(String label, String pkg, String repo, String assetMust,
                    String assetNot, String tagPrefix, String page) {
            this.label = label;
            this.pkg = pkg;
            this.repo = repo;
            this.assetMust = assetMust;
            this.assetNot = assetNot;
            this.tagPrefix = tagPrefix;
            this.page = page;
        }
    }

    private static final ManagerInfo[] MANAGERS = {
            new ManagerInfo("KernelSU", "me.weishu.kernelsu",
                    "tiann/KernelSU", "", "", "",
                    "https://github.com/tiann/KernelSU/releases"),
            new ManagerInfo("KernelSU Next", "com.rifsxd.ksunext",
                    "KernelSU-Next/KernelSU-Next", "", "spoofed", "",
                    "https://github.com/KernelSU-Next/KernelSU-Next/releases"),
            new ManagerInfo("FinaSU", "me.yuki.fina",
                    "LyraVoid/FinaSU", "", "", "",
                    "https://github.com/LyraVoid/FinaSU/releases"),
            new ManagerInfo("SukiSU Ultra", "com.sukisu.nova",
                    "SukiSU-Nova/SukiSU-Nova", "nova", "", "",
                    "https://github.com/SukiSU-Nova/SukiSU-Nova/releases"),
            new ManagerInfo("SukiSU Ultra (legacy)", "com.sukisu.ultra",
                    "", "", "", "",
                    "https://github.com/SukiSU-Nova/SukiSU-Nova/releases"),
            new ManagerInfo("ReSukiSU", "com.resukisu.resukisu",
                    "Baka-SU/BakaSU", "", "", "",
                    "https://github.com/Baka-SU/BakaSU/releases"),
            new ManagerInfo("KowSU / SuperManager", "com.kowx712.supermanager",
                    "", "", "", "",
                    "https://t.me/kowsu_build"),
            new ManagerInfo("KernelSU (debug)", "me.weishu.kernelsu.pr",
                    "", "", "", "",
                    "https://github.com/tiann/KernelSU/releases"),
    };

    private static ManagerInfo managerByPkg(String pkg) {
        for (ManagerInfo m : MANAGERS) {
            if (m.pkg.equals(pkg)) return m;
        }
        return null;
    }

    /**
     * Installed state for the UI.  stManagers comes from the Shizuku preflight
     * and is empty while Shizuku is down; the PackageManager check still works
     * because every listed manager is declared in the manifest {@code queries}.
     */
    private boolean managerInstalled(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (stManagers.contains(pkg)) return true;
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** One kernel profile: exact uname -r release, asset, expected sha256 and tag. */
    private static final class Profile {
        final String release;
        final String asset;
        final String sha;
        final long size;
        final String tag;

        Profile(String release, String asset, String sha, long size, String tag) {
            this.release = release;
            this.asset = asset;
            this.sha = sha;
            this.size = size;
            this.tag = tag;
        }
    }

    /**
     * Supported kernels. Selection is an exact full-string match against
     * uname -r; an unknown kernel is refused rather than guessed.
     */
    private static final Profile[] PROFILES = {
            new Profile(
                    "6.1.145-android14-11-g74d1702dab4d-ab14669069",
                    "lpe-g74d1702",
                    "ba4a79e5a1c5f804d3dfe5aca7650c7f93b49393e2b2fc6ba3b85485c75e6f02",
                    644120L,
                    "g74d1702"),
            new Profile(
                    "6.1.145-android14-11-g0f62335d867d-ab16017550",
                    "lpe-g0f62335d",
                    "8ff77fac8916a00890595cf4269a14274c1491e4e3b1af10884644ee0e1c3290",
                    644120L,
                    "g0f62335d"),
            new Profile(
                    "6.6.127-android15-8-g74f250df7ca1-abogki587457014-4k",
                    "lpe-g74f250df",
                    "7f692379331138c0f2fdf921fdd46e42532d97f5ad9aaf356baa0ae45d39eb85",
                    644120L,
                    "g74f250df"),
    };

    private static Profile findProfile(String release) {
        if (release == null) return null;
        for (Profile p : PROFILES) {
            if (p.release.equals(release)) return p;
        }
        return null;
    }

    private static final long RUN_TIMEOUT_MS = 180_000L;

    private static final String[] ENV = {
            "PATH=/system/bin:/system/xbin:/vendor/bin:/odm/bin",
            "HOME=" + DIR,
            "TMPDIR=" + DIR,
            "ANDROID_ROOT=/system",
            "ANDROID_DATA=/data",
    };

    // GhostLock palette: Miuix dark scheme + the literal colors its
    // ActivationStatusCard uses (source: alfzki/ghostlock-app, GhostlockUI.kt)
    private static final int C_BG = 0xFF000000;
    private static final int C_CARD = 0xFF242424;
    private static final int C_TEXT = 0xFFE6E8EB;
    private static final int C_MUTED = 0xFF9AA0A6;
    private static final int C_VALUE = 0xFFA2A6AB;   // onSurface at 68% alpha
    private static final int C_BLUE = 0xFF277AF7;
    private static final int C_GREEN_BG = 0xFF1A3825;
    private static final int C_GREEN = 0xFF36D167;
    private static final int C_AMBER_BG = 0xFF3E2F1B;
    private static final int C_AMBER = 0xFFF5A623;
    private static final int C_RED_BG = 0xFF4A1D1D;
    private static final int C_RED = 0xFFF72727;
    private static final int C_TRACK = 0xFF4A4A4A;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout heroCard;
    private TextView heroTitle;
    private TextView heroSub;
    private HeroIcon heroIcon;
    private TextView vModel;
    private TextView vKernel;
    private TextView vBoot;
    private TextView vKsu;
    private TextView vMarker;
    private TextView vLpe;
    private TextView vShell;
    private TextView vManager;
    private Button btnPrimary;
    private View rowManager;
    private View rowProbe;
    private View rowInstall;
    private Switch swShowLog;
    private Switch swSafeMode;
    private Switch swLoaded;
    private Switch swSecond;

    private Dialog logDialog;
    private TextView logText;
    private ScrollView logScroll;

    private LinearLayout updateCard;
    private TextView updateTitle;
    private TextView updateSub;
    private View rowUpdate;
    private Dialog updateDialog;
    private volatile boolean updateChecking;
    private volatile String updateTag = "";
    private volatile String updateUrl = UPDATE_URL;

    private volatile boolean managerInstalling;
    private volatile boolean managerInstallCancelled;
    private volatile String pendingManagerInstall = "";
    private Dialog installDialog;
    private TextView installStatus;

    private SharedPreferences prefs;

    private volatile boolean busy;
    private volatile boolean showLog = true;
    private volatile boolean stopping;
    private volatile boolean refreshing;
    private final AtomicBoolean logDirty = new AtomicBoolean();
    private final AtomicBoolean rootLogsTriggered = new AtomicBoolean();
    private volatile Process proc;
    private boolean askedPerm;

    private final StringBuilder logBuf = new StringBuilder();

    // cached preflight state
    private volatile String stBoot = "";
    private volatile String stKsu = "";
    private volatile String stMarker = "";
    private volatile String stSha = "";
    private volatile String stSize = "";
    private volatile String stModel = "";
    private volatile Set<String> stManagers = Collections.emptySet();
    private volatile String stKernel = "";
    private volatile String loggedKernel = null;
    private volatile String stUid = "";
    private volatile String stCtx = "";
    private volatile int stApi = -1;
    private volatile boolean stShizuku;
    private volatile boolean stPerm;

    private final Runnable timeoutKill = new Runnable() {
        @Override
        public void run() {
            appendLog(getString(R.string.log_timeout, RUN_TIMEOUT_MS / 1000));
            killProcess();
        }
    };

    private final Shizuku.OnRequestPermissionResultListener permListener =
            new Shizuku.OnRequestPermissionResultListener() {
                @Override
                public void onRequestPermissionResult(int requestCode, int grantResult) {
                    if (requestCode != REQ_PERM) return;
                    boolean ok = grantResult == PackageManager.PERMISSION_GRANTED;
                    toast(ok ? getString(R.string.toast_perm_granted)
                            : getString(R.string.toast_perm_denied));
                    refreshStatus();
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("rootme", MODE_PRIVATE);

        getWindow().setStatusBarColor(C_BG);
        getWindow().setNavigationBarColor(C_BG);

        buildUi();

        try {
            Shizuku.addRequestPermissionResultListener(permListener);
        } catch (Throwable t) {
            Log.w(TAG, "addRequestPermissionResultListener: " + t);
        }

        appendLog(getString(R.string.log_app_start));
        refreshStatus();

        String cachedTag = prefs.getString("update_tag", "");
        if (!cachedTag.isEmpty() && isNewerVersion(cachedTag, currentVersionName()))
            showUpdateBanner(cachedTag, prefs.getString("update_url", UPDATE_URL));
        requestUpdateCheck(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        continuePendingManagerInstall();
    }

    @Override
    protected void onDestroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) {
        }
        if (logDialog != null) {
            logDialog.dismiss();
            logDialog = null;
        }
        if (updateDialog != null) {
            updateDialog.dismiss();
            updateDialog = null;
        }
        if (installDialog != null) {
            managerInstallCancelled = true;
            installDialog.dismiss();
            installDialog = null;
        }
        super.onDestroy();
    }

    // ---------------------------------------------------------------- UI ----

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private GradientDrawable bg(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    /**
     * Layout mirrors GhostLock's Miuix screen: black page, 16dp cards, a hero
     * status card with a huge glyph bleeding out of its bottom-right corner,
     * big label + dim value pairs, preference rows, and a primary button.
     */
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets sys = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                            | android.view.WindowInsets.Type.displayCutout());
            v.setPadding(0, sys.top, 0, sys.bottom + dp(8));
            return insets;
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(2), dp(12), dp(12));
        scroll.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText(getString(R.string.app_name));
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setPadding(dp(16), dp(6), 0, dp(14));
        content.addView(title);

        // hero card: text on the left, oversized glyph clipped by the corner
        heroCard = new FrameLayout(this);
        heroCard.setBackground(bg(C_CARD, 16));
        heroCard.setClipToOutline(true);
        heroCard.setMinimumHeight(dp(110));
        heroCard.setClickable(true);
        heroCard.setOnClickListener(v -> refreshStatus());

        heroIcon = new HeroIcon(this);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(
                dp(110), dp(110), Gravity.END | Gravity.BOTTOM);
        iconLp.rightMargin = dp(-27);
        iconLp.bottomMargin = dp(-31);
        heroCard.addView(heroIcon, iconLp);

        LinearLayout heroText = new LinearLayout(this);
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroText.setGravity(Gravity.CENTER_VERTICAL);
        heroText.setPadding(dp(16), dp(14), dp(120), dp(14));
        heroTitle = new TextView(this);
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        heroTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        heroSub = new TextView(this);
        heroSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        heroSub.setAlpha(0.82f);
        heroText.addView(heroTitle);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(2);
        heroText.addView(heroSub, subLp);
        heroCard.addView(heroText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.addView(heroCard, block());
        setHero(C_CARD, C_MUTED, getString(R.string.hero_checking_title),
                getString(R.string.hero_checking_sub));

        // Update notification card: hidden until a newer GitHub release is found.
        updateCard = new LinearLayout(this);
        updateCard.setOrientation(LinearLayout.VERTICAL);
        updateCard.setBackground(bg(C_AMBER_BG, 16));
        updateCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        updateCard.setClickable(true);
        updateCard.setOnClickListener(v -> showUpdateDialog());
        updateTitle = new TextView(this);
        updateTitle.setTextColor(C_AMBER);
        updateTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        updateTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        updateSub = new TextView(this);
        updateSub.setTextColor(C_TEXT);
        updateSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        updateSub.setAlpha(0.85f);
        updateCard.addView(updateTitle);
        LinearLayout.LayoutParams usLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        usLp.topMargin = dp(2);
        updateCard.addView(updateSub, usLp);
        updateCard.setVisibility(View.GONE);
        content.addView(updateCard, block());

        LinearLayout info = card(content);
        vModel = infoRow(info, getString(R.string.label_device));
        vKernel = infoRow(info, getString(R.string.label_kernel));
        vBoot = infoRow(info, getString(R.string.label_boot_id));
        vKsu = infoRow(info, getString(R.string.label_ksu));
        vMarker = infoRow(info, getString(R.string.label_marker));
        vLpe = infoRow(info, getString(R.string.label_lpe));
        vShell = infoRow(info, getString(R.string.label_shell));
        vManager = infoRow(info, getString(R.string.label_manager));

        LinearLayout settings = card(content);
        swShowLog = switchRow(settings, getString(R.string.switch_show_log),
                getString(R.string.switch_show_log_sub), prefs.getBoolean("showlog", true), (b, c) -> {
                    showLog = c;
                    prefs.edit().putBoolean("showlog", c).apply();
                });
        showLog = swShowLog.isChecked();
        swSafeMode = switchRow(settings, getString(R.string.switch_safe_mode),
                getString(R.string.switch_safe_mode_sub), prefs.getBoolean("safemode", false), (b, c) -> {
                    prefs.edit().putBoolean("safemode", c).apply();
                });
        swLoaded = switchRow(settings, getString(R.string.switch_ksu_loaded),
                getString(R.string.switch_ksu_loaded_sub), false, null);
        swSecond = switchRow(settings, getString(R.string.switch_repeat_boot),
                getString(R.string.switch_repeat_boot_sub), false, null);

        LinearLayout actions = card(content);
        rowManager = actionRow(actions, getString(R.string.action_manager), managerSummary(),
                v -> showManagerDialog());
        actionRow(actions, getString(R.string.action_more), getString(R.string.action_more_sub),
                v -> openLogDialog());
        rowProbe = actionRow(actions, getString(R.string.action_probe), getString(R.string.action_probe_sub),
                v -> confirmAndStart(true));
        rowInstall = actionRow(actions, getString(R.string.action_install), getString(R.string.action_install_sub),
                v -> installBinary(true));
        rowUpdate = actionRow(actions, getString(R.string.action_update),
                getString(R.string.action_update_sub, currentVersionName()),
                v -> {
                    if (!updateTag.isEmpty()) showUpdateDialog();
                    else requestUpdateCheck(true);
                });

        btnPrimary = new Button(this);
        btnPrimary.setText(getString(R.string.btn_run));
        btnPrimary.setAllCaps(false);
        btnPrimary.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        btnPrimary.setTextColor(Color.WHITE);
        btnPrimary.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btnPrimary.setBackground(bg(C_BLUE, 14));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        btnLp.setMargins(dp(12), dp(8), dp(12), 0);
        root.addView(btnPrimary, btnLp);
        btnPrimary.setOnClickListener(v -> {
            if (busy) killProcess();
            else confirmAndStart(false);
        });

        setContentView(root);
    }

    /** 12dp gap above a card, like the LazyColumn spacing in GhostLock. */
    private LinearLayout.LayoutParams block() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        return lp;
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(bg(C_CARD, 16));
        c.setPadding(dp(16), dp(10), dp(16), dp(10));
        parent.addView(c, block());
        return c;
    }

    /** Label 18sp medium over a 14sp dim value, 20dp between items. */
    private TextView infoRow(LinearLayout card, String label) {
        int top = card.getChildCount() == 0 ? dp(6) : dp(20);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(C_TEXT);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        l.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        card.addView(l, lp);

        TextView v = new TextView(this);
        v.setText(getString(R.string.value_dash));
        v.setTextColor(C_VALUE);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = dp(2);
        vlp.bottomMargin = top == dp(6) ? dp(6) : 0;
        card.addView(v, vlp);
        return v;
    }

    private Switch switchRow(LinearLayout card, String label, String sub,
                             boolean value, CompoundButton.OnCheckedChangeListener extra) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(C_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(C_MUTED);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        texts.addView(t);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(value);
        sw.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        sw.setTrackTintList(ColorStateList.valueOf(value ? C_BLUE : C_TRACK));
        sw.setPadding(0, 0, 0, 0);
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sw.setOnCheckedChangeListener((b, c) -> {
            sw.setTrackTintList(ColorStateList.valueOf(c ? C_BLUE : C_TRACK));
            if (extra != null) extra.onCheckedChanged(b, c);
        });
        card.addView(row);
        return sw;
    }

    private View actionRow(LinearLayout card, String label, String sub, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(C_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(C_MUTED);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        texts.addView(t);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chev = new TextView(this);
        chev.setText(getString(R.string.glyph_chevron));
        chev.setTextColor(0xFF8E8E93);
        chev.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        row.addView(chev);

        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setBackgroundResource(tv.resourceId);
        }
        row.setOnClickListener(l);
        card.addView(row);
        return row;
    }

    private void setHero(int cardColor, int accent, String title, String sub) {
        ui.post(() -> {
            heroCard.setBackground(bg(cardColor, 16));
            heroCard.invalidateOutline();
            heroTitle.setText(title);
            heroSub.setText(sub);
            heroTitle.setTextColor(C_TEXT);
            heroSub.setTextColor(C_TEXT);
            // same mapping as GhostLock: CheckCircleOutline / ErrorOutline / plain circle
            heroIcon.setIcon(accent == C_GREEN ? HeroIcon.CHECK
                    : accent == C_MUTED ? HeroIcon.NONE
                    : HeroIcon.ALERT, accent);
        });
    }

    /**
     * Material-style outlined status glyph (circle + check / ! / minus), drawn
     * instead of using a text glyph: a font glyph is not centred inside its
     * bounding box, so the "bleeding corner" trick shifted it.
     */
    private static class HeroIcon extends View {
        static final int NONE = 0;
        static final int CHECK = 1;
        static final int ALERT = 2;

        private int kind = NONE;
        private int tint = Color.WHITE;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        HeroIcon(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setIcon(int kind, int tint) {
            this.kind = kind;
            this.tint = tint;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float stroke = 8f * (Math.min(w, h) / 110f);
            float r = Math.min(w, h) / 2f - stroke / 2f;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setColor(tint);
            canvas.drawCircle(w / 2f, h / 2f, r, paint);

            if (kind == CHECK) {
                path.reset();
                path.moveTo(w * 0.31f, h * 0.52f);
                path.lineTo(w * 0.45f, h * 0.66f);
                path.lineTo(w * 0.70f, h * 0.38f);
                canvas.drawPath(path, paint);
            } else if (kind == ALERT) {
                canvas.drawLine(w * 0.5f, h * 0.29f, w * 0.5f, h * 0.57f, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(w * 0.5f, h * 0.71f, 4.5f * stroke / 8f, paint);
            }
        }
    }

    private void toast(String s) {
        ui.post(() -> Toast.makeText(this, s, Toast.LENGTH_SHORT).show());
    }

    // --------------------------------------------------------------- log ----

    /** Coalesced redraw: one setText per burst of lines, not one per line. */
    private final Runnable flushLog = () -> {
        String cur;
        synchronized (logBuf) {
            cur = logBuf.toString();
        }
        if (cur.length() > 120_000) cur = cur.substring(cur.length() - 120_000);
        if (logText != null) logText.setText(cur);
        if (logScroll != null) {
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        }
    };

    private void appendLog(final String line) {
        Log.i(TAG, line);
        synchronized (logBuf) {
            if (logBuf.length() > 400_000) logBuf.delete(0, 200_000);
            logBuf.append(line).append('\n');
        }
        if (!showLog) return;
        if (!logDirty.compareAndSet(false, true)) return;
        ui.post(() -> {
            logDirty.set(false);
            flushLog.run();
        });
    }

    private void clearLog() {
        synchronized (logBuf) {
            logBuf.setLength(0);
        }
        if (logText != null) logText.setText("");
    }

    private String logText() {
        synchronized (logBuf) {
            return logBuf.toString();
        }
    }

    private void openLogDialog() {
        if (logDialog != null && logDialog.isShowing()) {
            logDialog.dismiss();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(20), dp(12), dp(20), dp(20));

        // GhostLock's OverlayBottomSheet: title on the left, icon actions on the right
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(this);
        t.setText(getString(R.string.log_title));
        t.setTextColor(C_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        head.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(iconButton(getString(R.string.glyph_copy), v -> copyLog()));
        head.addView(iconButton(getString(R.string.glyph_close), v -> {
            if (logDialog != null) logDialog.dismiss();
        }));
        box.addView(head);

        TextView sub = new TextView(this);
        sub.setText(LOGDIR);
        sub.setTextColor(C_MUTED);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setPadding(0, dp(2), 0, dp(12));
        box.addView(sub);

        logText = new TextView(this);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        logText.setLineSpacing(dp(4), 1f);
        logText.setTextColor(0xFFD1D5DB);
        logText.setTextIsSelectable(true);
        logText.setFocusable(false);
        logText.setFocusableInTouchMode(false);
        logText.setText(logText());
        logScroll = new ScrollView(this);
        logScroll.setBackground(bg(0xFF0B1220, 8));
        logScroll.setPadding(dp(12), dp(12), dp(12), dp(12));
        logScroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        logScroll.addView(logText);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(360));
        box.addView(logScroll, logLp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, 0);
        row.addView(smallButton(getString(R.string.btn_copy), v -> copyLog()),
                smallLp(0));
        row.addView(smallButton(getString(R.string.btn_share), v -> shareLog()),
                smallLp(1));
        row.addView(smallButton(getString(R.string.btn_clear), v -> clearLog()),
                smallLp(2));
        box.addView(row);

        Button close = new Button(this);
        close.setText(getString(R.string.btn_close));
        close.setAllCaps(false);
        close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        close.setTextColor(Color.WHITE);
        close.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        close.setBackground(bg(C_BLUE, 14));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        clp.topMargin = dp(12);
        box.addView(close, clp);
        close.setOnClickListener(v -> logDialog.dismiss());

        logDialog = new Dialog(this);
        logDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        logDialog.setContentView(box);
        logDialog.setCanceledOnTouchOutside(true);
        logDialog.setOnDismissListener(d -> {
            logDialog = null;
            logText = null;
            logScroll = null;
        });
        logDialog.show();
        styleDialog(logDialog, Gravity.BOTTOM);
    }

    private void styleDialog(Dialog d, int gravity) {
        Window w = d.getWindow();
        if (w == null) return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams p = w.getAttributes();
        p.dimAmount = 0.6f;
        p.gravity = gravity;
        if (gravity == Gravity.BOTTOM) p.y = dp(20);
        w.setAttributes(p);
        int width = getResources().getDisplayMetrics().widthPixels - dp(24);
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private Button smallButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(C_TEXT);
        b.setBackground(bg(0xFF333333, 14));
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams smallLp(int index) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        if (index > 0) lp.leftMargin = dp(8);
        return lp;
    }

    private Button iconButton(String glyph, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(glyph);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        b.setTextColor(C_TEXT);
        b.setBackground(null);
        b.setMinimumWidth(dp(44));
        b.setMinimumHeight(dp(44));
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        return b;
    }

    private void copyLog() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("lpe log", logText()));
        toast(getString(R.string.toast_log_copied));
    }

    private void shareLog() {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, logText());
        startActivity(Intent.createChooser(i, getString(R.string.share_log_chooser)));
    }

    // ----------------------------------------------------------- shizuku ----

    private boolean shizukuReady() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    private boolean hasPermission() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void requestPermission() {
        try {
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                toast(getString(R.string.toast_perm_rationale));
            }
            Shizuku.requestPermission(REQ_PERM);
        } catch (Throwable t) {
            toast(getString(R.string.toast_perm_request_failed, String.valueOf(t)));
        }
    }

    // -------------------------------------------------------------- shell ---

    private Process shell(String cmd) throws Exception {
        // cwd must exist even before the binary is installed
        return Shizuku.newProcess(new String[]{"sh", "-c", cmd}, ENV, "/data/local/tmp");
    }

    private static void closeQuietly(OutputStream out) {
        try {
            out.close();
        } catch (Throwable ignored) {
        }
    }

    private static Thread drain(final InputStream in, final ByteArrayOutputStream sink) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[8192];
            int n;
            try {
                while ((n = in.read(buf)) > 0) {
                    synchronized (sink) {
                        sink.write(buf, 0, n);
                    }
                }
            } catch (IOException ignored) {
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    private String exec(String cmd, int timeoutSec) throws Exception {
        Process p = shell(cmd);
        closeQuietly(p.getOutputStream());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Thread t1 = drain(p.getInputStream(), out);
        Thread t2 = drain(p.getErrorStream(), out);
        if (!awaitExit(p, timeoutSec)) {
            p.destroy();
            throw new IOException("timeout: " + cmd);
        }
        t1.join(2000);
        t2.join(2000);
        synchronized (out) {
            return out.toString("UTF-8");
        }
    }

    /**
     * Process.waitFor(timeout, unit) is inherited and polls exitValue(), which throws
     * for a still-running ShizukuRemoteProcess; the SDK ships its own waitForTimeout()
     * that asks the Shizuku server instead.
     */
    private static boolean awaitExit(Process p, long timeoutSec) throws InterruptedException {
        if (p instanceof ShizukuRemoteProcess) {
            return ((ShizukuRemoteProcess) p).waitForTimeout(timeoutSec, TimeUnit.SECONDS);
        }
        return p.waitFor(timeoutSec, TimeUnit.SECONDS);
    }

    private static int exitCode(Process p) {
        try {
            return p.exitValue();
        } catch (Throwable t) {
            return -1;
        }
    }

    private static boolean alive(Process p) {
        if (p instanceof ShizukuRemoteProcess) {
            try {
                return ((ShizukuRemoteProcess) p).alive();
            } catch (Throwable t) {
                return false;
            }
        }
        try {
            p.exitValue();
            return false;
        } catch (Throwable t) {
            return true;
        }
    }

    private Map<String, String> preflight() throws Exception {
        StringBuilder pkgs = new StringBuilder();
        for (ManagerInfo mg : MANAGERS) {
            if (pkgs.length() > 0) pkgs.append(' ');
            pkgs.append(mg.pkg);
        }
        String script =
                "bi=$(cat /proc/sys/kernel/random/boot_id 2>/dev/null)\n" +
                "echo \"boot=$bi\"\n" +
                "if grep -q '^kernelsu ' /proc/modules 2>/dev/null; then echo ksu=1; else echo ksu=0; fi\n" +
                "echo \"marker=$(cat " + MARKER + " 2>/dev/null)\"\n" +
                "echo \"sha=$(sha256sum " + BIN + " 2>/dev/null | cut -d' ' -f1)\"\n" +
                "echo \"size=$(stat -c %s " + BIN + " 2>/dev/null)\"\n" +
                "echo \"user=$(id -u 2>/dev/null)\"\n" +
                "echo \"ctx=$(id -Z 2>/dev/null)\"\n" +
                "echo \"model=$(getprop ro.product.model 2>/dev/null)\"\n" +
                "echo \"kernel=$(uname -r 2>/dev/null)\"\n" +
                "for p in " + pkgs + "; do\n" +
                "  if pm list packages \"$p\" 2>/dev/null | grep -qx \"package:$p\"; then echo \"mgr:$p\"; fi\n" +
                "done\n";
        String raw = exec(script, 20);
        Map<String, String> m = new HashMap<>();
        Set<String> mgrs = new HashSet<>();
        for (String line : raw.split("\n")) {
            if (line.startsWith("mgr:")) {
                mgrs.add(line.substring(4).trim());
                continue;
            }
            int eq = line.indexOf('=');
            if (eq > 0) m.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
        }
        stManagers = mgrs;
        return m;
    }

    private void refreshStatus() {
        refreshStatus(true);
    }

    /**
     * @param updateHero false for the post-run refresh: it only updates the
     *                   info values, so the "Root obtained" verdict stays visible.
     */
    private void refreshStatus(final boolean updateHero) {
        if (refreshing) return;
        refreshing = true;
        new Thread(() -> {
            try {
                stShizuku = shizukuReady();
                if (!stShizuku) {
                    stPerm = false;
                    if (updateHero) setHero(C_RED_BG, C_RED,
                            getString(R.string.hero_shizuku_off_title),
                            getString(R.string.hero_shizuku_off_sub));
                    ui.post(this::renderValues);
                    return;
                }
                stPerm = hasPermission();
                try {
                    stApi = Shizuku.getVersion();
                } catch (Throwable ignored) {
                }
                if (!stPerm) {
                    if (updateHero) setHero(C_AMBER_BG, C_AMBER,
                            getString(R.string.hero_need_perm_title),
                            getString(R.string.hero_need_perm_sub));
                    ui.post(this::renderValues);
                    ui.post(() -> {
                        if (!askedPerm) {
                            askedPerm = true;
                            requestPermission();
                        }
                    });
                    return;
                }
                Map<String, String> st = preflight();
                stBoot = nz(st.get("boot"));
                stKsu = nz(st.get("ksu"));
                stMarker = nz(st.get("marker"));
                stSha = nz(st.get("sha"));
                stSize = nz(st.get("size"));
                stModel = nz(st.get("model"));
                stKernel = nz(st.get("kernel"));
                logProfileOnce(stKernel);
                stUid = nz(st.get("user"));
                stCtx = nz(st.get("ctx"));
                Profile prof = findProfile(stKernel);

                if (prof == null) {
                    if (updateHero) setHero(C_RED_BG, C_RED,
                            getString(R.string.hero_unsupported_kernel_title),
                            getString(R.string.hero_unsupported_kernel_sub,
                                    stKernel.isEmpty() ? "?" : stKernel));
                } else if ("1".equals(stKsu)) {
                    if (updateHero) setHero(C_AMBER_BG, C_AMBER,
                            getString(R.string.hero_ksu_loaded_title),
                            getString(R.string.hero_ksu_loaded_sub));
                } else if (!prof.sha.equalsIgnoreCase(stSha)) {
                    if (updateHero) setHero(C_AMBER_BG, C_AMBER,
                            getString(R.string.hero_need_bin_title),
                            getString(R.string.hero_need_bin_sub));
                } else {
                    if (updateHero) setHero(C_GREEN_BG, C_GREEN,
                            getString(R.string.hero_ready_title),
                            getString(R.string.hero_ready_sub, stUid, stApi));
                }
                ui.post(this::renderValues);
            } catch (Throwable t) {
                if (updateHero) setHero(C_RED_BG, C_RED,
                        getString(R.string.hero_check_error_title), String.valueOf(t.getMessage()));
            } finally {
                refreshing = false;
            }
        }, "status").start();
    }

    private void renderValues() {
        if (!stShizuku || !stPerm) {
            String dash = getString(R.string.value_dash);
            vModel.setText(dash);
            vKernel.setText(dash);
            vBoot.setText(dash);
            vKsu.setText(dash);
            vMarker.setText(dash);
            vLpe.setText(dash);
            vShell.setText(dash);
            vManager.setText(dash);
            if (rowManager != null) setRowSub(rowManager, managerSummary());
            return;
        }
        String dash = getString(R.string.value_dash);
        vModel.setText(stModel.isEmpty() ? dash : stModel);
        vKernel.setText(stKernel.isEmpty() ? dash : stKernel);
        vBoot.setText(stBoot.isEmpty() ? dash : stBoot);
        vKsu.setText("1".equals(stKsu) ? getString(R.string.value_loaded)
                : getString(R.string.value_not_loaded));
        if (stMarker.isEmpty()) vMarker.setText(getString(R.string.value_none));
        else if (stMarker.equals(stBoot)) vMarker.setText(
                getString(R.string.value_marker_current, stMarker));
        else vMarker.setText(stMarker);
        Profile prof = currentProfile();
        if (prof == null) {
            vLpe.setText(getString(R.string.value_lpe_unsupported));
        } else if (stSha.isEmpty()) {
            vLpe.setText(getString(R.string.value_none));
        } else {
            boolean ok = prof.sha.equalsIgnoreCase(stSha);
            vLpe.setText(getString(ok ? R.string.value_lpe_ok : R.string.value_lpe_mismatch,
                    stSize, stSha.substring(0, 12), prof.tag));
        }
        if (stUid.isEmpty()) vShell.setText(getString(R.string.value_dash));
        else vShell.setText(getString(R.string.value_shell, stUid,
                stCtx.isEmpty() ? "?" : stCtx));
        String mgr = resolvedManager();
        vManager.setText(getString(managerInstalled(mgr)
                ? R.string.manager_selected_installed
                : R.string.manager_selected_missing, mgr));
        if (rowManager != null) setRowSub(rowManager, managerSummary());
    }

    // ------------------------------------------------------ updates ---

    private String currentVersionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null || v.isEmpty() ? "?" : v;
        } catch (Throwable t) {
            return "?";
        }
    }

    private static int[] versionParts(String s) {
        int[] out = new int[4];
        if (s == null) return out;
        int idx = s.startsWith("v") || s.startsWith("V") ? 1 : 0;
        int val = 0, part = 0;
        boolean in = false;
        for (; idx < s.length() && part < out.length; idx++) {
            char c = s.charAt(idx);
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
                in = true;
            } else if (in) {
                out[part++] = val;
                val = 0;
                in = false;
            }
        }
        if (in && part < out.length) out[part] = val;
        return out;
    }

    private static boolean isNewerVersion(String remote, String current) {
        int[] r = versionParts(remote);
        int[] c = versionParts(current);
        for (int i = 0; i < r.length; i++) {
            if (r[i] != c[i]) return r[i] > c[i];
        }
        return false;
    }

    private void showUpdateBanner(String tag, String url) {
        updateTag = tag == null ? "" : tag.trim();
        updateUrl = url == null || url.isEmpty() ? UPDATE_URL : url;
        if (updateTag.isEmpty()) return;
        if (updateCard != null) {
            updateTitle.setText(getString(R.string.update_title, updateTag));
            updateSub.setText(getString(R.string.update_sub));
            updateCard.setVisibility(View.VISIBLE);
        }
        refreshUpdateRowSub();
    }

    private void hideUpdateBanner() {
        updateTag = "";
        updateUrl = UPDATE_URL;
        if (updateCard != null) updateCard.setVisibility(View.GONE);
        refreshUpdateRowSub();
    }

    private void refreshUpdateRowSub() {
        if (rowUpdate == null) return;
        if (!updateTag.isEmpty()) {
            setRowSub(rowUpdate, getString(R.string.action_update_available_sub, updateTag));
        } else {
            setRowSub(rowUpdate, getString(R.string.action_update_sub, currentVersionName()));
        }
    }

    private void requestUpdateCheck(final boolean manual) {
        if (updateChecking) return;
        updateChecking = true;
        if (manual) ui.post(() -> {
            if (rowUpdate != null) setRowSub(rowUpdate, getString(R.string.update_checking));
        });
        new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                URL u = new URL(UPDATE_API);
                conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "RootMeIqooZ10/" + currentVersionName());
                int code = conn.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK)
                    throw new IOException("HTTP " + code);
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                try (InputStream in = conn.getInputStream()) {
                    byte[] b = new byte[4096];
                    int n;
                    while ((n = in.read(b)) > 0) buf.write(b, 0, n);
                }
                JSONObject o = new JSONObject(buf.toString("UTF-8"));
                final String tag = o.optString("tag_name", "").trim();
                final String url = o.optString("html_url", UPDATE_URL).trim();
                if (tag.isEmpty()) throw new IOException("empty tag_name");
                if (isNewerVersion(tag, currentVersionName())) {
                    final String finalUrl = url.isEmpty() ? UPDATE_URL : url;
                    prefs.edit().putString("update_tag", tag)
                            .putString("update_url", finalUrl).apply();
                    ui.post(() -> {
                        showUpdateBanner(tag, finalUrl);
                        if (!tag.equals(prefs.getString("update_notified", ""))) {
                            prefs.edit().putString("update_notified", tag).apply();
                            showUpdateDialog();
                        }
                    });
                } else {
                    prefs.edit().remove("update_tag").remove("update_url").apply();
                    ui.post(() -> {
                        hideUpdateBanner();
                        if (manual) toast(getString(R.string.update_latest, currentVersionName()));
                    });
                }
            } catch (Throwable t) {
                if (manual) ui.post(() -> toast(getString(R.string.update_check_failed,
                        String.valueOf(t.getMessage()))));
            } finally {
                updateChecking = false;
                if (conn != null) conn.disconnect();
                ui.post(this::refreshUpdateRowSub);
            }
        }, "update-check").start();
    }

    private void showUpdateDialog() {
        if (updateTag.isEmpty()) return;
        if (updateDialog != null && updateDialog.isShowing()) return;
        final String url = updateUrl;
        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(24), dp(22), dp(24), dp(16));

        TextView t = new TextView(this);
        t.setText(getString(R.string.update_dialog_title));
        t.setTextColor(C_AMBER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView body = new TextView(this);
        body.setText(getString(R.string.update_dialog_body, updateTag, currentVersionName()));
        body.setTextColor(C_VALUE);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        body.setLineSpacing(dp(3), 1f);
        body.setPadding(0, dp(12), 0, dp(20));
        box.addView(body);

        Button open = new Button(this);
        open.setText(getString(R.string.update_btn_open));
        open.setAllCaps(false);
        open.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        open.setTextColor(Color.WHITE);
        open.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        open.setBackground(bg(C_BLUE, 14));
        box.addView(open, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        open.setOnClickListener(v -> {
            d.dismiss();
            openUpdatePage(url);
        });

        TextView later = new TextView(this);
        later.setText(getString(R.string.update_btn_later));
        later.setTextColor(C_MUTED);
        later.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        later.setGravity(Gravity.CENTER);
        later.setPadding(0, dp(14), 0, dp(6));
        box.addView(later);
        later.setOnClickListener(v -> d.dismiss());

        updateDialog = d;
        d.setOnDismissListener(x -> updateDialog = null);
        d.setContentView(box);
        d.show();
        styleDialog(d, Gravity.CENTER);
    }

    private void openUpdatePage(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse(url == null || url.isEmpty() ? UPDATE_URL : url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            toast(getString(R.string.update_open_failed, String.valueOf(t.getMessage())));
        }
    }

    // --------------------------------------------------- root manager ---

    private String selectedManager() {
        return prefs.getString("manager", "");
    }

    private String autoManager() {
        for (ManagerInfo m : MANAGERS) {
            if (managerInstalled(m.pkg)) return m.pkg;
        }
        return "";
    }

    private String resolvedManager() {
        String sel = selectedManager();
        if (!sel.isEmpty()) return sel;
        String auto = autoManager();
        return auto.isEmpty() ? "me.weishu.kernelsu" : auto;
    }

    private static String managerLabel(String pkg) {
        for (ManagerInfo m : MANAGERS) {
            if (m.pkg.equals(pkg)) return m.label;
        }
        return pkg;
    }

    private String managerSummary() {
        String sel = selectedManager();
        if (sel.isEmpty()) {
            String auto = autoManager();
            if (auto.isEmpty()) return getString(R.string.manager_auto_none);
            return getString(R.string.manager_auto_detected, managerLabel(auto));
        }
        return getString(managerInstalled(sel)
                ? R.string.manager_selected_installed
                : R.string.manager_selected_missing, managerLabel(sel));
    }

    private void setRowSub(View row, String sub) {
        try {
            LinearLayout texts = (LinearLayout) ((LinearLayout) row).getChildAt(0);
            ((TextView) texts.getChildAt(1)).setText(sub);
        } catch (Throwable ignored) {
        }
    }

    private static String shellQuote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private void syncManagerFile(String pkg) throws Exception {
        if (pkg == null || pkg.isEmpty()) {
            exec("rm -f " + PKG_FILE, 15);
            return;
        }
        // Shizuku runs as the shell user.  If an earlier run left
        // su_manager_pkg owned by root (0644), a plain redirect fails with
        // EACCES and the exploit silently keeps reading the old manager.
        // Replace the file instead of truncating it in place, then verify.
        String got = exec("printf '%s\\n' " + shellQuote(pkg) + " > " + PKG_FILE + ".tmp"
                + " && rm -f " + PKG_FILE
                + " && mv -f " + PKG_FILE + ".tmp " + PKG_FILE
                + " && cat " + PKG_FILE, 15).trim();
        if (!pkg.equals(got)) {
            throw new IOException("cannot write " + PKG_FILE + ": " + got);
        }
    }

    private void writeManagerFileAsync(final String pkg) {
        new Thread(() -> {
            try {
                syncManagerFile(pkg);
            } catch (Throwable t) {
                appendLog("manager pkg sync failed: " + t.getMessage());
            }
        }, "mgr-file").start();
    }

    private void saveManager(String pkg) {
        prefs.edit().putString("manager", pkg).apply();
        if (vManager != null) {
            String p = resolvedManager();
            vManager.setText(getString(managerInstalled(p)
                    ? R.string.manager_selected_installed
                    : R.string.manager_selected_missing, p));
        }
        if (rowManager != null) setRowSub(rowManager, managerSummary());
        writeManagerFileAsync(resolvedManager());
    }

    private void showManagerDialog() {
        final String current = selectedManager();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(20), dp(22), dp(20), dp(10));

        TextView title = new TextView(this);
        title.setText(getString(R.string.manager_dialog_title));
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView sub = new TextView(this);
        sub.setText(getString(R.string.manager_dialog_sub));
        sub.setTextColor(C_MUTED);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, dp(6), 0, dp(10));
        box.addView(sub);

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        ScrollView sv = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        sv.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addManagerOption(list, d, getString(R.string.manager_auto),
                getString(R.string.manager_auto_sub), "", current.isEmpty());
        for (ManagerInfo m : MANAGERS) {
            boolean inst = managerInstalled(m.pkg);
            String s = getString(inst ? R.string.manager_selected_installed
                    : R.string.manager_selected_missing, m.pkg);
            addManagerOption(list, d, m.label, s, m.pkg, m.pkg.equals(current));
        }
        addManagerOption(list, d, getString(R.string.manager_custom),
                getString(R.string.manager_custom_sub), "__custom__", false);
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancel = new TextView(this);
        cancel.setText(getString(R.string.btn_cancel));
        cancel.setTextColor(C_MUTED);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(14), 0, dp(6));
        box.addView(cancel);
        cancel.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        d.show();
        styleDialog(d, Gravity.CENTER);
    }

    private void addManagerOption(final LinearLayout list, final Dialog d, final String name,
                                  final String sub, final String pkg, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(54));
        row.setPadding(0, dp(6), 0, dp(6));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(name);
        t.setTextColor(C_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(C_MUTED);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        texts.addView(t);
        texts.addView(s);
        row.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (selected) {
            TextView check = new TextView(this);
            check.setText(getString(R.string.glyph_check));
            check.setTextColor(C_BLUE);
            check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            check.setPadding(dp(8), 0, dp(4), 0);
            row.addView(check);
        }
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setBackgroundResource(tv.resourceId);
        }
        row.setClickable(true);
        row.setOnClickListener(v -> {
            d.dismiss();
            if ("__custom__".equals(pkg)) {
                showCustomManagerDialog();
                return;
            }
            ManagerInfo mgr = managerByPkg(pkg);
            if (mgr != null && !managerInstalled(pkg)) {
                // Listed manager is not installed: offer to install its APK
                // instead of silently selecting something that cannot provide ksud.
                showManagerInstallDialog(mgr);
                return;
            }
            saveManager(pkg);
        });
        list.addView(row);
    }

    private void showCustomManagerDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(22), dp(20), dp(22), dp(14));

        TextView title = new TextView(this);
        title.setText(getString(R.string.manager_custom_title));
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        final EditText input = new EditText(this);
        input.setText(selectedManager());
        input.setHint(getString(R.string.manager_custom_hint));
        input.setHintTextColor(C_MUTED);
        input.setTextColor(C_TEXT);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(bg(0xFF151515, 12));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(14);
        box.addView(input, ilp);

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = new Button(this);
        cancel.setText(getString(R.string.btn_cancel));
        cancel.setAllCaps(false);
        cancel.setTextColor(C_MUTED);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setBackground(bg(0xFF333333, 14));
        Button ok = new Button(this);
        ok.setText(getString(R.string.btn_save));
        ok.setAllCaps(false);
        ok.setTextColor(Color.WHITE);
        ok.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        ok.setBackground(bg(C_BLUE, 14));
        btns.addView(cancel, new LinearLayout.LayoutParams(0, dp(44), 1f));
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        olp.leftMargin = dp(10);
        btns.addView(ok, olp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(16);
        box.addView(btns, blp);

        cancel.setOnClickListener(v -> d.dismiss());
        ok.setOnClickListener(v -> {
            String pkg = input.getText().toString().trim();
            if (!pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")) {
                toast(getString(R.string.manager_custom_invalid));
                return;
            }
            d.dismiss();
            saveManager(pkg);
        });
        d.setContentView(box);
        d.show();
        styleDialog(d, Gravity.CENTER);
    }

    // ------------------------------------------------- manager install ---

    private void showManagerInstallDialog(final ManagerInfo mgr) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(24), dp(22), dp(24), dp(12));

        TextView title = new TextView(this);
        title.setText(getString(R.string.manager_install_title));
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        final boolean autoDownload = !mgr.repo.isEmpty();
        TextView body = new TextView(this);
        body.setText(getString(autoDownload ? R.string.manager_install_body
                : R.string.manager_install_body_page, mgr.label, mgr.pkg));
        body.setTextColor(C_VALUE);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        body.setLineSpacing(dp(3), 1f);
        body.setPadding(0, dp(12), 0, dp(20));
        box.addView(body);

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        Button install = new Button(this);
        install.setText(getString(autoDownload ? R.string.manager_install_btn_install
                : R.string.manager_install_btn_open_page));
        install.setAllCaps(false);
        install.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        install.setTextColor(Color.WHITE);
        install.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        install.setBackground(bg(C_BLUE, 14));
        box.addView(install, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView select = new TextView(this);
        select.setText(getString(R.string.manager_install_btn_select));
        select.setTextColor(C_TEXT);
        select.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        select.setGravity(Gravity.CENTER);
        select.setPadding(0, dp(14), 0, dp(4));
        box.addView(select);

        TextView cancel = new TextView(this);
        cancel.setText(getString(R.string.btn_cancel));
        cancel.setTextColor(C_MUTED);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(10), 0, dp(6));
        box.addView(cancel);

        install.setOnClickListener(v -> {
            d.dismiss();
            saveManager(mgr.pkg);
            startManagerInstall(mgr);
        });
        select.setOnClickListener(v -> {
            d.dismiss();
            saveManager(mgr.pkg);
        });
        cancel.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        d.show();
        styleDialog(d, Gravity.CENTER);
    }

    private boolean canInstallPackages() {
        try {
            return getPackageManager().canRequestPackageInstalls();
        } catch (Throwable t) {
            return true;
        }
    }

    private void continuePendingManagerInstall() {
        String pending = pendingManagerInstall;
        if (pending == null || pending.isEmpty() || managerInstalling) return;
        ManagerInfo mgr = managerByPkg(pending);
        pendingManagerInstall = "";
        if (mgr != null && canInstallPackages()) startManagerInstall(mgr);
    }

    private void openUnknownSourcesSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())));
            } catch (Throwable t2) {
                toast(getString(R.string.manager_install_failed, String.valueOf(t2.getMessage())));
            }
        }
    }

    private void startManagerInstall(final ManagerInfo mgr) {
        if (mgr == null) return;
        if (managerInstalling) {
            toast(getString(R.string.manager_install_busy));
            return;
        }
        if (mgr.repo.isEmpty()) {
            appendLog(getString(R.string.manager_install_no_source));
            toast(getString(R.string.manager_install_no_source));
            openUpdatePage(mgr.page);
            return;
        }
        if (!canInstallPackages()) {
            pendingManagerInstall = mgr.pkg;
            toast(getString(R.string.manager_install_unknown_sources));
            openUnknownSourcesSettings();
            return;
        }
        managerInstalling = true;
        managerInstallCancelled = false;
        appendLog(getString(R.string.manager_install_log_start, mgr.label, mgr.pkg));
        showInstallProgress();
        installStatus.setText(getString(R.string.manager_install_lookup));
        new Thread(() -> {
            try {
                ReleaseAsset rel = resolveManagerRelease(mgr);
                if (rel == null) {
                    appendLog(getString(R.string.manager_install_no_asset));
                    ui.post(() -> {
                        toast(getString(R.string.manager_install_no_asset));
                        if (installDialog != null) installDialog.dismiss();
                        openUpdatePage(mgr.page);
                    });
                    return;
                }
                appendLog(getString(R.string.manager_install_log_release, rel.tag, rel.asset));
                if (managerInstallCancelled)
                    throw new IOException(getString(R.string.manager_install_cancelled));
                File apk = downloadManagerApk(mgr, rel);
                if (managerInstallCancelled)
                    throw new IOException(getString(R.string.manager_install_cancelled));
                setInstallStatus(getString(R.string.manager_install_verifying));
                verifyManagerApk(mgr, apk);
                if (managerInstallCancelled)
                    throw new IOException(getString(R.string.manager_install_cancelled));
                setInstallStatus(getString(R.string.manager_install_opening));
                final Uri uri = ApkFileProvider.uriFor(apk);
                appendLog(getString(R.string.manager_install_log_done, apk.length(), apk.getName()));
                ui.post(() -> {
                    if (installDialog != null) installDialog.dismiss();
                    launchManagerInstaller(mgr, uri);
                });
            } catch (Throwable t) {
                if (managerInstallCancelled) {
                    appendLog(getString(R.string.manager_install_log_cancel));
                } else {
                    String msg = t.getMessage() == null || t.getMessage().isEmpty()
                            ? t.toString() : t.getMessage();
                    appendLog(getString(R.string.manager_install_log_error, msg));
                    ui.post(() -> toast(getString(R.string.manager_install_failed, msg)));
                }
            } finally {
                final boolean cancelled = managerInstallCancelled;
                ui.post(() -> {
                    managerInstalling = false;
                    if (installDialog != null) installDialog.dismiss();
                    installStatus = null;
                    if (cancelled) toast(getString(R.string.manager_install_cancelled));
                });
            }
        }, "mgr-install").start();
    }

    private void showInstallProgress() {
        if (installDialog != null && installDialog.isShowing()) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(24), dp(22), dp(24), dp(16));

        TextView title = new TextView(this);
        title.setText(getString(R.string.manager_install_progress_title));
        title.setTextColor(C_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView status = new TextView(this);
        status.setText(getString(R.string.manager_install_lookup));
        status.setTextColor(C_VALUE);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        status.setGravity(Gravity.CENTER);
        status.setLineSpacing(dp(3), 1f);
        status.setPadding(0, dp(12), 0, dp(18));
        box.addView(status);

        Button cancel = new Button(this);
        cancel.setText(getString(R.string.btn_cancel));
        cancel.setAllCaps(false);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setTextColor(C_TEXT);
        cancel.setBackground(bg(0xFF333333, 14));
        box.addView(cancel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        final Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCancelable(true);
        d.setOnCancelListener(x -> managerInstallCancelled = true);
        d.setOnDismissListener(x -> {
            if (installDialog == d) {
                installDialog = null;
                installStatus = null;
            }
        });
        cancel.setOnClickListener(v -> {
            managerInstallCancelled = true;
            d.dismiss();
        });
        installDialog = d;
        installStatus = status;
        d.setContentView(box);
        d.show();
        styleDialog(d, Gravity.CENTER);
    }

    private void setInstallStatus(final String text) {
        ui.post(() -> {
            if (installStatus != null) installStatus.setText(text);
        });
    }

    private static final class ReleaseAsset {
        final String tag;
        final String asset;
        final String url;

        ReleaseAsset(String tag, String asset, String url) {
            this.tag = tag;
            this.asset = asset;
            this.url = url;
        }
    }

    /**
     * Finds the newest official APK for a manager.  The GitHub API is tried
     * first (it tells stable and prerelease builds apart), but unauthenticated
     * API calls are limited to 60 per hour per IP, so when the API is rate
     * limited (HTTP 403/429) or fails we parse the public releases pages.
     */
    private ReleaseAsset resolveManagerRelease(ManagerInfo mgr) throws Exception {
        try {
            ReleaseAsset rel = resolveManagerReleaseApi(mgr);
            if (rel != null) return rel;
        } catch (Throwable ignored) {
            // rate limit, timeout or API change -> public pages
        }
        return resolveManagerReleaseHtml(mgr);
    }

    private ReleaseAsset resolveManagerReleaseApi(ManagerInfo mgr) throws Exception {
        // per_page=3 keeps the response small: some projects (KernelSU) attach
        // very long changelogs to every release.
        String api = "https://api.github.com/repos/" + mgr.repo + "/releases?per_page=3";
        HttpURLConnection conn = openGet(api, "application/vnd.github+json", 15000, 30000);
        try {
            String text = readText(conn, 4 * 1024 * 1024);
            JSONArray arr = new JSONArray(text);
            // stable releases first, prereleases only as a fallback
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null || o.optBoolean("draft", false)) continue;
                    boolean pre = o.optBoolean("prerelease", false);
                    if (pre != (pass == 1)) continue;
                    String tag = o.optString("tag_name", "");
                    if (!mgr.tagPrefix.isEmpty() && !tag.startsWith(mgr.tagPrefix)) continue;
                    JSONArray assets = o.optJSONArray("assets");
                    if (assets == null) continue;
                    List<String> names = new ArrayList<String>();
                    Map<String, String> urls = new HashMap<String, String>();
                    for (int j = 0; j < assets.length(); j++) {
                        JSONObject a = assets.optJSONObject(j);
                        if (a == null) continue;
                        String name = a.optString("name", "");
                        String url = a.optString("browser_download_url", "");
                        if (name.isEmpty() || url.isEmpty()) continue;
                        names.add(name);
                        urls.put(name, url);
                    }
                    String picked = pickManagerAsset(names, mgr);
                    if (picked == null) continue;
                    String url = urls.get(picked);
                    if (url != null && !url.isEmpty()) return new ReleaseAsset(tag, picked, url);
                }
            }
            return null;
        } finally {
            conn.disconnect();
        }
    }

    private static final Pattern TAG_RE =
            Pattern.compile("/releases/tag/([^\"?#\\s<>]+)");
    private static final Pattern ASSET_RE =
            Pattern.compile("/releases/download/[^/\"?#]+/([^\"?#]+)");

    private ReleaseAsset resolveManagerReleaseHtml(ManagerInfo mgr) throws Exception {
        String base = "https://github.com/" + mgr.repo;
        String html;
        HttpURLConnection conn = openGet(base + "/releases", "text/html", 15000, 30000);
        try {
            html = readText(conn, 4 * 1024 * 1024);
        } finally {
            conn.disconnect();
        }
        LinkedHashSet<String> tags = new LinkedHashSet<String>();
        Matcher tm = TAG_RE.matcher(html);
        while (tm.find() && tags.size() < 6) {
            String tag = URLDecoder.decode(tm.group(1), "UTF-8");
            if (!mgr.tagPrefix.isEmpty() && !tag.startsWith(mgr.tagPrefix)) continue;
            tags.add(tag);
        }
        for (String tag : tags) {
            String page;
            String url = base + "/releases/expanded_assets/"
                    + URLEncoder.encode(tag, "UTF-8").replace("+", "%20");
            HttpURLConnection c2 = openGet(url, "text/html", 15000, 30000);
            try {
                page = readText(c2, 4 * 1024 * 1024);
            } finally {
                c2.disconnect();
            }
            List<String> names = new ArrayList<String>();
            Matcher am = ASSET_RE.matcher(page);
            while (am.find()) {
                String name;
                try {
                    name = URLDecoder.decode(am.group(1), "UTF-8");
                } catch (Throwable t) {
                    name = am.group(1);
                }
                if (!names.contains(name)) names.add(name);
            }
            String picked = pickManagerAsset(names, mgr);
            if (picked == null) continue;
            String dl = base + "/releases/download/"
                    + URLEncoder.encode(tag, "UTF-8").replace("+", "%20") + "/"
                    + URLEncoder.encode(picked, "UTF-8").replace("+", "%20");
            return new ReleaseAsset(tag, picked, dl);
        }
        return null;
    }

    private static String readText(HttpURLConnection conn, int maxBytes) throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        try (InputStream in = conn.getInputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                if (buf.size() + n > maxBytes) throw new IOException("response too large");
                buf.write(b, 0, n);
            }
        }
        return buf.toString("UTF-8");
    }

    private static String pickManagerAsset(List<String> names, ManagerInfo mgr) {
        String generic = null;
        for (String name : names) {
            String low = name.toLowerCase(Locale.US);
            if (!low.endsWith(".apk")) continue;
            if (low.contains("spoofed")) continue;
            if (!mgr.assetMust.isEmpty() && !low.contains(mgr.assetMust)) continue;
            if (!mgr.assetNot.isEmpty() && low.contains(mgr.assetNot)) continue;
            boolean arm64 = low.contains("arm64");
            boolean otherAbi = low.contains("armeabi") || low.contains("x86")
                    || low.contains("riscv") || low.contains("mips");
            if (arm64) return name;
            if (!otherAbi && generic == null) generic = name;
        }
        return generic;
    }

    /** GET with manual redirect handling (GitHub release assets redirect to a CDN). */
    private HttpURLConnection openGet(String url, String accept, int connectMs, int readMs)
            throws Exception {
        String cur = url;
        for (int hop = 0; hop < 6; hop++) {
            HttpURLConnection conn = (HttpURLConnection) new URL(cur).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(connectMs);
            conn.setReadTimeout(readMs);
            conn.setRequestProperty("User-Agent", "RootMeIqooZ10/" + currentVersionName());
            if (accept != null && !accept.isEmpty()) conn.setRequestProperty("Accept", accept);
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty())
                    throw new IOException(getString(R.string.manager_install_http, code));
                cur = new URL(new URL(cur), loc).toString();
                continue;
            }
            if (code < 200 || code >= 300) {
                conn.disconnect();
                throw new IOException(getString(R.string.manager_install_http, code));
            }
            return conn;
        }
        throw new IOException(getString(R.string.manager_install_redirects));
    }

    private File downloadManagerApk(ManagerInfo mgr, ReleaseAsset rel) throws Exception {
        File dir = ApkFileProvider.dir(this);
        File[] old = dir.listFiles();
        if (old != null) {
            for (File f : old) {
                if (f.isFile()) f.delete();
            }
        }
        String safe = rel.asset.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.isEmpty() || safe.startsWith(".") || safe.contains("..")) safe = mgr.pkg + ".apk";
        if (!safe.toLowerCase(Locale.US).endsWith(".apk")) safe += ".apk";
        final File out = new File(dir, safe);
        final File part = new File(dir, safe + ".part");
        setInstallStatus(getString(R.string.manager_install_downloading, safe));
        HttpURLConnection conn = openGet(rel.url, "*/*", 20000, 60000);
        try {
            long total = conn.getContentLengthLong();
            long done = 0;
            long lastUi = 0;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(part)) {
                byte[] b = new byte[65536];
                int n;
                while ((n = in.read(b)) > 0) {
                    if (managerInstallCancelled)
                        throw new IOException(getString(R.string.manager_install_cancelled));
                    fos.write(b, 0, n);
                    done += n;
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastUi >= 250 && total > 0) {
                        lastUi = now;
                        final int pct = (int) Math.min(100, done * 100 / total);
                        setInstallStatus(getString(
                                R.string.manager_install_downloading_pct, safe, pct));
                    }
                }
            }
            if (managerInstallCancelled)
                throw new IOException(getString(R.string.manager_install_cancelled));
            if (part.length() == 0) throw new IOException(getString(R.string.manager_install_empty));
            if (!part.renameTo(out))
                throw new IOException(getString(R.string.manager_install_store));
            return out;
        } catch (Throwable t) {
            if (part.exists()) part.delete();
            if (out.exists()) out.delete();
            if (t instanceof Exception) throw (Exception) t;
            throw new IOException(String.valueOf(t));
        } finally {
            conn.disconnect();
        }
    }

    private void verifyManagerApk(ManagerInfo mgr, File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            byte[] magic = new byte[2];
            if (file.length() < 1024 || in.read(magic) < 2
                    || magic[0] != 'P' || magic[1] != 'K') {
                file.delete();
                throw new IOException(getString(R.string.manager_install_empty));
            }
        }
        android.content.pm.PackageInfo info =
                getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(), 0);
        if (info == null) {
            file.delete();
            throw new IOException(getString(R.string.manager_install_empty));
        }
        String actual = info.packageName == null ? "?" : info.packageName;
        if (!mgr.pkg.equals(actual)) {
            file.delete();
            throw new IOException(getString(R.string.manager_install_wrong_pkg, actual, mgr.pkg));
        }
    }

    private void launchManagerInstaller(ManagerInfo mgr, Uri uri) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, ApkFileProvider.MIME_APK);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            i.setClipData(ClipData.newRawUri("apk", uri));
            appendLog(getString(R.string.manager_install_log_open, mgr.pkg));
            startActivity(i);
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.toString() : t.getMessage();
            appendLog(getString(R.string.manager_install_log_error, msg));
            toast(getString(R.string.manager_install_failed, msg));
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private Profile currentProfile() {
        return findProfile(stKernel);
    }

    private String unsupportedKernelText() {
        return getString(R.string.error_unsupported_kernel,
                stKernel.isEmpty() ? "?" : stKernel);
    }

    /** Log the selected profile (or rejection) once per kernel release. */
    private void logProfileOnce(String kernel) {
        if (kernel.equals(loggedKernel)) return;
        loggedKernel = kernel;
        Profile p = findProfile(kernel);
        if (p != null) {
            appendLog(getString(R.string.log_start, p.tag, p.sha.substring(0, 16)));
        } else {
            appendLog(getString(R.string.log_profile_unsupported,
                    kernel.isEmpty() ? "?" : kernel));
        }
    }

    // ------------------------------------------------------------- binary ---

    private boolean installBinary(boolean force) {
        if (busy || stopping) {
            toast(getString(R.string.toast_busy_other));
            return false;
        }
        if (!stShizuku || !stPerm) {
            toast(getString(R.string.toast_need_shizuku));
            refreshStatus();
            return false;
        }
        final Profile prof = currentProfile();
        if (prof == null) {
            toast(unsupportedKernelText());
            refreshStatus();
            return false;
        }
        setBusy(true, getString(R.string.busy_installing));
        new Thread(() -> {
            try {
                String cur = exec("sha256sum " + BIN + " 2>/dev/null | cut -d' ' -f1", 20).trim();
                if (!force && prof.sha.equalsIgnoreCase(cur)) {
                    appendLog(getString(R.string.log_bin_present));
                    refreshStatus();
                    return;
                }
                appendLog(getString(R.string.log_install_start, prof.size));
                installBinarySync(prof);
                String got = exec("sha256sum " + BIN + " 2>/dev/null | cut -d' ' -f1", 20).trim();
                if (prof.sha.equalsIgnoreCase(got)) {
                    appendLog(getString(R.string.log_install_done));
                } else {
                    appendLog(getString(R.string.log_install_sha, got));
                }
                refreshStatus();
            } catch (Throwable t) {
                appendLog(getString(R.string.log_install_error, String.valueOf(t)));
            } finally {
                setBusy(false, null);
            }
        }, "install").start();
        return true;
    }

    private void installBinarySync(Profile prof) throws Exception {
        // Write to a temp file and rename: /data/local/tmp/lpe/lpe may be a
        // root-owned leftover from device-test, which "cat > lpe" cannot
        // overwrite as the Shizuku shell (EACCES -> EPIPE).  The directory is
        // world-writable, so mv -f atomically replaces the old inode.
        final String tmp = BIN + ".tmp";
        Process p = Shizuku.newProcess(new String[]{"sh", "-c",
                        "mkdir -p " + DIR + " " + LOGDIR + " && rm -f " + tmp +
                        " && cat > " + tmp + " && chmod 0755 " + tmp +
                        " && mv -f " + tmp + " " + BIN},
                ENV, "/data/local/tmp");
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread te = drain(p.getErrorStream(), err);
        long deadline = SystemClock.elapsedRealtime() + 60_000L;
        try (InputStream in = getAssets().open(prof.asset);
             OutputStream out = p.getOutputStream()) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (SystemClock.elapsedRealtime() > deadline) {
                    throw new IOException(getString(R.string.error_cat_stdin, 60));
                }
            }
        } catch (IOException e) {
            // cat may exit before reading stdin (e.g. cannot create the file);
            // prefer its stderr over the EPIPE from write().
            try {
                if (awaitExit(p, 5)) {
                    te.join(2000);
                    String e2 = err.toString("UTF-8").trim();
                    if (!e2.isEmpty()) throw new IOException(e2);
                } else {
                    p.destroy();
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                p.destroy();
            }
            throw e;
        }
        if (!awaitExit(p, 60)) {
            p.destroy();
            throw new IOException(getString(R.string.error_write_timeout));
        }
        te.join(2000);
        int rc = exitCode(p);
        String e = err.toString("UTF-8").trim();
        if (!e.isEmpty()) appendLog(getString(R.string.log_install_stderr, e));
        if (rc != 0) throw new IOException(getString(R.string.error_install_exit, rc));
    }

    // ---------------------------------------------------------------- run ---

    private void confirmAndStart(boolean probe) {
        if (!stShizuku) {
            toast(getString(R.string.toast_shizuku_not_running));
            refreshStatus();
            return;
        }
        if (!stPerm) {
            requestPermission();
            return;
        }
        if (busy || stopping) {
            toast(getString(R.string.toast_already_running));
            return;
        }
        final Profile prof = currentProfile();
        if (prof == null) {
            toast(unsupportedKernelText());
            refreshStatus();
            return;
        }

        String what = probe ? getString(R.string.confirm_what_probe)
                : getString(R.string.confirm_what_run);
        String text = getString(R.string.confirm_body,
                stBoot,
                "1".equals(stKsu) ? getString(R.string.value_loaded)
                        : getString(R.string.value_not_loaded),
                stMarker.isEmpty() ? getString(R.string.value_none) : stMarker,
                stSize,
                prof.tag,
                resolvedManager(),
                what);

        // GhostLock-style confirm sheet
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(bg(C_CARD, 28));
        box.setPadding(dp(24), dp(22), dp(24), dp(18));

        // GhostLock's OverlayDialog: centered bold title, dim body, blue pill
        TextView t = new TextView(this);
        t.setText(probe ? getString(R.string.confirm_title_probe)
                : getString(R.string.confirm_title_run));
        t.setTextColor(C_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView body = new TextView(this);
        body.setText(text);
        body.setTextColor(C_VALUE);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        body.setLineSpacing(dp(3), 1f);
        body.setPadding(0, dp(12), 0, dp(20));
        box.addView(body);

        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        Button go = new Button(this);
        go.setText(getString(R.string.btn_run));
        go.setAllCaps(false);
        go.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        go.setTextColor(Color.WHITE);
        go.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        go.setBackground(bg(C_BLUE, 14));
        box.addView(go, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        TextView cancel = new TextView(this);
        cancel.setText(getString(R.string.btn_cancel));
        cancel.setTextColor(C_MUTED);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, dp(14), 0, dp(6));
        box.addView(cancel);

        go.setOnClickListener(v -> {
            d.dismiss();
            startWork(probe);
        });
        cancel.setOnClickListener(v -> d.dismiss());

        d.setContentView(box);
        d.show();
        styleDialog(d, Gravity.CENTER);
    }

    private void startWork(final boolean probe) {
        if (busy || stopping) {
            toast(getString(R.string.toast_already_running));
            return;
        }
        if (currentProfile() == null) {
            toast(unsupportedKernelText());
            refreshStatus();
            return;
        }
        final boolean allowLoaded = swLoaded.isChecked();
        final boolean allowSecond = swSecond.isChecked();
        final boolean safeMode = swSafeMode != null && swSafeMode.isChecked();

        setBusy(true, null);
        setHero(C_AMBER_BG, C_AMBER, getString(R.string.hero_running_title),
                getString(R.string.hero_running_sub, probe ? "probe" : (safeMode ? "run safemode" : "run")));
        if (showLog && logDialog == null) openLogDialog();

        new Thread(() -> {
            try {
                Map<String, String> st = preflight();
                String boot = nz(st.get("boot"));
                String sha = nz(st.get("sha"));
                stBoot = boot;
                stKsu = nz(st.get("ksu"));
                stMarker = nz(st.get("marker"));
                stSha = sha;
                stSize = nz(st.get("size"));
                stModel = nz(st.get("model"));
                String kernel = nz(st.get("kernel"));
                stKernel = kernel;
                logProfileOnce(kernel);
                stUid = nz(st.get("user"));
                stCtx = nz(st.get("ctx"));
                Profile prof = findProfile(kernel);
                if (prof == null) {
                    throw new IOException(getString(R.string.error_unsupported_kernel,
                            kernel.isEmpty() ? "?" : kernel));
                }

                if (!prof.sha.equalsIgnoreCase(sha)) {
                    appendLog(getString(R.string.log_extract_assets));
                    installBinarySync(prof);
                    st = preflight();
                    boot = nz(st.get("boot"));
                    sha = nz(st.get("sha"));
                    stBoot = boot;
                    stKsu = nz(st.get("ksu"));
                    stMarker = nz(st.get("marker"));
                    stSha = sha;
                    stSize = nz(st.get("size"));
                    stModel = nz(st.get("model"));
                    String kernel2 = nz(st.get("kernel"));
                    stKernel = kernel2;
                    logProfileOnce(kernel2);
                    stUid = nz(st.get("user"));
                    stCtx = nz(st.get("ctx"));
                    prof = findProfile(kernel2);
                    if (prof == null) {
                        throw new IOException(getString(R.string.error_unsupported_kernel,
                                kernel2.isEmpty() ? "?" : kernel2));
                    }
                }
                if (!prof.sha.equalsIgnoreCase(sha)) {
                    throw new IOException(getString(R.string.error_prepare_bin, BIN,
                            sha.isEmpty() ? getString(R.string.value_none)
                                    : sha.substring(0, Math.min(12, sha.length()))));
                }

                appendLog(getString(R.string.log_run_profile, prof.tag, prof.release));
                appendLog("shell: uid=" + nz(st.get("user")) + " ctx=" + nz(st.get("ctx")) +
                        " boot=" + boot);
                String mgrPkg = resolvedManager();
                appendLog("manager: " + mgrPkg + (selectedManager().isEmpty() ? " (auto)" : ""));
                syncManagerFile(mgrPkg);

                if (!probe) {
                    if ("1".equals(st.get("ksu")) && !allowLoaded) {
                        throw new IOException(getString(R.string.error_ksu_loaded));
                    }
                    if (!boot.isEmpty() && boot.equals(nz(st.get("marker"))) && !allowSecond) {
                        throw new IOException(getString(R.string.error_boot_ran));
                    }
                }

                runProcess(probe ? "probe" : (safeMode ? "run safemode" : "run"), boot, !probe);
            } catch (Throwable t) {
                appendLog(getString(R.string.log_error, String.valueOf(t.getMessage())));
                toast(String.valueOf(t.getMessage()));
                setHero(C_RED_BG, C_RED, getString(R.string.hero_stopped_title),
                        String.valueOf(t.getMessage()));
            } finally {
                finishWork();
            }
        }, "lpe-work").start();
    }

    private void runProcess(String arg, String boot, boolean writeMarker) throws Exception {
        final long t0 = SystemClock.elapsedRealtime();
        String cmd = "cd " + DIR + " && echo $$ > " + PIDF + " && exec ./lpe " + arg;
        appendLog("$ lpe " + arg);

        Process p = Shizuku.newProcess(new String[]{"sh", "-c", cmd}, ENV, DIR);
        proc = p;

        // read the pipes before anything else, otherwise a chatty lpe fills the
        // 64 KB pipe buffer and blocks while we are still writing the marker
        Thread t1 = stream(p.getInputStream(), writeMarker);
        Thread t2 = stream(p.getErrorStream(), false);

        try {
            if (writeMarker && boot != null && !boot.isEmpty()) {
                try {
                    exec("echo " + boot + " > " + MARKER, 10);
                } catch (Throwable t) {
                    appendLog(getString(R.string.log_marker_fail, String.valueOf(t)));
                }
            }

            ui.postDelayed(timeoutKill, RUN_TIMEOUT_MS);

            int rc = p.waitFor();
            long dt = SystemClock.elapsedRealtime() - t0;
            t1.join(3000);
            t2.join(3000);
            appendLog(String.format(Locale.US, "exit=%d  %.1f s", rc, dt / 1000.0));

            exec("rm -f " + PIDF + " 2>/dev/null; true", 10);

            String post = exec("echo \"uid=$(id -u)\"; " +
                    "if grep -q '^kernelsu ' /proc/modules; then echo ksu=1; else echo ksu=0; fi; " +
                    "echo \"enforce=$(cat /sys/fs/selinux/enforce 2>/dev/null)\"; " +
                    "echo \"taint=$(cat /proc/sys/kernel/tainted 2>/dev/null)\"", 20);
            for (String line : post.split("\n")) {
                if (!line.trim().isEmpty()) appendLog("post: " + line.trim());
            }

            dumpLog();

            if (writeMarker) {
                boolean live;
                boolean root;
                synchronized (logBuf) {
                    live = logBuf.indexOf("[ksu] module live") >= 0;
                    root = logBuf.indexOf("child report uid=0") >= 0;
                }
                if (rc == 0 && live) {
                    // fallback in case the "module live" line was coalesced/missed
                    startRootLogDump();
                    setHero(C_GREEN_BG, C_GREEN, getString(R.string.hero_root_title),
                            getString(root ? R.string.hero_root_sub_uid : R.string.hero_root_sub));
                } else {
                    setHero(C_RED_BG, C_RED, getString(R.string.hero_failed_title),
                            getString(live ? R.string.hero_failed_sub
                                    : R.string.hero_failed_sub_nomod, rc));
                }
            } else {
                setHero(rc == 0 ? C_GREEN_BG : C_RED_BG, rc == 0 ? C_GREEN : C_RED,
                        getString(rc == 0 ? R.string.hero_probe_ok : R.string.hero_probe_error),
                        getString(R.string.hero_failed_sub, rc));
            }
            toast(rc == 0 ? getString(R.string.toast_done)
                    : getString(R.string.toast_exit, rc));
            refreshStatus(false);
        } finally {
            ui.removeCallbacks(timeoutKill);
            proc = null;
            if (alive(p)) {
                try {
                    p.destroy();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private Thread stream(final InputStream in, final boolean triggerRootLogs) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    appendLog(line);
                    // Test build: grab the logs the instant KernelSU is live,
                    // without waiting for the rest of the lpe script to finish.
                    if (triggerRootLogs && line.contains("[ksu] module live")) {
                        startRootLogDump();
                    }
                }
            } catch (IOException ignored) {
            }
        });
        t.setDaemon(true);
        t.start();
        return t;
    }

    // ----------------------------------------------------- test diagnostics ---

    /**
     * Test build only: starts the root log dump as soon as root is available.
     * Idempotent - the "module live" stream line and the post-run fallback may
     * both call it.
     */
    private void startRootLogDump() {
        if (!rootLogsTriggered.compareAndSet(false, true)) return;
        final String ts = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        final String stage = LOGDIR + "/root-" + ts;
        final String dest = SDCARD_ROOT + "/" + ts;
        appendLog(getString(R.string.log_rootlogs_start, dest));
        new Thread(() -> collectRootLogs(ts, stage, dest), "root-logs").start();
    }

    private byte[] readAsset(String name) throws Exception {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }

    /** Write a file on the device via the Shizuku shell (not root). */
    private void writeRemoteFile(String path, byte[] data, int timeoutSec,
                                 boolean executable) throws Exception {
        Process p = shell("cat > " + path + (executable ? " && chmod 0755 " + path : ""));
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread te = drain(p.getErrorStream(), err);
        Thread to = drain(p.getInputStream(), new ByteArrayOutputStream());
        try (OutputStream out = p.getOutputStream()) {
            out.write(data);
        } catch (IOException e) {
            p.destroy();
            throw e;
        }
        if (!awaitExit(p, timeoutSec)) {
            p.destroy();
            throw new IOException("write timeout: " + path);
        }
        te.join(2000);
        to.join(2000);
        int rc = exitCode(p);
        String e = err.toString("UTF-8").trim();
        if (rc != 0) {
            throw new IOException("write exit=" + rc + (e.isEmpty() ? "" : " " + e));
        }
    }

    private void collectRootLogs(final String ts, final String stage, final String dest) {
        final long t0 = SystemClock.elapsedRealtime();
        try {
            byte[] script = readAsset("root_logs.sh");
            writeRemoteFile(ROOT_SCRIPT, script, 20, true);

            // Wait briefly for KernelSU's su to answer (late-load has just
            // finished; --allow-shell lets the Shizuku shell use su).
            boolean ready = false;
            String lastSu = "";
            for (int i = 0; i < 15; i++) {
                try {
                    String out = exec("su -c 'id' 2>&1", 8).trim();
                    lastSu = out;
                    if (out.contains("uid=0")) {
                        ready = true;
                        break;
                    }
                } catch (Throwable t) {
                    lastSu = String.valueOf(t.getMessage());
                }
                try {
                    Thread.sleep(500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (!ready) {
                throw new IOException(getString(R.string.log_rootlogs_su_fail, lastSu));
            }

            String out = exec("su -c 'sh " + ROOT_SCRIPT + " " + stage + "'", 220);
            for (String line : out.split("\n")) {
                if (!line.trim().isEmpty()) appendLog(line.trim());
            }

            String staged = exec("find " + stage + " -type f 2>/dev/null | wc -l", 20).trim();
            if (staged.isEmpty() || "0".equals(staged)) {
                throw new IOException("no files collected in " + stage);
            }

            // Copy the staging tree to shared storage. The shell can write
            // /sdcard; if that fails for any reason, retry the copy as root.
            String cpOut = exec("rm -rf " + dest + " && mkdir -p " + SDCARD_ROOT +
                    " && cp -r " + stage + " " + dest + " && echo COPY_OK", 120);
            if (!cpOut.contains("COPY_OK")) {
                String cpRoot = exec("su -c 'rm -rf " + dest + " && mkdir -p " +
                        SDCARD_ROOT + " && cp -r " + stage + " " + dest +
                        " && chmod -R a+rwX " + dest + " && echo COPY_OK' 2>&1", 120);
                if (!cpRoot.contains("COPY_OK")) {
                    throw new IOException("copy to sdcard failed: " + cpOut.trim() +
                            " / " + cpRoot.trim());
                }
            }

            String info = "RootMeIqooZ10 root log bundle (test build)\n" +
                    "app_version: " + currentVersionName() + "\n" +
                    "timestamp: " + ts + "\n" +
                    "destination: " + dest + "\n" +
                    "staging: " + stage + "\n" +
                    "model: " + nz(stModel) + "\n" +
                    "kernel: " + nz(stKernel) + "\n" +
                    "boot_id: " + nz(stBoot) + "\n" +
                    "shizuku_uid: " + nz(stUid) + "\n" +
                    "shizuku_ctx: " + nz(stCtx) + "\n" +
                    "marker: " + nz(stMarker) + "\n" +
                    "trigger: lpe output '[ksu] module live'\n" +
                    "collect_ms: " + (SystemClock.elapsedRealtime() - t0) + "\n";
            writeRemoteFile(dest + "/run-info.txt", info.getBytes("UTF-8"), 20, false);
            writeRemoteFile(dest + "/app.log", logText().getBytes("UTF-8"), 20, false);

            String files = exec("find " + dest + " -type f 2>/dev/null | wc -l", 20).trim();
            long dt = SystemClock.elapsedRealtime() - t0;
            appendLog(getString(R.string.log_rootlogs_done, dest, files,
                    String.format(Locale.US, "%.1f", dt / 1000.0)));
            toast(getString(R.string.toast_rootlogs_saved, dest));
        } catch (Throwable t) {
            String msg = String.valueOf(t.getMessage());
            appendLog(getString(R.string.log_rootlogs_failed, msg));
            toast(getString(R.string.toast_rootlogs_failed, msg));
        }
    }

    private void dumpLog() {
        String all = logText();
        String name = "app-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".log";
        try {
            Process p = shell("mkdir -p " + LOGDIR + " && cat > " + LOGDIR + "/" + name);
            ByteArrayOutputStream err = new ByteArrayOutputStream();
            Thread te = drain(p.getErrorStream(), err);
            try (OutputStream out = p.getOutputStream()) {
                out.write(all.getBytes("UTF-8"));
            }
            boolean done = awaitExit(p, 30);
            te.join(2000);
            String e = err.toString("UTF-8").trim();
            if (!done) {
                p.destroy();
                appendLog(getString(R.string.log_save_timeout));
            } else if (exitCode(p) != 0) {
                appendLog(getString(R.string.log_save_exit, exitCode(p),
                        e.isEmpty() ? "" : " " + e));
            } else {
                appendLog(getString(R.string.log_saved, LOGDIR + "/" + name));
            }
        } catch (Throwable t) {
            appendLog(getString(R.string.log_save_error, String.valueOf(t)));
        }
    }

    private void killProcess() {
        if (stopping) return;
        stopping = true;
        new Thread(() -> {
            try {
                String pid = exec("cat " + PIDF + " 2>/dev/null", 10).trim();
                appendLog(pid.isEmpty() ? getString(R.string.log_stopping)
                        : getString(R.string.log_stopping_pid, pid));
                Process p = proc;
                if (pid.matches("\\d+")) {
                    exec("kill -9 " + pid + " 2>/dev/null; true", 10);
                }
                if (p != null) {
                    try {
                        p.destroy();
                    } catch (Throwable ignored) {
                    }
                }
                exec("if [ \"$(cat " + PIDF + " 2>/dev/null)\" = \"" + pid +
                        "\" ]; then rm -f " + PIDF + "; fi; true", 10);
            } catch (Throwable t) {
                appendLog(getString(R.string.log_stop_error, String.valueOf(t)));
            } finally {
                stopping = false;
            }
        }, "stop").start();
    }

    private void finishWork() {
        setBusy(false, null);
    }

    /**
     * Single place that owns the busy flag and the bottom button. A null label
     * means "running an exploit, the button is a working Stop"; any other label
     * is a background job, the button just shows it and stays disabled.
     */
    private void setBusy(final boolean on, final String label) {
        busy = on;
        ui.post(() -> {
            boolean stoppable = on && label == null;
            btnPrimary.setText(on ? (label == null ? getString(R.string.btn_stop) : label)
                    : getString(R.string.btn_run));
            btnPrimary.setBackground(bg(stoppable ? C_RED_BG : C_BLUE, 32));
            btnPrimary.setTextColor(stoppable ? C_RED : Color.WHITE);
            btnPrimary.setEnabled(!on || stoppable);
            rowProbe.setAlpha(on ? 0.4f : 1f);
            rowProbe.setEnabled(!on);
            rowInstall.setAlpha(on ? 0.4f : 1f);
            rowInstall.setEnabled(!on);
            if (on) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        });
    }
}
