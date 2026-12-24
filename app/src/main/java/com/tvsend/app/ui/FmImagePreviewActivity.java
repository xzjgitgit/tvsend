package com.tvsend.app.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.tvsend.app.R;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 内置图片预览页：左右键在当前列表的图片间切换，返回键回到文件列表。
 * 大图后台采样解码 + 小容量 LRU 缓存，快速翻页时跳过过期任务。
 */
public final class FmImagePreviewActivity extends Activity {
    public static final String EXTRA_PATHS = "fm_preview_paths";
    public static final String EXTRA_INDEX = "fm_preview_index";

    private static final int MAX_CACHE = 4;
    private static final int MAX_PIXELS = 1920;
    private static final Map<String, Bitmap> thumbCache =
            new LinkedHashMap<String, Bitmap>(MAX_CACHE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_CACHE;
                }
            };
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private List<String> paths;
    private int index;
    private TextView nameText;
    private TextView pagerText;
    private ImageView imageView;
    private TextView emptyText;
    private volatile String boundKey = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ArrayList<String> extra = getIntent().getStringArrayListExtra(EXTRA_PATHS);
        if (extra == null || extra.isEmpty()) {
            finish();
            return;
        }
        paths = extra;
        index = getIntent().getIntExtra(EXTRA_INDEX, 0);
        if (index < 0) {
            index = 0;
        } else if (index >= paths.size()) {
            index = paths.size() - 1;
        }
        setContentView(R.layout.activity_fm_image_preview);
        nameText = findViewById(R.id.fmPreviewName);
        pagerText = findViewById(R.id.fmPreviewPager);
        imageView = findViewById(R.id.fmPreviewImage);
        emptyText = findViewById(R.id.fmPreviewEmpty);
        showCurrent();
    }

    private void showCurrent() {
        final String path = paths.get(index);
        final File file = new File(path);
        nameText.setText(file.getName());
        pagerText.setText(getString(R.string.fm_pager, index + 1, paths.size()));
        final String key = path + "|" + file.length();
        boundKey = key;
        Bitmap cached;
        synchronized (thumbCache) {
            cached = thumbCache.get(key);
        }
        if (cached != null) {
            apply(cached, key);
            return;
        }
        imageView.setImageBitmap(null);
        emptyText.setVisibility(View.GONE);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                if (!key.equals(boundKey)) {
                    return;
                }
                final Bitmap bitmap = decode(path);
                if (!key.equals(boundKey)) {
                    if (bitmap != null) {
                        bitmap.recycle();
                    }
                    return;
                }
                if (bitmap != null) {
                    synchronized (thumbCache) {
                        thumbCache.put(key, bitmap);
                    }
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        apply(bitmap, key);
                    }
                });
            }
        });
    }

    private void apply(Bitmap bitmap, String key) {
        if (!key.equals(boundKey)) {
            return;
        }
        if (bitmap != null) {
            emptyText.setVisibility(View.GONE);
            imageView.setImageBitmap(bitmap);
        } else {
            imageView.setImageBitmap(null);
            emptyText.setVisibility(View.VISIBLE);
        }
    }

    /** 按屏幕尺寸采样解码，避免大图占满内存 */
    private static Bitmap decode(String path) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }
        int sample = 1;
        while (bounds.outWidth / sample > MAX_PIXELS
                || bounds.outHeight / sample > MAX_PIXELS) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeFile(path, opts);
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return super.dispatchKeyEvent(event);
        }
        int keyCode = event.getKeyCode();
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (index > 0) {
                index--;
                showCurrent();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (index < paths.size() - 1) {
                index++;
                showCurrent();
            }
            return true;
        }
        // 上下/OK/菜单在预览页不做操作，避免误触文件管理菜单或系统焦点
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_MENU) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
