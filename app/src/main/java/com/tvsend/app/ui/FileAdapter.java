package com.tvsend.app.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.tvsend.app.R;
import com.tvsend.app.model.UploadedFile;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 已上传 APK 列表，按钮可聚焦以支持遥控器操作。 */
public final class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {

    public interface Listener {
        void onOpen(UploadedFile item);

        void onDelete(UploadedFile item);
    }

    private final List<UploadedFile> items = new ArrayList<>();
    private final Listener listener;
    private final SimpleDateFormat dateFormat =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    public FileAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<UploadedFile> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_uploaded_file, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        UploadedFile item = items.get(position);
        Context context = holder.itemView.getContext();

        holder.icon.setImageDrawable(item.getIcon());
        holder.name.setText(item.getName());
        String status;
        if (item.isApk()) {
            status = context.getString(item.isInstalled()
                    ? R.string.installed : R.string.not_installed);
        } else {
            status = fileType(item.getName());
        }
        holder.meta.setText(context.getString(R.string.file_meta,
                formatSize(item.getSize()),
                dateFormat.format(item.getLastModified()),
                status));

        holder.open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onOpen(item);
            }
        });
        holder.delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onDelete(item);
            }
        });

        View.OnFocusChangeListener focus = new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                holder.card.setSelected(hasFocus);
            }
        };
        holder.open.setOnFocusChangeListener(focus);
        holder.delete.setOnFocusChangeListener(focus);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private String formatSize(long size) {
        if (size < 1024) {
            return size + " B";
        }
        if (size < 1024 * 1024) {
            return String.format(Locale.getDefault(), "%.1f KB", size / 1024f);
        }
        return String.format(Locale.getDefault(), "%.1f MB", size / 1048576f);
    }

    /** 非 APK 文件显示扩展名，如“JPG 文件”。 */
    private String fileType(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 && dot < name.length() - 1
                ? name.substring(dot + 1).toUpperCase(Locale.getDefault()) : "文件";
        return ext + " 文件";
    }

    static final class ViewHolder extends RecyclerView.ViewHolder {
        private final LinearLayout card;
        private final ImageView icon;
        private final TextView name;
        private final TextView meta;
        private final Button open;
        private final Button delete;

        ViewHolder(View view) {
            super(view);
            card = view.findViewById(R.id.card);
            icon = view.findViewById(R.id.icon);
            name = view.findViewById(R.id.nameText);
            meta = view.findViewById(R.id.metaText);
            open = view.findViewById(R.id.openButton);
            delete = view.findViewById(R.id.deleteButton);
        }
    }
}
