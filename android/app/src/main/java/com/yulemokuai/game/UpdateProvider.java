package com.yulemokuai.game;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;

/**
 * 星图游廊 · 宝塔自托管服务器应用内更新模块。
 *
 * 1. 通过 Application 生命周期监听实现全应用自动检测：每次冷启动或从后台重新点开游戏进入前台
 *    （无论停在大厅还是任意子游戏）都会自动静默检查 https://jokerx.top/downloads/yule-mokuai/version.js；
 * 2. 检测到新版本后直接在当前前台页面弹出可关闭推荐窗：支持右上角 ×、点空白/返回键关闭、
 *    「暂不更新」「不再提示此版本」与「立即更新」；
 * 3. 下载时展示原生进度对话框，安装前严格校验文件大小、SHA-256、包名、版本号与签名证书一致性，
 *    兼容 Android 7.0 ~ 16 及国产 ROM 系统安装器。
 */
public final class UpdateProvider extends ContentProvider {

    private static final String BASE_URL = BuildConfig.UPDATE_BASE_URL;
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String APK_FILE_NAME = "xingtu-youlang-update.apk";
    private static final String PREF_NAME = "yule_mokuai_update";
    private static final String KEY_SKIPPED_CODE = "skipped_version_code";
    private static final long FOREGROUND_MIN_INTERVAL_MS = 3_000L;
    private static final long LOBBY_REFRESH_INTERVAL_MS = 60_000L;
    private static final Uri CONTENT_URI = Uri.parse(
        "content://" + BuildConfig.APPLICATION_ID + ".update/" + APK_FILE_NAME
    );

    private static File apkFile(Context ctx) {
        return new File(ctx.getCacheDir(), APK_FILE_NAME);
    }

    @Override
    public boolean onCreate() {
        Context ctx = getContext();
        if (ctx != null && ctx.getApplicationContext() instanceof Application) {
            Coordinator.get().install((Application) ctx.getApplicationContext());
        }
        return true;
    }

    @Override
    public String getType(Uri uri) {
        return CONTENT_URI.equals(uri) ? APK_MIME : null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        if (!CONTENT_URI.equals(uri) || getContext() == null) return null;
        File f = apkFile(getContext());
        if (!f.exists()) return null;
        String[] cols = (projection != null && projection.length > 0)
            ? projection
            : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) {
                row[i] = APK_FILE_NAME;
            } else if (OpenableColumns.SIZE.equals(cols[i])) {
                row[i] = f.length();
            } else {
                row[i] = null;
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!CONTENT_URI.equals(uri) || getContext() == null) {
            throw new FileNotFoundException("Unsupported update URI");
        }
        if (mode != null && !"r".equals(mode)) {
            throw new SecurityException("Read-only provider");
        }
        File f = apkFile(getContext());
        if (!f.isFile()) {
            throw new FileNotFoundException("Update APK not found");
        }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    public interface UpdateListener {
        void onUpdateBadgeChanged(boolean available, String latestVersionName);
    }

    /**
     * 供 LobbyActivity 持有的更新接口门面，复用全局自动更新协调器，保持向后兼容。
     */
    public static final class Checker {
        private final Activity activity;
        private final UpdateListener listener;

        public Checker(Activity activity, UpdateListener listener) {
            this.activity = activity;
            this.listener = listener;
            Coordinator coord = Coordinator.get();
            if (activity.getApplication() != null) {
                coord.install(activity.getApplication());
            }
            coord.setBadgeListener(listener);
        }

        public void checkSilent() {
            Coordinator.get().checkAuto(false);
        }

        public void checkManual() {
            Coordinator.get().checkManual(activity);
        }

        public void onResume() {
            Coordinator.get().onHostResumed(activity);
        }

        public void destroy() {
            Coordinator.get().clearBadgeListener(listener);
        }
    }

    /**
     * 进程级全局自动更新协调器：监听全部 Activity 前后台切换与当前展示页。
     */
    private static final class Coordinator implements Application.ActivityLifecycleCallbacks {
        private static final Coordinator INSTANCE = new Coordinator();

