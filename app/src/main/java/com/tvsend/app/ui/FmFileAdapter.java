package com.tvsend.app.ui;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.tvsend.app.R;
import com.tvsend.app.model.FmFile;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 文件列表页适配器：当贝式图标关联 + 图片/APK 缩略图预览 */
public final class FmFileAdapter extends BaseAdapter {
    private static final int MAX_CACHE = 64;
    private static final int THUMB_PIXELS = 256;
    private static final Map<String, Object> thumbCache =
            new LinkedHashMap<String, Object>(MAX_CACHE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
                    return size() > MAX_CACHE;
                }
            };
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final Context context;
    private final List<FmFile> files;
    private final int apkIconPx;
    private final float cardRadiusPx;
    private final float density;
    private int cardHeightPx = -1;
    private int selected = 0;
    private boolean multiSelect = false;

    public FmFileAdapter(Context context, List<FmFile> files) {
        this.context = context;
        this.files = files;
        this.density = context.getResources().getDisplayMetrics().density;
        this.apkIconPx = Math.round(50 * this.density);
        this.cardRadiusPx = 8 * this.density;
    }

    /** 按屏幕可用高度动态设置卡片高度（像素），保证 3 行刚好填满且不露第 4 行 */
    public void setCardHeight(int px) {
        if (cardHeightPx != px) {
            cardHeightPx = px;
            notifyDataSetChanged();
        }
    }

    /** 测量文件名一行实际占用高度（含上下边距），供 3 行高度分配使用 */
    public int measureNameAreaHeight() {
        View v = LayoutInflater.from(context).inflate(R.layout.fm_item_file, null);
        TextView name = v.findViewById(R.id.fmFileName);
        name.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int h = name.getMeasuredHeight();
        ViewGroup.LayoutParams lp = name.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            h += ((ViewGroup.MarginLayoutParams) lp).topMargin
                    + ((ViewGroup.MarginLayoutParams) lp).bottomMargin;
        }
        return h;
    }

    public void setSelected(int position) {
        selected = position;
        notifyDataSetChanged();
    }

    /** 只更新选中索引，不触发 GridView 全量重绑定（方向键高频移动时避免卡顿） */
    public void setSelectedQuiet(int position) {
        selected = position;
    }

    /** 局部刷新可见子项的焦点白框，不重新绑定数据、不重复提交缩略图任务 */
    public void refreshSelection(android.widget.AbsListView grid) {
        int count = grid.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = grid.getChildAt(i);
            if (child == null) {
                continue;
            }
            Object tag = child.getTag();
            if (tag instanceof ViewHolder) {
                int pos = grid.getPositionForView(child);
                ((ViewHolder) tag).border.setVisibility(pos == selected ? View.VISIBLE : View.GONE);
            }
        }
    }

    public int getSelected() {
        return selected;
    }

    public void setMultiSelect(boolean multiSelect) {
        this.multiSelect = multiSelect;
        notifyDataSetChanged();
    }

    public boolean isMultiSelect() {
        return multiSelect;
    }

    @Override
    public int getCount() {
        return files.size();
    }

    @Override
    public Object getItem(int position) {
        return files.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    /** 当贝助手的文件类型图标关联 */
    private static int iconFor(FmFile file) {
        switch (file.getKind()) {
            case FmFile.KIND_FOLDER:
                return R.drawable.fm_ic_folder;
            case FmFile.KIND_APK:
                return R.drawable.fm_ic_apk;
            case FmFile.KIND_VIDEO:
                return R.drawable.fm_ic_video;
            case FmFile.KIND_IMAGE:
                return R.drawable.fm_ic_image;
            case FmFile.KIND_MUSIC:
                return R.drawable.fm_ic_music;
            default:
                return R.drawable.fm_ic_other;
        }
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        final ViewHolder holder;
        if (view == null) {
            view = LayoutInflater.from(context).inflate(R.layout.fm_item_file, parent, false);
            holder = new ViewHolder();
            holder.card = view.findViewById(R.id.fmFileCard);
            holder.thumb = view.findViewById(R.id.fmFileThumb);
            holder.icon = view.findViewById(R.id.fmFileIcon);
            holder.name = view.findViewById(R.id.fmFileName);
            holder.border = view.findViewById(R.id.fmFileFocusBorder);
            holder.check = view.findViewById(R.id.fmFileCheck);
            holder.normalParams = holder.icon.getLayoutParams();
            final float radius = cardRadiusPx;
            // 仅裁切缩略图自身，避免裁掉卡片焦点白框
            holder.thumb.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
                }
            });
            holder.thumb.setClipToOutline(true);
            view.setTag(holder);
        } else {
            holder = (ViewHolder) view.getTag();
        }
        if (cardHeightPx > 0) {
            ViewGroup.LayoutParams cardLp = holder.card.getLayoutParams();
            if (cardLp.height != cardHeightPx) {
                cardLp.height = cardHeightPx;
                holder.card.setLayoutParams(cardLp);
            }
        }
        final FmFile file = files.get(position);
        holder.name.setText(file.getName());
        // 焦点白框在顶层，缩略图不会遮住；文件名在背景外，永远完整显示
        holder.border.setVisibility(position == selected ? View.VISIBLE : View.GONE);
        // 多选模式下所有卡片右上角显示方框勾选标记（未选半透明底+蓝边框、已选蓝底白勾）
        holder.check.setVisibility(multiSelect ? View.VISIBLE : View.GONE);
        holder.check.setBackgroundResource(
                file.isChecked() ? R.drawable.fm_ic_check : R.drawable.fm_bg_check_unchecked);

        // 默认显示分类图标：drawable-nodpi 的 1:1 PNG 按卡片高度相对 1080p 基准等比缩放，
        // 避免低分辨率下溢出卡片、高分辨率下图标过小
        holder.icon.setVisibility(View.VISIBLE);
        holder.icon.setImageResource(iconFor(file));
        Drawable iconDrawable = holder.icon.getDrawable();
        float iconScale = (cardHeightPx > 0 ? cardHeightPx : Math.round(100 * density)) / 200f;
        if (iconDrawable != null && iconDrawable.getIntrinsicWidth() > 0
                && iconDrawable.getIntrinsicHeight() > 0) {
            int w = Math.round(iconDrawable.getIntrinsicWidth() * iconScale);
            int h = Math.round(iconDrawable.getIntrinsicHeight() * iconScale);
            holder.icon.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
        } else {
            holder.icon.setLayoutParams(holder.normalParams);
        }
        holder.thumb.setVisibility(View.GONE);

        final int kind = file.getKind();
        if (kind == FmFile.KIND_IMAGE || kind == FmFile.KIND_APK || kind == FmFile.KIND_VIDEO) {
            final File f = file.getFile();
            final String key = f.getAbsolutePath() + "|" + kind + "|" + f.length();
            holder.boundKey = key;
            Object cached;
            synchronized (thumbCache) {
                cached = thumbCache.get(key);
            }
            if (cached != null) {
                applyThumb(holder, cached, key);
            } else {
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        // 快速滚动时跳过已失效的绑定，避免过期任务占满解码队列
                        if (!key.equals(holder.boundKey)) {
                            return;
                        }
                        final Object result = loadThumb(f, kind);
                        if (result == null || !key.equals(holder.boundKey)) {
                            return;
                        }
                        synchronized (thumbCache) {
                            thumbCache.put(key, result);
                        }
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                applyThumb(holder, result, key);
                            }
                        });
                    }
                });
            }
        } else {
            holder.boundKey = "";
        }
        return view;
    }

    private void applyThumb(ViewHolder holder, Object result, String key) {
        if (!key.equals(holder.boundKey)) {
            return;
        }
        if (result instanceof Bitmap) {
            holder.icon.setVisibility(View.GONE);
            holder.thumb.setImageBitmap((Bitmap) result);
            holder.thumb.setVisibility(View.VISIBLE);
        } else if (result instanceof Drawable) {
            holder.thumb.setVisibility(View.GONE);
            holder.icon.setVisibility(View.VISIBLE);
            holder.icon.setLayoutParams(
                    new FrameLayout.LayoutParams(apkIconPx, apkIconPx, Gravity.CENTER));
            holder.icon.setImageDrawable((Drawable) result);
        }
    }

    /** 后台解码：图片生成缩略图，视频抽首帧，APK 读取应用图标；失败返回 null 回退分类图标 */
    private Object loadThumb(File file, int kind) {
        if (!file.isFile()) {
            return null;
        }
        if (kind == FmFile.KIND_IMAGE) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int sample = 1;
            while (bounds.outWidth / sample > THUMB_PIXELS
                    || bounds.outHeight / sample > THUMB_PIXELS) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            try {
                return BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            } catch (OutOfMemoryError e) {
                return null;
            }
        }
        if (kind == FmFile.KIND_VIDEO) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(file.getAbsolutePath());
                Bitmap frame = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (frame == null) {
                    frame = retriever.getFrameAtTime();
                }
                return frame != null ? scaleToThumb(frame) : null;
            } catch (Exception e) {
                return null;
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }
        }
        if (kind == FmFile.KIND_APK) {
            try {
                PackageManager pm = context.getPackageManager();
                PackageInfo info = pm.getPackageArchiveInfo(file.getAbsolutePath(), 0);
                if (info == null || info.applicationInfo == null) {
                    return null;
                }
                ApplicationInfo app = info.applicationInfo;
                app.sourceDir = file.getAbsolutePath();
                app.publicSourceDir = file.getAbsolutePath();
                Drawable icon = app.loadIcon(pm);
                return icon != null ? icon.getCurrent() : null;
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    /** 把解码出的原尺寸帧缩到缩略图上限，避免大分辨率视频占满缓存 */
    private static Bitmap scaleToThumb(Bitmap src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }
        int sample = 1;
        while (w / sample > THUMB_PIXELS || h / sample > THUMB_PIXELS) {
            sample *= 2;
        }
        if (sample <= 1) {
            return src;
        }
        Bitmap scaled = Bitmap.createScaledBitmap(
                src, Math.max(1, w / sample), Math.max(1, h / sample), false);
        if (scaled != src) {
            src.recycle();
        }
        return scaled;
    }

    private static final class ViewHolder {
        FrameLayout card;
        ImageView thumb;
        ImageView icon;
        TextView name;
        View border;
        View check;
        ViewGroup.LayoutParams normalParams;
        String boundKey = "";
    }
}
