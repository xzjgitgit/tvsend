package com.tvsend.app.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.tvsend.app.R;
import com.tvsend.app.model.UploadedFile;

import java.io.File;
import java.io.FilenameFilter;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 负责 APK 的目录管理、列表查询、打开与删除。
 */
public final class FileRepository {

    private final Context context;
    private final File uploadDir;

    public FileRepository(Context context) {
        this.context = context.getApplicationContext();
        File base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        this.uploadDir = base != null ? base : new File(context.getFilesDir(), "Download");
        if (!uploadDir.exists() && !uploadDir.mkdirs()) {
            // 目录创建失败时仍然继续，后续写入会抛出明确异常
        }
    }

    public File getUploadDir() {
        return uploadDir;
    }

    public List<UploadedFile> list() {
        // 列出所有已上传文件，不限类型；仅排除子目录
        File[] files = uploadDir.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                return !new File(dir, name).isDirectory();
            }
        });
        if (files == null) {
            return new ArrayList<>();
        }
        Arrays.sort(files, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(b.lastModified(), a.lastModified());
            }
        });

        List<UploadedFile> result = new ArrayList<>(files.length);
        for (File file : files) {
            result.add(toUploadedFile(file));
        }
        return result;
    }

    private UploadedFile toUploadedFile(File file) {
        PackageManager pm = context.getPackageManager();
        String packageName = null;
        int versionCode = 0;
        boolean installed = false;
        Drawable icon = ContextCompat.getDrawable(context, R.drawable.ic_file);
        try {
            PackageInfo archive = pm.getPackageArchiveInfo(file.getPath(), 0);
            if (archive != null) {
                packageName = archive.packageName;
                versionCode = archive.versionCode;
                ApplicationInfo appInfo = archive.applicationInfo;
                if (appInfo != null) {
                    appInfo.sourceDir = file.getPath();
                    appInfo.publicSourceDir = file.getPath();
                    Drawable apkIcon = pm.getApplicationIcon(appInfo);
                    if (apkIcon != null) {
                        icon = apkIcon;
                    }
                }
                if (packageName != null) {
                    try {
                        PackageInfo current = pm.getPackageInfo(packageName, 0);
                        installed = current.versionCode >= versionCode;
                    } catch (PackageManager.NameNotFoundException ignored) {
                        installed = false;
                    }
                }
            }
        } catch (Exception ignored) {
            // 损坏或不兼容的 APK：显示默认图标
        }
        return new UploadedFile(file, packageName, versionCode, installed, icon);
    }

    public boolean delete(File file) {
        return file.delete();
    }

    public int deleteAll() {
        int count = 0;
        for (UploadedFile item : list()) {
            if (delete(item.getFile())) {
                count++;
            }
        }
        return count;
    }

    /** APK：已安装则打开应用，否则调用系统安装器；其他文件：按类型交给系统应用打开。 */
    public void open(UploadedFile item, Activity activity) {
        File file = item.getFile();
        if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
            openByType(file, activity);
            return;
        }
        PackageManager pm = activity.getPackageManager();
        if (item.isInstalled() && item.getPackageName() != null) {
            Intent launch = pm.getLaunchIntentForPackage(item.getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                activity.startActivity(launch);
                return;
            }
        }
        install(file, activity);
    }

    /** 按 MIME 类型用系统应用打开任意文件。 */
    private void openByType(File file, Activity activity) {
        String mime = URLConnection.guessContentTypeFromName(file.getName());
        if (mime == null) {
            mime = "*/*";
        }
        try {
            Uri uri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider", file)
                    : Uri.fromFile(file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mime);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (intent.resolveActivity(activity.getPackageManager()) == null) {
                Toast.makeText(activity, R.string.toast_no_opener, Toast.LENGTH_SHORT).show();
                return;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                for (ResolveInfo info : activity.getPackageManager()
                        .queryIntentActivities(intent, 0)) {
                    activity.grantUriPermission(info.activityInfo.packageName, uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            }
            activity.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(activity, R.string.toast_no_opener, Toast.LENGTH_SHORT).show();
        }
    }

    /** 调用系统安装器安装 APK。 */
    public void install(File file, Activity activity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity, R.string.toast_need_install_permission, Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
            return;
        }

        try {
            // Android 7.0+ 必须用 FileProvider；5.x/6.x 系统安装器仍使用 file://
            Uri uri = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    ? FileProvider.getUriForFile(context,
                    context.getPackageName() + ".fileprovider", file)
                    : Uri.fromFile(file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                for (ResolveInfo info : activity.getPackageManager()
                        .queryIntentActivities(intent, 0)) {
                    activity.grantUriPermission(info.activityInfo.packageName, uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            }
            activity.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(activity, R.string.toast_no_installer, Toast.LENGTH_SHORT).show();
        }
    }
}
