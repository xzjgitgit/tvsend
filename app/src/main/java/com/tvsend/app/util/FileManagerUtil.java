package com.tvsend.app.util;

import android.os.StatFs;

import com.tvsend.app.model.FmDevice;
import com.tvsend.app.model.FmFile;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 文件管理器数据源：设备扫描、目录列举、分类过滤、文件操作、容量统计 */
public final class FileManagerUtil {

    private FileManagerUtil() {
    }

    /** 分类常量，与界面 tab 一一对应 */
    public static final int CAT_ALL = 0;
    public static final int CAT_APK = 1;
    public static final int CAT_VIDEO = 2;
    public static final int CAT_IMAGE = 3;
    public static final int CAT_MUSIC = 4;

    /**
     * 扫描所有存储设备：
     * 1) 本地磁盘（主外置存储）
     * 2) logofs（读取 /proc/mounts 中 vfat 挂载点）
     * 3) U盘（/mnt/usb 下的挂载子目录，vfat/exfat）
     */
    public static List<FmDevice> scanDevices() {
        List<FmDevice> devices = new ArrayList<>();

        // 本地磁盘
        File internal = new File("/storage/sdcard");
        if (!internal.exists() || !internal.isDirectory()) {
            internal = new File("/mnt/sdcard");
        }
        if (!internal.exists()) {
            internal = android.os.Environment.getExternalStorageDirectory();
        }
        FmDevice internalDev = new FmDevice("本地磁盘", internal, FmDevice.TYPE_INTERNAL);
        fillCapacity(internalDev);
        devices.add(internalDev);

        // 从 /proc/mounts 解析 vfat/fuse 挂载点，识别 logofs 和 U盘
        List<String[]> mounts = readVfatMounts();
        for (String[] m : mounts) {
            String src = m[0];
            String mountPoint = m[1];
            File dir = new File(mountPoint);
            if (!dir.isDirectory()) {
                continue;
            }
            boolean isLogofs = src.contains("logofs") || mountPoint.equals("/logofs");
            boolean isUsb = mountPoint.startsWith("/mnt/usb/")
                    || mountPoint.startsWith("/storage/") && !mountPoint.equals("/storage/sdcard")
                    || mountPoint.startsWith("/mnt/media_rw/");
            if (isLogofs && !hasDevice(devices, mountPoint)) {
                FmDevice dev = new FmDevice("logofs", dir, FmDevice.TYPE_LOGOFS);
                fillCapacity(dev);
                devices.add(dev);
            } else if (isUsb && !hasDevice(devices, mountPoint)) {
                String name = new File(mountPoint).getName();
                FmDevice dev = new FmDevice(name, dir, FmDevice.TYPE_USB);
                fillCapacity(dev);
                devices.add(dev);
            }
        }

        // 兜底：直接枚举 /mnt/usb 下的子目录（某些系统 /proc/mounts 读不到）
        File usbRoot = new File("/mnt/usb");
        File[] usbChildren = usbRoot.listFiles();
        if (usbChildren != null) {
            for (File child : usbChildren) {
                if (child.isDirectory() && !hasDevice(devices, child.getAbsolutePath())) {
                    FmDevice dev = new FmDevice(child.getName(), child, FmDevice.TYPE_USB);
                    fillCapacity(dev);
                    devices.add(dev);
                }
            }
        }
        return devices;
    }

    private static boolean hasDevice(List<FmDevice> devices, String path) {
        for (FmDevice d : devices) {
            if (d.getRoot().getAbsolutePath().equals(path)) {
                return true;
            }
        }
        return false;
    }

