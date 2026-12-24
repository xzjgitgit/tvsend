package com.tvsend.app.model;

import java.io.File;

/** 文件管理器列表中的一个条目（文件夹或文件） */
public final class FmFile {
    public static final int KIND_FOLDER = 0;
    public static final int KIND_APK = 1;
    public static final int KIND_VIDEO = 2;
    public static final int KIND_IMAGE = 3;
    public static final int KIND_MUSIC = 4;
    public static final int KIND_OTHER = 5;

    private final File file;
    private final int kind;
    private boolean checked;

    public FmFile(File file, int kind) {
        this.file = file;
        this.kind = kind;
    }

    public File getFile() {
        return file;
    }

    public String getName() {
        return file.getName();
    }

    public int getKind() {
        return kind;
    }

    public boolean isDirectory() {
        return kind == KIND_FOLDER;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    /** 根据扩展名判断文件类型 */
    public static int kindOf(File file) {
        if (file.isDirectory()) {
            return KIND_FOLDER;
        }
        String name = file.getName().toLowerCase(java.util.Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return KIND_OTHER;
        }
        String ext = name.substring(dot + 1);
        if (ext.equals("apk")) {
            return KIND_APK;
        }
        if (ext.equals("mp4") || ext.equals("mkv") || ext.equals("avi") || ext.equals("mov")
                || ext.equals("rmvb") || ext.equals("rm") || ext.equals("flv") || ext.equals("wmv")
                || ext.equals("mpg") || ext.equals("mpeg") || ext.equals("ts") || ext.equals("m4v")
                || ext.equals("3gp") || ext.equals("webm")) {
            return KIND_VIDEO;
        }
        if (ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png") || ext.equals("gif")
                || ext.equals("bmp") || ext.equals("webp")) {
            return KIND_IMAGE;
        }
        if (ext.equals("mp3") || ext.equals("wav") || ext.equals("flac") || ext.equals("aac")
                || ext.equals("m4a") || ext.equals("ogg") || ext.equals("wma")) {
            return KIND_MUSIC;
        }
        return KIND_OTHER;
    }
}
