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

import java.util.ArrayList;
import java.util.List;

/** 操作菜单适配器 */
public final class FmMenuAdapter extends BaseAdapter {
    private final Context context;
    private final List<Integer> actions = new ArrayList<>();
    private int selected = 0;

    public FmMenuAdapter(Context context) {
        this.context = context;
    }

    public void setActions(List<Integer> actions) {
        this.actions.clear();
        this.actions.addAll(actions);
        notifyDataSetChanged();
    }

    public void setSelected(int position) {
        selected = position;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return actions.size();
    }

    @Override
    public Object getItem(int position) {
        return actions.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    private static int labelFor(int action) {
        switch (action) {
            case 1:
                return R.string.fm_menu_copy;
            case 2:
                return R.string.fm_menu_cut;
            case 3:
                return R.string.fm_menu_delete;
            case 4:
                return R.string.fm_menu_multi;
            case 5:
                return R.string.fm_menu_new;
            case 6:
                return R.string.fm_menu_rename;
            case 7:
                return R.string.fm_menu_rescan;
            case 8:
                return R.string.fm_menu_paste;
            case 9:
                return R.string.fm_menu_selectall;
            case 10:
                return R.string.fm_menu_exitmulti;
            case 11:
                return R.string.fm_menu_deselectall;
            default:
                return R.string.fm_menu_copy;
        }
    }

    private static int iconFor(int action) {
        switch (action) {
            case 2:
                return R.drawable.fm_ic_menu_cut;
            case 3:
                return R.drawable.fm_ic_menu_delete;
            case 4:
                return R.drawable.fm_ic_menu_multi;
            case 5:
                return R.drawable.fm_ic_menu_new;
            case 6:
                return R.drawable.fm_ic_menu_rename;
            case 7:
                return R.drawable.fm_ic_menu_rescan;
            case 8:
                return R.drawable.fm_ic_menu_paste;
            case 9:
                return R.drawable.fm_ic_menu_selectall;
            case 10:
                return R.drawable.fm_ic_menu_exitmulti;
            case 11:
                return R.drawable.fm_ic_menu_selectall;
            case 1:
            default:
                return R.drawable.fm_ic_menu_copy;
        }
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        ViewHolder holder;
        if (view == null) {
            view = LayoutInflater.from(context).inflate(R.layout.fm_item_menu, parent, false);
            holder = new ViewHolder();
            holder.item = view.findViewById(R.id.fmMenuItem);
            holder.icon = view.findViewById(R.id.fmMenuIcon);
            holder.label = view.findViewById(R.id.fmMenuLabel);
            view.setTag(holder);
        } else {
            holder = (ViewHolder) view.getTag();
        }
        int action = actions.get(position);
        holder.label.setText(labelFor(action));
        holder.icon.setImageResource(iconFor(action));
        holder.item.setBackgroundResource(
                position == selected ? R.drawable.fm_bg_menu_selected : R.drawable.fm_bg_menu_item);
        return view;
    }

    private static final class ViewHolder {
        LinearLayout item;
        ImageView icon;
        TextView label;
    }
}