    /** 读取 /proc/mounts 中 vfat/exfat/fuse/fuseblk 类型的挂载点 */
    private static List<String[]> readVfatMounts() {
        List<String[]> result = new ArrayList<>();
        try {
            BufferedReader reader = new BufferedReader(new FileReader("/proc/mounts"));
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(" ");
                if (parts.length < 3) {
                    continue;
                }
                String fstype = parts[2].toLowerCase(java.util.Locale.ROOT);
                if (fstype.equals("vfat") || fstype.equals("exfat")
                        || fstype.equals("fuse") || fstype.equals("fuseblk")
                        || fstype.equals("ntfs")) {
                    result.add(new String[]{parts[0], parts[1]});
                }
            }
            reader.close();
        } catch (Exception ignored) {
        }
        return result;
    }

    /** 刷新设备容量（文件操作后调用，保证容量条与设备页即时更新） */
    public static void fillCapacity(FmDevice device) {
        try {
            StatFs stat = new StatFs(device.getRoot().getAbsolutePath());
            long total = stat.getBlockCountLong() * stat.getBlockSizeLong();
            long avail = stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
            device.setTotalBytes(total);
            device.setFreeBytes(avail);
        } catch (Exception e) {
            device.setTotalBytes(0);
            device.setFreeBytes(0);
        }
    }

    /** 列出目录下的文件夹和文件，文件夹优先、名称排序 */
    public static List<FmFile> listDir(File dir) {
        List<FmFile> result = new ArrayList<>();
        File[] children = dir.listFiles();
        if (children == null) {
            return result;
        }
        for (File f : children) {
            result.add(new FmFile(f, FmFile.kindOf(f)));
        }
        Collections.sort(result, new Comparator<FmFile>() {
            @Override
            public int compare(FmFile a, FmFile b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        return result;
    }

    /** 分类统计结果：一次遍历同时得到总数与四类数量 */
    public static final class CategoryCounts {
        public int all;
        public int apk;
        public int video;
        public int image;
        public int music;
    }

    /**
     * 单次递归遍历，同时统计总数与四个分类数量。
     * 相比对每个分类各做一次全盘扫描，快 4~5 倍。
     */
    public static CategoryCounts countAllCategories(File root) {
        CategoryCounts c = new CategoryCounts();
        countAllRecursive(root, c, 0);
        return c;
    }

    private static void countAllRecursive(File dir, CategoryCounts c, int depth) {
        if (depth > 12 || c.all > 100000) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File f : children) {
            if (f.isDirectory()) {
                countAllRecursive(f, c, depth + 1);
            } else {
                c.all++;
                switch (FmFile.kindOf(f)) {
                    case FmFile.KIND_APK:
                        c.apk++;
                        break;
                    case FmFile.KIND_VIDEO:
                        c.video++;
                        break;
                    case FmFile.KIND_IMAGE:
                        c.image++;
                        break;
                    case FmFile.KIND_MUSIC:
                        c.music++;
                        break;
                    default:
                        break;
                }
            }
        }
    }

    /** 列出某个分类下的所有文件（递归，最多 12 层） */
    public static List<FmFile> listCategory(File root, int category) {
        List<FmFile> result = new ArrayList<>();
        listCategoryRecursive(root, category, result, 0);
        return result;
    }

    private static void listCategoryRecursive(File dir, int category, List<FmFile> result, int depth) {
        if (depth > 12 || result.size() > 5000) {
            return;
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File f : children) {
            if (f.isDirectory()) {
                listCategoryRecursive(f, category, result, depth + 1);
            } else if (matchesCategory(FmFile.kindOf(f), category)) {
                result.add(new FmFile(f, FmFile.kindOf(f)));
            }
        }
    }

    private static boolean matchesCategory(int kind, int category) {
        switch (category) {
            case CAT_APK:
                return kind == FmFile.KIND_APK;
            case CAT_VIDEO:
                return kind == FmFile.KIND_VIDEO;
            case CAT_IMAGE:
                return kind == FmFile.KIND_IMAGE;
            case CAT_MUSIC:
                return kind == FmFile.KIND_MUSIC;
            default:
                return true;
        }
    }

    /** 统计设备已用容量 */
    public static long usedBytes(FmDevice device) {
        long total = device.getTotalBytes();
        long free = device.getFreeBytes();
        return total > free ? total - free : 0;
    }

    public static boolean delete(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    delete(child);
                }
            }
        }
        return file.delete();
    }

    public static boolean copy(File src, File destDir) {
        if (src.isDirectory()) {
            File target = new File(destDir, src.getName());
            if (!target.exists() && !target.mkdirs()) {
                return false;
            }
            File[] children = src.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!copy(child, target)) {
                        return false;
                    }
                }
            }
            return true;
        }
        try {
            java.io.InputStream in = new java.io.FileInputStream(src);
            File target = new File(destDir, src.getName());
            java.io.OutputStream out = new java.io.FileOutputStream(target);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            in.close();
            out.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean move(File src, File destDir) {
        File target = new File(destDir, src.getName());
        if (src.renameTo(target)) {
            return true;
        }
        return copy(src, destDir) && delete(src);
    }

    public static boolean rename(File src, String newName) {
        File target = new File(src.getParentFile(), newName);
        return src.renameTo(target);
    }
}
