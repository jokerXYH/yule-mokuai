package com.yulemokuai.game;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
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
 * 从 https://jokerx.top/downloads/yule-mokuai/version.js 检测最新版本，
 * 下载时展示原生进度对话框，安装前严格校验文件大小、SHA-256、包名、版本号与签名证书一致性，
 * 兼容 Android 7.0 ~ 14 及国产 ROM 系统安装器。
 */
public final class UpdateProvider extends ContentProvider {

    private static final String BASE_URL = BuildConfig.UPDATE_BASE_URL;
    private static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String APK_FILE_NAME = "xingtu-youlang-update.apk";
    private static final Uri CONTENT_URI = Uri.parse(
        "content://" + BuildConfig.APPLICATION_ID + ".update/" + APK_FILE_NAME
    );

    private static File apkFile(Context ctx) {
        return new File(ctx.getCacheDir(), APK_FILE_NAME);
    }

    @Override
    public boolean onCreate() {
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
     * 供 LobbyActivity 持有的版本检查与下载安装控制器。
     */
    public static final class Checker {
        private final Activity activity;
        private final UpdateListener listener;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        private volatile boolean busy = false;
        private volatile boolean permissionPending = false;
        private volatile int promptedCode = -1;
        private JSONObject pendingManifest = null;
        private AlertDialog progressDialog = null;

        public Checker(Activity activity, UpdateListener listener) {
            this.activity = activity;
            this.listener = listener;
        }

        public void checkSilent() {
            check(false);
        }

        public void checkManual() {
            if (busy) {
                toast("正在检查或下载更新，请稍候…");
                return;
            }
            toast("正在连接服务器检查更新…");
            check(true);
        }

        public void onResume() {
            if (!permissionPending) return;
            permissionPending = false;
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    || activity.getPackageManager().canRequestPackageInstalls()) {
                launchInstaller();
            } else {
                toast("未开启安装权限，可随时点右上角「更」重试");
            }
        }

        public void destroy() {
            cancelled.set(true);
            dismissProgress();
            executor.shutdownNow();
        }

        private void ui(Runnable r) {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                main.post(r);
            }
        }

        private void toast(String msg) {
            ui(() -> Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show());
        }

        private void check(boolean manual) {
            if (busy) return;
            busy = true;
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

                    ui(() -> {
                        busy = false;
                        if (listener != null) {
                            listener.onUpdateBadgeChanged(hasUpdate, hasUpdate ? name : "");
                        }
                        if (!hasUpdate) {
                            if (manual) {
                                toast("已是最新版本 v" + BuildConfig.VERSION_NAME);
                            }
                            return;
                        }
                        if (!manual && promptedCode == code) {
                            return;
                        }
                        promptedCode = code;
                        showUpdateDialog(data, name, size, notesText);
                    });
                } catch (Exception e) {
                    ui(() -> {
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

        private void showUpdateDialog(JSONObject data, String name, long size, String notes) {
            String sizeMb = String.format(Locale.ROOT, "%.1f MB", size / 1024.0 / 1024.0);
            String msg = "当前版本：v" + BuildConfig.VERSION_NAME
                + "\n最新版本：v" + name + "（" + sizeMb + "）\n\n"
                + notes
                + "\n\n将从 jokerx.top 下载安装包并做 SHA-256 校验，通过后由系统覆盖安装。";

            new AlertDialog.Builder(activity)
                .setTitle("发现新版本 v" + name)
                .setMessage(msg)
                .setNegativeButton("稍后再说", null)
                .setPositiveButton("立即更新", (d, w) -> startDownload(data))
                .show();
        }

        private void startDownload(JSONObject data) {
            if (busy) return;
            busy = true;
            cancelled.set(false);
            pendingManifest = data;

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
            progressDialog = new AlertDialog.Builder(activity)
                .setTitle("正在下载更新")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("取消", (d, w) -> {
                    cancelled.set(true);
                    toast("已取消更新下载");
                })
                .create();
            progressDialog.show();

            executor.execute(() -> {
                File dest = apkFile(activity);
                File tmp = new File(activity.getCacheDir(), APK_FILE_NAME + ".part");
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
                            ui(() -> {
                                bar.setProgress(pct);
                                statusTv.setText(label);
                            });
                        });
                    }
                    if (cancelled.get()) {
                        tmp.delete();
                        ui(() -> {
                            busy = false;
                            dismissProgress();
                        });
                        return;
                    }
                    ui(() -> statusTv.setText("正在校验 SHA-256 与签名证书…"));
                    if (dest.exists()) dest.delete();
                    if (!tmp.renameTo(dest)) throw new IOException("写入临时安装包失败");
                    verifyApk(dest, data);
                    ui(() -> {
                        busy = false;
                        dismissProgress();
                        launchInstaller();
                    });
                } catch (SecurityException se) {
                    tmp.delete();
                    dest.delete();
                    String reason = se.getMessage();
                    ui(() -> {
                        busy = false;
                        dismissProgress();
                        new AlertDialog.Builder(activity)
                            .setTitle("无法直接覆盖安装")
                            .setMessage(reason != null ? reason : "安装包签名不一致，请先卸载旧版本后重新下载安装。")
                            .setPositiveButton("知道了", null)
                            .show();
                    });
                } catch (Exception e) {
                    tmp.delete();
                    dest.delete();
                    ui(() -> {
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
        private void verifyApk(File apk, JSONObject manifest) throws Exception {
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

            PackageManager pm = activity.getPackageManager();
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
            PackageInfo self = pm.getPackageInfo(activity.getPackageName(), flags);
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

        private void launchInstaller() {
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

        private void dismissProgress() {
            if (progressDialog != null) {
                try {
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                } catch (Exception ignored) {
                }
                progressDialog = null;
            }
        }
    }
}