        static Coordinator get() {
            return INSTANCE;
        }

        private final Handler main = new Handler(Looper.getMainLooper());
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final AtomicBoolean installed = new AtomicBoolean(false);
        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        private Context appContext;
        private int startedCount = 0;
        private WeakReference<Activity> resumedRef = new WeakReference<>(null);
        private UpdateListener badgeListener;
        private boolean latestBadgeAvailable = false;
        private String latestBadgeVersion = "";

        private volatile boolean busy = false;
        private volatile boolean permissionPending = false;
        private volatile int sessionPromptedCode = -1;
        private volatile long lastSuccessCheckMs = 0L;
        private volatile long lastAttemptCheckMs = 0L;

        private JSONObject pendingPromptData = null;
        private String pendingPromptName = "";
        private long pendingPromptSize = 0L;
        private String pendingPromptNotes = "";
        private boolean pendingPromptManual = false;

        private AlertDialog updateDialog = null;
        private WeakReference<Activity> updateDialogHost = new WeakReference<>(null);
        private AlertDialog progressDialog = null;
        private WeakReference<Activity> progressDialogHost = new WeakReference<>(null);

        void install(Application app) {
            if (app == null) return;
            appContext = app.getApplicationContext();
            if (installed.compareAndSet(false, true)) {
                app.registerActivityLifecycleCallbacks(this);
            }
        }

        void setBadgeListener(UpdateListener listener) {
            badgeListener = listener;
            if (listener != null && latestBadgeAvailable) {
                main.post(() -> {
                    if (badgeListener == listener) {
                        listener.onUpdateBadgeChanged(true, latestBadgeVersion);
                    }
                });
            }
        }

        void clearBadgeListener(UpdateListener listener) {
            if (badgeListener == listener) {
                badgeListener = null;
            }
        }

        void onHostResumed(Activity activity) {
            resumedRef = new WeakReference<>(activity);
            maybeFinishPendingPermission(activity);
            maybeShowPendingPrompt(activity);
        }

        void checkManual(Activity activity) {
            if (activity != null) {
                resumedRef = new WeakReference<>(activity);
                if (appContext == null) appContext = activity.getApplicationContext();
            }
            if (busy) {
                toast("正在检查或下载更新，请稍候…");
                return;
            }
            toast("正在连接服务器检查更新…");
            check(true);
        }

        void checkAuto(boolean cameFromBackground) {
            if (appContext == null || busy) return;
            long now = SystemClock.elapsedRealtime();
            if (cameFromBackground) {
                // 每次从桌面/后台重新点开游戏进入前台，重置本轮弹窗记录（手动选“忽略此版本”的除外）
                sessionPromptedCode = -1;
                if (lastAttemptCheckMs > 0L && lastSuccessCheckMs > 0L
                        && now - lastAttemptCheckMs < FOREGROUND_MIN_INTERVAL_MS) {
                    return;
                }
            } else {
                if (lastSuccessCheckMs > 0L && now - lastSuccessCheckMs < LOBBY_REFRESH_INTERVAL_MS) {
                    return;
                }
                if (lastAttemptCheckMs > 0L && now - lastAttemptCheckMs < FOREGROUND_MIN_INTERVAL_MS) {
                    return;
                }
            }
            check(false);
        }

        @Override
        public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
            if (appContext == null) appContext = activity.getApplicationContext();
        }

        @Override
        public void onActivityStarted(Activity activity) {
            boolean cameFromBackground = (startedCount == 0);
            startedCount++;
            if (cameFromBackground) {
                checkAuto(true);
            }
        }

        @Override
        public void onActivityResumed(Activity activity) {
            resumedRef = new WeakReference<>(activity);
            maybeFinishPendingPermission(activity);
            maybeShowPendingPrompt(activity);
            if (activity instanceof LobbyActivity) {
                checkAuto(false);
            }
        }

