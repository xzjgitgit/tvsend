package com.tvsend.app.model;

import android.graphics.drawable.Drawable;

import java.io.File;

/**
 * 已上传的一个 APK 文件及其安装状态。
 */
public final class UploadedFile {

    private final File file;
    private final String packageName;
    private final int versionCode;
    private final boolean installed;
    private final Drawable icon;

    public UploadedFile(File file, String packageName, int versionCode, boolean installed, Drawable icon) {
        this.file = file;
        this.packageName = packageName;
        this.versionCode = versionCode;
        this.installed = installed;
        this.icon = icon;
    }

    public File getFile() {
        return file;
    }

    public String getName() {
        return file.getName();
    }

    public long getSize() {
        return file.length();
    }

    public long getLastModified() {
        return file.lastModified();
    }

    public String getPackageName() {
        return packageName;
    }

    public int getVersionCode() {
        return versionCode;
    }

    public boolean isInstalled() {
        return installed;
    }

    /** 是否为 APK 安装包（非 APK 文件不显示安装状态）。 */
    public boolean isApk() {
        return getName().toLowerCase(java.util.Locale.ROOT).endsWith(".apk");
    }

    public Drawable getIcon() {
        return icon;
    }
}
