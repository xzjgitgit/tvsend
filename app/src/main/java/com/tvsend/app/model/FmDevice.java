package com.tvsend.app.model;

import java.io.File;

/** 文件管理器中的一个存储设备：本地磁盘 / logofs / U盘 */
public final class FmDevice {
    /** 设备类型 */
    public static final int TYPE_INTERNAL = 0;
    public static final int TYPE_LOGOFS = 1;
    public static final int TYPE_USB = 2;

    private final String name;
    private final File root;
    private final int type;
    private long totalBytes;
    private long freeBytes;

    // 分类数量缓存（异步统计后填入，避免进页面时全盘扫描卡顿）
    public int countAll = -1;
    public int countApk = -1;
    public int countVideo = -1;
    public int countImage = -1;
    public int countMusic = -1;
    public boolean countsReady = false;

    public FmDevice(String name, File root, int type) {
        this.name = name;
        this.root = root;
        this.type = type;
    }

    public String getName() {
        return name;
    }

    public File getRoot() {
        return root;
    }

    public int getType() {
        return type;
    }

    public long getTotalBytes() {
        return totalBytes;
    }

    public void setTotalBytes(long totalBytes) {
        this.totalBytes = totalBytes;
    }

    public long getFreeBytes() {
        return freeBytes;
    }

    public void setFreeBytes(long freeBytes) {
        this.freeBytes = freeBytes;
    }

    /** 容量描述，如 "7.127G可用/共11.685G" */
    public String capacityText() {
        return formatSize(freeBytes) + "可用/共" + formatSize(totalBytes);
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) {
            return bytes + "B";
        }
        if (bytes < 1024L * 1024) {
            return String.format(java.util.Locale.ROOT, "%.3fKB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(java.util.Locale.ROOT, "%.3fMB", bytes / (1024.0 * 1024));
        }
        return String.format(java.util.Locale.ROOT, "%.3fG", bytes / (1024.0 * 1024 * 1024));
    }
}