        @Override
        public void onActivityPaused(Activity activity) {
            if (resumedRef.get() == activity) {
                resumedRef = new WeakReference<>(null);
            }
            if (activity.isFinishing()) {
                dismissDialogsFor(activity);
            }
        }

        @Override
        public void onActivityStopped(Activity activity) {
            if (!activity.isChangingConfigurations()) {
                startedCount = Math.max(0, startedCount - 1);
            }
        }

        @Override
        public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
        }

        @Override
        public void onActivityDestroyed(Activity activity) {
            dismissDialogsFor(activity);
        }

        private void maybeFinishPendingPermission(Activity activity) {
            if (!permissionPending || !isUsable(activity)) return;
            permissionPending = false;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    || activity.getPackageManager().canRequestPackageInstalls()) {
                launchInstaller(activity);
            } else {
                toast("未开启安装权限，可随时点右上角「更」重试");
            }
        }

        private void maybeShowPendingPrompt(Activity activity) {
            if (pendingPromptData == null || !isUsable(activity)) return;
            if (updateDialog != null && updateDialog.isShowing()) return;
            JSONObject data = pendingPromptData;
            String name = pendingPromptName;
            long size = pendingPromptSize;
            String notes = pendingPromptNotes;
            boolean manual = pendingPromptManual;
            pendingPromptData = null;
            showUpdateDialog(activity, data, name, size, notes, manual);
        }

        private boolean isUsable(Activity activity) {
            return activity != null && !activity.isFinishing() && !activity.isDestroyed();
        }

        private Activity currentActivity() {
            Activity a = resumedRef.get();
            return isUsable(a) ? a : null;
        }

        private SharedPreferences prefs() {
            return appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        }

        private int getSkippedVersionCode() {
            return appContext != null ? prefs().getInt(KEY_SKIPPED_CODE, -1) : -1;
        }

        private void setSkippedVersionCode(int code) {
            if (appContext != null) {
                prefs().edit().putInt(KEY_SKIPPED_CODE, code).apply();
            }
        }

        private void toast(String msg) {
            main.post(() -> {
                Context ctx = currentActivity();
                if (ctx == null) ctx = appContext;
                if (ctx != null) {
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
                }
            });
        }

        private void check(boolean manual) {
            if (busy || appContext == null) return;
            busy = true;
            lastAttemptCheckMs = SystemClock.elapsedRealtime();
            executor.execute(() -> {
                try {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    downloadToStream(BASE_URL + "version.js?t=" + System.currentTimeMillis(), out, 128L * 1024L, null);
                    String raw = out.toString("UTF-8").trim();
                    int start = raw.indexOf('{');
                    int end = raw.lastIndexOf('}');
                    if (start < 0 || end <= start) throw new IOException("清单格式无效");
                    JSONObject data = new JSONObject(raw.substring(start, end + 1));

                    int code = data.getInt("versionCode");
                    String name = data.getString("versionName").trim();
                    String sha = data.getString("sha256").trim();
                    long size = data.getLong("size");
                    String apkUrl = resolveApkUrl(data);

                    if (!name.matches("[0-9]+\\.[0-9]+\\.[0-9]+")
                            || !sha.matches("[a-fA-F0-9]{64}")
                            || size <= 0 || size > 128L * 1024L * 1024L
                            || apkUrl == null) {
                        throw new IOException("版本清单字段校验未通过");
                    }

                    data.put("_resolvedApkUrl", apkUrl);
                    String notesText = formatNotes(data);
                    boolean hasUpdate = code > BuildConfig.VERSION_CODE;
                    lastSuccessCheckMs = SystemClock.elapsedRealtime();

                    main.post(() -> {
                        busy = false;
                        latestBadgeAvailable = hasUpdate;
                        latestBadgeVersion = hasUpdate ? name : "";
                        if (badgeListener != null) {
                            badgeListener.onUpdateBadgeChanged(hasUpdate, latestBadgeVersion);
                        }
                        if (!hasUpdate) {
                            if (manual) {
                                toast("已是最新版本 v" + BuildConfig.VERSION_NAME);
                            }
                            return;
                        }
                        if (!manual) {
                            if (code == getSkippedVersionCode()) {
                                return;
                            }
                            if (sessionPromptedCode == code) {
                                return;
                            }
                        }
                        sessionPromptedCode = code;
                        Activity host = currentActivity();
                        if (host != null) {
                            showUpdateDialog(host, data, name, size, notesText, manual);
                        } else {
                            // 正在切换页面或尚未 resumed，暂存待下一帧进入前台时弹出
                            pendingPromptData = data;
                            pendingPromptName = name;
                            pendingPromptSize = size;
                            pendingPromptNotes = notesText;
                            pendingPromptManual = manual;
                        }
                    });
                } catch (Exception e) {
                    main.post(() -> {
                        busy = false;
                        if (manual) {
                            toast("检查更新失败，请确认网络连接后重试");
                        }
                    });
                }
            });
        }

        private String resolveApkUrl(JSONObject data) {
            String url = data.optString("apkUrl", "").trim();
            if (url.isEmpty()) {
                String name = data.optString("apk", "").trim();
                if (!name.isEmpty()) {
                    url = BASE_URL + name;
                }
            }
            if (!url.startsWith(BASE_URL)) return null;
            String fileName = url.substring(BASE_URL.length());
            if (!fileName.matches("[a-zA-Z0-9._-]+\\.apk") || fileName.contains("..")) return null;
            return url;
        }

        private String formatNotes(JSONObject data) {
            StringBuilder sb = new StringBuilder();
            JSONArray arr = data.optJSONArray("releaseNotes");
            if (arr == null || arr.length() == 0) arr = data.optJSONArray("notes");
            if (arr != null && arr.length() > 0) {
                for (int i = 0; i < arr.length(); i++) {
                    String line = arr.optString(i, "").trim();
                    if (!line.isEmpty()) {
                        if (sb.length() > 0) sb.append('\n');
                        sb.append("• ").append(line);
                    }
                }
            } else {
                String text = data.optString("notes", "").trim();
                if (!text.isEmpty()) sb.append(text);
            }
            if (sb.length() == 0) {
                sb.append("• 常规体验优化与问题修复");
            }
            return sb.toString();
        }

        private void showUpdateDialog(Activity activity, JSONObject data, String name, long size, String notes, boolean manual) {
            if (!isUsable(activity)) return;
            if (updateDialog != null && updateDialog.isShowing()) {
                if (!manual) return;
                dismissUpdateDialog();
            }

            int versionCode = data.optInt("versionCode", -1);
            float dp = activity.getResources().getDisplayMetrics().density;
            String sizeMb = String.format(Locale.ROOT, "%.1f MB", size / 1024.0 / 1024.0);

            // 自定义顶部标题栏（带显眼的右上角 × 关闭按钮，方便随手关掉）
            LinearLayout titleBar = new LinearLayout(activity);
            titleBar.setOrientation(LinearLayout.HORIZONTAL);
            titleBar.setGravity(Gravity.CENTER_VERTICAL);
            titleBar.setPadding(Math.round(20f * dp), Math.round(16f * dp), Math.round(12f * dp), Math.round(8f * dp));

            LinearLayout titleTexts = new LinearLayout(activity);
            titleTexts.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

            TextView titleTv = new TextView(activity);
            titleTv.setText("发现新版本 v" + name);
            titleTv.setTextSize(18f);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setTextColor(0xFF201B18);
            titleTexts.addView(titleTv);

            TextView subTv = new TextView(activity);
            subTv.setText("当前 v" + BuildConfig.VERSION_NAME + "  →  新版 " + sizeMb);
            subTv.setTextSize(12.5f);
            subTv.setTextColor(0xFF625A51);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            subLp.topMargin = Math.round(3f * dp);
            titleTexts.addView(subTv, subLp);
            titleBar.addView(titleTexts, titleLp);

            TextView closeBtn = new TextView(activity);
            closeBtn.setText("✕");
            closeBtn.setContentDescription("关闭更新提示");
            closeBtn.setTextSize(16f);
            closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
            closeBtn.setTextColor(0xFF625A51);
            closeBtn.setGravity(Gravity.CENTER);
            GradientDrawable closeBg = new GradientDrawable();
            closeBg.setShape(GradientDrawable.OVAL);
            closeBg.setColor(0x18201B18);
            closeBtn.setBackground(closeBg);
            int closeSize = Math.round(34f * dp);
            LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(closeSize, closeSize);
            closeLp.leftMargin = Math.round(8f * dp);
            titleBar.addView(closeBtn, closeLp);

            // 可滚动更新说明，横屏（如星海四舰）下也能完整看到内容和底部按钮
            ScrollView scroll = new ScrollView(activity);
            TextView bodyTv = new TextView(activity);
            bodyTv.setPadding(Math.round(20f * dp), Math.round(6f * dp), Math.round(20f * dp), Math.round(10f * dp));
            bodyTv.setText(notes + "\n\n经 jokerx.top 下载并校验 SHA-256 与签名，覆盖安装保留全部本机战绩。");
            bodyTv.setTextSize(14f);
            bodyTv.setLineSpacing(Math.round(3f * dp), 1f);
            bodyTv.setTextColor(0xFF332D28);
            scroll.addView(bodyTv);

            AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setCustomTitle(titleBar)
                .setView(scroll)
                .setCancelable(true)
                .setNegativeButton("暂不更新", null)
                .setPositiveButton("立即更新", (d, w) -> startDownload(activity, data));

            if (versionCode > BuildConfig.VERSION_CODE) {
                builder.setNeutralButton("忽略此版本", (d, w) -> {
                    setSkippedVersionCode(versionCode);
                    toast("已跳过 v" + name + "，后续可在右上角「更」手动更新");
                });
            }

            AlertDialog dialog = builder.create();
            dialog.setCanceledOnTouchOutside(true);
            closeBtn.setOnClickListener(v -> dialog.dismiss());
            dialog.setOnDismissListener(d -> {
                if (updateDialog == dialog) {
                    updateDialog = null;
                    updateDialogHost = new WeakReference<>(null);
                }
            });

            updateDialog = dialog;
            updateDialogHost = new WeakReference<>(activity);
            try {
                dialog.show();
            } catch (RuntimeException ignored) {
                updateDialog = null;
                updateDialogHost = new WeakReference<>(null);
            }
        }

        private void startDownload(Activity activity, JSONObject data) {
            if (busy || !isUsable(activity)) return;
            busy = true;
            cancelled.set(false);

            long totalBytes = data.optLong("size", 0L);
            String versionName = data.optString("versionName", "");
            String apkUrl = data.optString("_resolvedApkUrl", "");

            float dp = activity.getResources().getDisplayMetrics().density;
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            int pad = Math.round(22f * dp);
            box.setPadding(pad, Math.round(16f * dp), pad, Math.round(10f * dp));

            TextView statusTv = new TextView(activity);
            statusTv.setText("准备下载 v" + versionName + "…");
            statusTv.setTextSize(14f);
            statusTv.setGravity(Gravity.START);
            box.addView(statusTv);

            ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.topMargin = Math.round(12f * dp);
            box.addView(bar, lp);

            dismissProgress();
            AlertDialog dlg = new AlertDialog.Builder(activity)
                .setTitle("正在下载更新")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("取消", (d, w) -> {
                    cancelled.set(true);
                    toast("已取消更新下载");
                })
                .create();
            progressDialog = dlg;
            progressDialogHost = new WeakReference<>(activity);
            try {
                dlg.show();
            } catch (RuntimeException ignored) {
                progressDialog = null;
                progressDialogHost = new WeakReference<>(null);
            }

            Context ctx = appContext != null ? appContext : activity.getApplicationContext();
            executor.execute(() -> {
                File dest = apkFile(ctx);
                File tmp = new File(ctx.getCacheDir(), APK_FILE_NAME + ".part");
                try {
                    if (tmp.exists()) tmp.delete();
                    try (FileOutputStream fos = new FileOutputStream(tmp)) {
                        downloadToStream(apkUrl, fos, 128L * 1024L * 1024L, (read, expected) -> {
                            long denom = expected > 0 ? expected : totalBytes;
                            int pct = denom > 0 ? (int) Math.min(100L, (read * 100L) / denom) : 0;
                            String label = denom > 0
                                ? String.format(Locale.ROOT, "已下载 %.1f / %.1f MB（%d%%）",
                                    read / 1024.0 / 1024.0, denom / 1024.0 / 1024.0, pct)
                                : String.format(Locale.ROOT, "已下载 %.1f MB…", read / 1024.0 / 1024.0);
                            main.post(() -> {
                                if (progressDialog != null && progressDialog.isShowing()) {
                                    bar.setProgress(pct);
                                    statusTv.setText(label);
                                }
                            });
                        });
                    }
                    if (cancelled.get()) {
                        tmp.delete();
                        main.post(() -> {
                            busy = false;
                            dismissProgress();
                        });
                        return;
                    }
                    main.post(() -> {
                        if (progressDialog != null && progressDialog.isShowing()) {
                            statusTv.setText("正在校验 SHA-256 与签名证书…");
                        }
                    });
                    if (dest.exists()) dest.delete();
                    if (!tmp.renameTo(dest)) throw new IOException("写入临时安装包失败");
                    verifyApk(ctx, dest, data);
                    main.post(() -> {
                        busy = false;
                        dismissProgress();
                        Activity host = currentActivity();
                        if (host == null && isUsable(activity)) host = activity;
                        if (host != null) {
                            launchInstaller(host);
                        } else {
                            toast("更新包已下载完成，请返回应用继续安装");
                        }
                    });
                } catch (SecurityException se) {
                    tmp.delete();
                    dest.delete();
                    String reason = se.getMessage();
                    main.post(() -> {
                        busy = false;
                        dismissProgress();
                        Activity host = currentActivity();
                        if (host == null && isUsable(activity)) host = activity;
                        if (host != null) {
                            new AlertDialog.Builder(host)
                                .setTitle("无法直接覆盖安装")
                                .setMessage(reason != null ? reason : "安装包签名不一致，请先卸载旧版本后重新下载安装。")
                                .setPositiveButton("知道了", null)
                                .show();
                        }
                    });
                } catch (Exception e) {
                    tmp.delete();
                    dest.delete();
                    main.post(() -> {
                        busy = false;
                        dismissProgress();
                        if (!cancelled.get()) {
                            toast("更新下载或校验失败，请稍后重试");
                        }
                    });
                }
            });
        }

        private interface ProgressCallback {
            void onProgress(long read, long total);
        }

        private void downloadToStream(String urlStr, OutputStream out, long maxBytes, ProgressCallback cb) throws IOException {
            String currentUrl = urlStr;
            for (int hop = 0; hop < 3; hop++) {
                URL url = new URL(currentUrl);
                if (!"https".equalsIgnoreCase(url.getProtocol()) || !"jokerx.top".equalsIgnoreCase(url.getHost())) {
                    throw new IOException("拒绝非官方域名连接");
                }
                HttpsURLConnection conn = (HttpsURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setRequestProperty("Cache-Control", "no-cache");
                conn.setRequestProperty("User-Agent", "XingtuYoulang/" + BuildConfig.VERSION_NAME);
                try {
                    int status = conn.getResponseCode();
                    if (status == HttpURLConnection.HTTP_MOVED_PERM || status == HttpURLConnection.HTTP_MOVED_TEMP
                            || status == 307 || status == 308) {
                        String loc = conn.getHeaderField("Location");
                        if (loc == null || loc.isEmpty()) throw new IOException("空重定向");
                        currentUrl = new URL(url, loc).toString();
                        continue;
                    }
                    if (status != HttpURLConnection.HTTP_OK) {
                        throw new IOException("HTTP " + status);
                    }
                    long total = conn.getContentLengthLong();
                    long written = 0L;
                    long lastReport = 0L;
                    byte[] buf = new byte[16384];
                    try (InputStream in = conn.getInputStream()) {
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            if (cancelled.get()) return;
                            written += n;
                            if (written > maxBytes) throw new IOException("文件超过大小上限");
                            out.write(buf, 0, n);
                            if (cb != null && (written - lastReport >= 65536L || (total > 0 && written == total))) {
                                lastReport = written;
                                cb.onProgress(written, total);
                            }
                        }
                    }
                    return;
                } finally {
                    conn.disconnect();
                }
            }
            throw new IOException("重定向次数过多");
        }

        @SuppressWarnings("deprecation")
        private void verifyApk(Context ctx, File apk, JSONObject manifest) throws Exception {
            if (apk.length() != manifest.getLong("size")) {
                throw new IOException("安装包大小不匹配");
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    md.update(buf, 0, n);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) {
                hex.append(String.format(Locale.ROOT, "%02x", b & 0xff));
            }
            if (!hex.toString().equalsIgnoreCase(manifest.getString("sha256"))) {
                throw new IOException("SHA-256 校验不匹配");
            }

            PackageManager pm = ctx.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
            PackageInfo self = pm.getPackageInfo(ctx.getPackageName(), flags);
            PackageInfo other = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
            if (other == null || !self.packageName.equals(other.packageName)) {
                throw new IOException("安装包标识不匹配");
            }
            long selfCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? self.getLongVersionCode()
                : self.versionCode;
            long otherCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? other.getLongVersionCode()
                : other.versionCode;
            if (otherCode <= selfCode
                    || otherCode != manifest.getLong("versionCode")
                    || !manifest.getString("versionName").equals(other.versionName)) {
                throw new IOException("安装包版本信息不匹配");
            }

            Signature[] selfSigs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? (self.signingInfo != null ? self.signingInfo.getApkContentsSigners() : null)
                : self.signatures;
            Signature[] otherSigs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? (other.signingInfo != null ? other.signingInfo.getApkContentsSigners() : null)
                : other.signatures;
            if (selfSigs == null || otherSigs == null || !Arrays.equals(selfSigs, otherSigs)) {
                throw new SecurityException("新安装包与当前应用签名不同（若您正在使用旧测试版，请先卸载旧版，再前往 jokerx.top 软件管理页下载正式版安装）。");
            }
        }

        private void launchInstaller(Activity activity) {
            if (!isUsable(activity)) return;
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        && !activity.getPackageManager().canRequestPackageInstalls()) {
                    permissionPending = true;
                    new AlertDialog.Builder(activity)
                        .setTitle("需要允许安装应用")
                        .setMessage("请在接下来的系统设置中开启「允许来自此来源的应用」，返回后将自动开始安装。")
                        .setNegativeButton("取消", (d, w) -> permissionPending = false)
                        .setPositiveButton("去开启", (d, w) -> {
                            try {
                                Intent perm = new Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName())
                                );
                                activity.startActivity(perm);
                            } catch (RuntimeException ex) {
                                permissionPending = false;
                                toast("无法打开安装权限设置");
                            }
                        })
                        .show();
                    return;
                }
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(CONTENT_URI, APK_MIME);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(intent);
            } catch (RuntimeException e) {
                permissionPending = false;
                toast("无法启动系统安装程序");
            }
        }

        private void dismissDialogsFor(Activity activity) {
            if (updateDialogHost.get() == activity) {
                dismissUpdateDialog();
            }
            if (progressDialogHost.get() == activity) {
                dismissProgress();
            }
        }

        private void dismissUpdateDialog() {
            if (updateDialog != null) {
                try {
                    if (updateDialog.isShowing()) updateDialog.dismiss();
                } catch (Exception ignored) {
                }
                updateDialog = null;
                updateDialogHost = new WeakReference<>(null);
            }
        }

        private void dismissProgress() {
            if (progressDialog != null) {
                try {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                } catch (Exception ignored) {
                }
                progressDialog = null;
                progressDialogHost = new WeakReference<>(null);
            }
        }
    }
}
