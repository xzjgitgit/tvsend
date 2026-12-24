package com.tvsend.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.tvsend.app.R;
import com.tvsend.app.model.UploadedFile;
import com.tvsend.app.server.UploadServer;
import com.tvsend.app.util.DialogImeUtil;
import com.tvsend.app.util.FileRepository;
import com.tvsend.app.util.NetworkUtil;
import com.tvsend.app.util.QrCodeUtil;

import java.io.File;
import java.util.List;

/**
 * 电视端主界面：上半部分二维码与局域网地址，下半部分已上传文件列表。
 */
public final class MainActivity extends Activity
        implements UploadServer.Callback, FileAdapter.Listener {

    private static final int PORT = 9527;
    private static final int QR_SIZE = 512;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private FileRepository repository;
    private UploadServer server;
    private FileAdapter adapter;
    private TextView emptyText;
    private Button deleteAllButton;
    private Button fileManagerButton;
    private boolean focusFirstOnResume = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        repository = new FileRepository(this);
        ImageView qrImage = findViewById(R.id.qrImage);
        TextView ipText = findViewById(R.id.ipText);
        TextView pathText = findViewById(R.id.pathText);
        emptyText = findViewById(R.id.emptyText);
        deleteAllButton = findViewById(R.id.deleteAllButton);
        fileManagerButton = findViewById(R.id.fileManagerButton);
        RecyclerView recyclerView = findViewById(R.id.fileList);

        String uploadPath = repository.getUploadDir().getAbsolutePath();
        pathText.setText(breakable(getString(R.string.upload_path_hint, uploadPath)));

        String ip = NetworkUtil.getLanIp(this);
        if (ip == null) {
            ipText.setText(R.string.toast_no_network);
            Toast.makeText(this, R.string.toast_no_network, Toast.LENGTH_LONG).show();
        } else {
            String url = "http://" + ip + ":" + PORT + "/";
            ipText.setText(breakable(url));
            Bitmap qr = QrCodeUtil.generate(url, QR_SIZE);
            if (qr != null) {
                qrImage.setImageBitmap(qr);
            }
        }

        adapter = new FileAdapter(this);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setItemAnimator(null);
        recyclerView.setFocusable(false);
        recyclerView.setAdapter(adapter);

        deleteAllButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showConfirmDialog(
                        R.string.confirm_delete_all_title,
                        getString(R.string.confirm_delete_all_message),
                        new Runnable() {
                            @Override
                            public void run() {
                                int count = repository.deleteAll();
                                refreshFiles();
                                Toast.makeText(MainActivity.this,
                                        getString(R.string.toast_deleted, count),
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
            }
        });

        // 从“删除所有文件”按钮按“下”进入列表时，焦点直接落到第一行的“打开”按钮
        deleteAllButton.setNextFocusDownId(R.id.openButton);

        // 文件管理入口
        fileManagerButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FileManagerActivity.class));
            }
        });

        server = new UploadServer(repository.getUploadDir(), this);
        if (!server.start(PORT)) {
            Toast.makeText(this, R.string.server_failed, Toast.LENGTH_LONG).show();
        }

        refreshFiles();
        focusFirstOpenButton(recyclerView);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 上传 APK 会调起系统安装器，返回后再次把焦点落到最新上传文件的“打开”按钮
        if (focusFirstOnResume) {
            focusFirstOnResume = false;
            focusFirstOpenButton(findViewById(R.id.fileList));
        }
    }

    @Override
    protected void onDestroy() {
        if (server != null) {
            server.stop();
        }
        super.onDestroy();
    }

    @Override
    public void onUploaded(String name, File file) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                refreshFiles();
                focusFirstOnResume = true;
                focusFirstOpenButton(findViewById(R.id.fileList));
                Toast.makeText(MainActivity.this,
                        getString(R.string.toast_uploaded, name),
                        Toast.LENGTH_SHORT).show();
                // 仅 APK 自动调起安装器；其他类型只保存，等用户点“打开”再按类型打开
                if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
                    repository.install(file, MainActivity.this);
                }
            }
        });
    }

    @Override
    public void onError(String message) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onFilesChanged() {
        // 浏览器端删除文件后由 HTTP 工作线程回调，切回主线程刷新列表
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                refreshFiles();
            }
        });
    }

    @Override
    public void onOpen(UploadedFile item) {
        repository.open(item, this);
    }

    @Override
    public void onDelete(UploadedFile item) {
        showConfirmDialog(R.string.confirm_delete_one_title,
                getString(R.string.confirm_delete_one_message, item.getName()),
                new Runnable() {
                    @Override
                    public void run() {
                        boolean deleted = repository.delete(item.getFile());
                        refreshFiles();
                        Toast.makeText(MainActivity.this, deleted
                                        ? getString(R.string.toast_deleted, 1)
                                        : getString(R.string.toast_delete_failed),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    /** 删除确认弹窗，默认聚焦“取消”，避免遥控器误删。 */
    private void showConfirmDialog(int titleRes, String message, final Runnable onConfirm) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setMessage(message)
                .setNegativeButton(R.string.confirm_cancel, null)
                .setPositiveButton(R.string.confirm_delete,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) {
                                onConfirm.run();
                            }
                        })
                .show();
        DialogImeUtil.attachDismissCleanup(dialog, getWindow().getDecorView());
        Button cancelButton = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
        if (cancelButton != null) {
            cancelButton.requestFocus();
        }
    }

    /** 在分隔符后插入零宽空格，保证长路径 / 地址在窄屏中能折行完整显示。 */
    private static String breakable(String text) {
        return text.replace("/", "/\u200B")
                .replace(":", ":\u200B")
                .replace(".", ".\u200B");
    }

    private void refreshFiles() {
        List<UploadedFile> files = repository.list();
        adapter.submit(files);
        emptyText.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** 聚焦到列表第一项（最新上传文件）的“打开”按钮；等布局完成后再取首项，避免聚焦到旧行。 */
    private void focusFirstOpenButton(final RecyclerView recyclerView) {
        if (recyclerView == null) {
            return;
        }
        recyclerView.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        if (tryFocusFirstOpenButton(recyclerView)) {
                            recyclerView.getViewTreeObserver()
                                    .removeOnGlobalLayoutListener(this);
                        }
                    }
                });
    }

    private static boolean tryFocusFirstOpenButton(RecyclerView recyclerView) {
        if (recyclerView.getChildCount() == 0) {
            return false;
        }
        View first = recyclerView.getChildAt(0);
        View openButton = first != null ? first.findViewById(R.id.openButton) : null;
        if (openButton == null) {
            return false;
        }
        recyclerView.clearFocus();
        openButton.setFocusableInTouchMode(true);
        if (!openButton.requestFocus()) {
            openButton.requestFocusFromTouch();
        }
        return true;
    }
}
