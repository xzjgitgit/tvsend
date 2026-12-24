package com.tvsend.app.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.tvsend.app.R;
import com.tvsend.app.model.FmDevice;

import java.util.List;

/** 设备选择页适配器 */
public final class FmDeviceAdapter extends BaseAdapter {
    private final Context context;
    private final List<FmDevice> devices;
    private int selected = 0;

    public FmDeviceAdapter(Context context, List<FmDevice> devices) {
        this.context = context;
        this.devices = devices;
    }

    public void setSelected(int position) {
        selected = position;
        notifyDataSetChanged();
    }

    public int getSelected() {
        return selected;
    }

    @Override
    public int getCount() {
        return devices.size();
    }

    @Override
    public Object getItem(int position) {
        return devices.get(position);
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
            view = LayoutInflater.from(context).inflate(R.layout.fm_item_device, parent, false);
            holder = new ViewHolder();
            holder.item = view.findViewById(R.id.fmDeviceItem);
            holder.border = view.findViewById(R.id.fmDeviceBorder);
            holder.icon = view.findViewById(R.id.fmDeviceIcon);
            holder.name = view.findViewById(R.id.fmDeviceName);
            holder.capacity = view.findViewById(R.id.fmDeviceCapacity);
            view.setTag(holder);
        } else {
            holder = (ViewHolder) view.getTag();
        }
        FmDevice device = devices.get(position);
        holder.name.setText(device.getName());
        holder.capacity.setText(device.capacityText());
        int icon = device.getType() == FmDevice.TYPE_INTERNAL ? R.drawable.fm_ic_disk : R.drawable.fm_ic_usb;
        holder.icon.setImageResource(icon);
        boolean isSel = position == selected;
        holder.item.setBackgroundResource(
                isSel ? R.drawable.fm_focus_fill : R.drawable.fm_bg_card_normal);
        holder.border.setVisibility(isSel ? View.VISIBLE : View.GONE);
        return view;
    }

    private static final class ViewHolder {
        FrameLayout item;
        View border;
        ImageView icon;
        TextView name;
        TextView capacity;
    }
}
