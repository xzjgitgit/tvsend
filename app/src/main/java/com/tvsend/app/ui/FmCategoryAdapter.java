package com.tvsend.app.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.tvsend.app.R;
import com.tvsend.app.util.FileManagerUtil;

/** 分类选择页右侧 2x2 分类卡适配器 */
public final class FmCategoryAdapter extends BaseAdapter {
    private final Context context;
    private final int[] counts = new int[4];
    private int selected = -1;

    public FmCategoryAdapter(Context context) {
        this.context = context;
    }

    public void setCounts(int apk, int video, int image, int music) {
        counts[0] = apk;
        counts[1] = video;
        counts[2] = image;
        counts[3] = music;
        notifyDataSetChanged();
    }

    public void setSelected(int position) {
        selected = position;
        notifyDataSetChanged();
    }

    public int getSelected() {
        return selected;
    }

    /** 网格位置换算成分类常量 */
    public static int categoryAt(int position) {
        switch (position) {
            case 0:
                return FileManagerUtil.CAT_APK;
            case 1:
                return FileManagerUtil.CAT_VIDEO;
            case 2:
                return FileManagerUtil.CAT_IMAGE;
            case 3:
                return FileManagerUtil.CAT_MUSIC;
            default:
                return FileManagerUtil.CAT_ALL;
        }
    }

    @Override
    public int getCount() {
        return 4;
    }

    @Override
    public Object getItem(int position) {
        return position;
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        ViewHolder holder;
        if (view == null) {
            view = LayoutInflater.from(context).inflate(R.layout.fm_item_category, parent, false);
            holder = new ViewHolder();
            holder.item = view.findViewById(R.id.fmCatItem);
            holder.icon = view.findViewById(R.id.fmCatIcon);
            holder.name = view.findViewById(R.id.fmCatName);
            holder.count = view.findViewById(R.id.fmCatCount);
            view.setTag(holder);
        } else {
            holder = (ViewHolder) view.getTag();
        }
        switch (position) {
            case 0:
                holder.name.setText(R.string.fm_cat_apk);
                holder.count.setText(context.getString(R.string.fm_cat_count_apk, counts[0]));
                holder.icon.setImageResource(R.drawable.fm_ic_apk);
                break;
            case 1:
                holder.name.setText(R.string.fm_cat_video);
                holder.count.setText(context.getString(R.string.fm_cat_count_video, counts[1]));
                holder.icon.setImageResource(R.drawable.fm_ic_video);
                break;
            case 2:
                holder.name.setText(R.string.fm_cat_image);
                holder.count.setText(context.getString(R.string.fm_cat_count_image, counts[2]));
                holder.icon.setImageResource(R.drawable.fm_ic_image);
                break;
            default:
                holder.name.setText(R.string.fm_cat_music);
                holder.count.setText(context.getString(R.string.fm_cat_count_music, counts[3]));
                holder.icon.setImageResource(R.drawable.fm_ic_music);
                break;
        }
        holder.item.setBackgroundResource(
                position == selected ? R.drawable.fm_focus_glow : R.drawable.fm_bg_card_normal);
        return view;
    }

    private static final class ViewHolder {
        LinearLayout item;
        ImageView icon;
        TextView name;
        TextView count;
    }
}
