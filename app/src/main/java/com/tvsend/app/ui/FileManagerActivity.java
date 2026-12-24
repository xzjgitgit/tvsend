package com.tvsend.app.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.tvsend.app.R;
import com.tvsend.app.model.FmDevice;
import com.tvsend.app.model.FmFile;
import com.tvsend.app.util.DialogImeUtil;
import com.tvsend.app.util.FileManagerUtil;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 文件管理器：1:1 复刻当贝助手。
 * 页面层级：设备选择 → 分类选择 → 文件列表（可逐级下钻）。
 * 所有按键由本页通过 dispatchKeyEvent 自行接管（这台电视会在 onKeyDown 之前拦截按键）。
 */
public final class FileManagerActivity extends Activity {

    private static final int PAGE_DEVICES = 0;
    private static final int PAGE_CATEGORY = 1;
    private static final int PAGE_LIST = 2;

    private static final int COLUMNS_LIST = 4;
    /** 列表页固定显示 3 行，与当贝助手一致 */
    private static final int VISIBLE_ROWS = 3;

    // 页面视图
    private View fmRoot;
    private View pageDevices;
    private View pageCategory;
    private View pageList;
    private View menuOverlay;
    private GridView deviceGrid;
    private GridView catGrid;
    private LinearLayout catAll;
    private GridView fileGrid;
    private TextView deviceCountText;
    private TextView catTitleText;
    private TextView catFileCountText;
    private TextView catAllCapacityText;
    private TextView usedText;
    private TextView totalText;
    private View capacityFill;
    private TextView listTitleText;
    private TextView listPagerText;
    private TextView listEmptyText;

    // 适配器
    private FmDeviceAdapter deviceAdapter;
    private FmCategoryAdapter catAdapter;
    private FmFileAdapter fileAdapter;

    // 数据
    private List<FmDevice> devices;
    private List<FmFile> files;
    private FmDevice currentDevice;
    /** 当前设备根目录：进入分类/列表一律以它为准，避免引用到上一个设备 */
    private File currentRoot;
    private int currentCategory = FileManagerUtil.CAT_ALL;
    private File currentDir;

    // 焦点位置
    private int deviceSel = 0;
    private int catSel = -1; // -1 表示"全部文件"大卡，0..3 表示右侧分类卡
    private int listSel = 0;
    /** 当前视窗首行索引（始终为 COLUMNS_LIST 的整数倍，自主维护，不依赖 GridView 极限滚动值） */
    private int listFirst = 0;
    /** 导航序号：进入新目录时自增，用于让旧目录挂起的定位回调失效 */
    private int navToken = 0;

    // 多选 / 剪贴板
    private boolean multiSelect = false;
    private final List<File> clipboard = new ArrayList<>();
    private boolean clipboardCut = false;

    // 页面返回栈
    private final List<PageState> backStack = new ArrayList<>();

    // 菜单
    private boolean menuOpen = false;
    private int menuSel = 0;
    private final List<Integer> menuActions = new ArrayList<>();
    private ListView menuList;
    private FmMenuAdapter menuAdapter;

    // 多选退出确认弹窗
    private Dialog exitMultiDialog;
    private int exitMultiSel = 0;
    private TextView exitMultiOk;
    private TextView exitMultiCancel;

    // 新建 / 重命名输入框弹窗
    private AlertDialog nameDialog;
    private EditText nameInput;
    private boolean nameCreateFolder = false;
    private String nameOriginal = "";
    private boolean renameTargetIsDir = false;
    /** 第一次返回只收起软键盘、保留弹窗与输入光标；第二次返回才关闭弹窗 */
    private boolean nameKeyboardHidden = false;

    private static final int ACT_COPY = 1;
    private static final int ACT_CUT = 2;
    private static final int ACT_DELETE = 3;
    private static final int ACT_MULTI = 4;
    private static final int ACT_NEW = 5;
    private static final int ACT_RENAME = 6;
    private static final int ACT_RESCAN = 7;
    private static final int ACT_PASTE = 8;
    private static final int ACT_SELECTALL = 9;
    private static final int ACT_EXITMULTI = 10;
    private static final int ACT_DESELECTALL = 11;

    private int currentPage = PAGE_DEVICES;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_file_manager);

        fmRoot = findViewById(R.id.fmRoot);
        pageDevices = findViewById(R.id.fmPageDevices);
        pageCategory = findViewById(R.id.fmPageCategory);
        pageList = findViewById(R.id.fmPageList);
        menuOverlay = findViewById(R.id.fmMenuOverlay);
        deviceGrid = findViewById(R.id.fmDeviceGrid);
        catGrid = findViewById(R.id.fmCatGrid);
        catAll = findViewById(R.id.fmCatAll);
        fileGrid = findViewById(R.id.fmFileGrid);
        deviceCountText = findViewById(R.id.fmDeviceCount);
        catTitleText = findViewById(R.id.fmCatTitle);
        catFileCountText = findViewById(R.id.fmCatFileCount);
        catAllCapacityText = findViewById(R.id.fmCatAllCapacity);
        usedText = findViewById(R.id.fmUsedText);
        totalText = findViewById(R.id.fmTotalText);
        capacityFill = findViewById(R.id.fmCapacityFill);
        listTitleText = findViewById(R.id.fmListTitle);
        listPagerText = findViewById(R.id.fmListPager);
        listEmptyText = findViewById(R.id.fmListEmpty);
        menuList = findViewById(R.id.fmMenuGrid);

        devices = FileManagerUtil.scanDevices();
        deviceAdapter = new FmDeviceAdapter(this, devices);
        deviceGrid.setAdapter(deviceAdapter);
        preloadAllCounts();

        catAdapter = new FmCategoryAdapter(this);
        catGrid.setAdapter(catAdapter);

        files = new ArrayList<>();
        fileAdapter = new FmFileAdapter(this, files);
        fileGrid.setAdapter(fileAdapter);
        applyFileGridMetrics();

        menuAdapter = new FmMenuAdapter(this);
        menuList.setAdapter(menuAdapter);

        // 点击/触摸兜底（遥控器主要靠 dispatchKeyEvent）
        deviceGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                deviceSel = position;
                openDevice(position);
            }
        });
        catGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                catSel = position;
                openCategory(FmCategoryAdapter.categoryAt(position));
            }
        });
        fileGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                listSel = position;
                activateFile(position);
            }
        });
        menuList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                menuSel = position;
                runMenuAction(position);
            }
        });
        catAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catSel = -1;
                openCategory(FileManagerUtil.CAT_ALL);
            }
        });

        showPage(PAGE_DEVICES);
        refreshDevices();
    }

    // ---------------- 页面切换 ----------------

    private void showPage(int page) {
        if (menuOpen) {
            closeMenu();
        }
        currentPage = page;
        pageDevices.setVisibility(page == PAGE_DEVICES ? View.VISIBLE : View.GONE);
        pageCategory.setVisibility(page == PAGE_CATEGORY ? View.VISIBLE : View.GONE);
        pageList.setVisibility(page == PAGE_LIST ? View.VISIBLE : View.GONE);
        if (page == PAGE_LIST) {
            applyFileGridMetrics();
        }
        restorePageFocus();
    }

    private void restorePageFocus() {
        DialogImeUtil.restoreFocus(fmRoot);
    }

    private void refreshDevices() {
        deviceCountText.setText(getString(R.string.fm_device_count, devices.size()));
        applyDeviceGridColumns();
        deviceAdapter.setSelected(deviceSel);
    }

    /** 设备卡片按 3 列基准保持同样大小，列数随设备数量变化并整体水平居中，
     *  这样 2 个或 3 个设备时都不会靠左偏排。 */
    private void applyDeviceGridColumns() {
        final int cols = Math.max(1, Math.min(3, devices.size()));
        deviceGrid.setNumColumns(cols);
        deviceGrid.setStretchMode(GridView.NO_STRETCH);
        deviceGrid.post(new Runnable() {
            @Override
            public void run() {
                float density = getResources().getDisplayMetrics().density;
                int spacing = (int) (48 * density + 0.5f);
                int pad = (int) (96 * density + 0.5f);
                int avail = deviceGrid.getWidth() - pad * 2;
                int cardWidth = (avail - spacing * 2) / 3;
                if (cardWidth <= 0) {
                    return;
                }
                int rowWidth = cols * cardWidth + spacing * (cols - 1);
                int sidePad = Math.max(0, (deviceGrid.getWidth() - rowWidth) / 2);
                deviceGrid.setPadding(sidePad, deviceGrid.getPaddingTop(),
                        sidePad, deviceGrid.getPaddingBottom());
                deviceGrid.setColumnWidth(cardWidth);
                deviceAdapter.notifyDataSetChanged();
            }
        });
    }

    /** 按文件列表 GridView 的实际可用高度动态分配 3 行卡片高度与行距，
     *  使任意分辨率/density 下都恰好显示 3 行，第 4 行不露边，图标与文字完整。 */
    private void applyFileGridMetrics() {
        fileGrid.post(new Runnable() {
            @Override
            public void run() {
                int avail = fileGrid.getHeight()
                        - fileGrid.getPaddingTop() - fileGrid.getPaddingBottom();
                if (avail <= 0) {
                    return;
                }
                float density = getResources().getDisplayMetrics().density;
                int gap = Math.round(avail * 0.052f);
                int minGap = Math.round(12 * density);
                int maxGap = Math.round(36 * density);
                gap = Math.max(minGap, Math.min(maxGap, gap));
                int nameH = fileAdapter.measureNameAreaHeight();
                int cardH = (avail - (VISIBLE_ROWS - 1) * gap - VISIBLE_ROWS * nameH)
                        / VISIBLE_ROWS;
                int minCardH = Math.round(72 * density);
                if (cardH < minCardH) {
                    cardH = minCardH;
                    gap = Math.max(minGap,
                            (avail - VISIBLE_ROWS * (cardH + nameH)) / (VISIBLE_ROWS - 1));
                }
                fileGrid.setVerticalSpacing(gap);
                fileAdapter.setCardHeight(cardH);
            }
        });
    }

    private void openDevice(int position) {
        if (position < 0 || position >= devices.size()) {
            return;
        }
        pushState();
        currentDevice = devices.get(position);
        currentRoot = currentDevice.getRoot();
        currentCategory = FileManagerUtil.CAT_ALL;
        currentDir = currentRoot;
        catSel = -1;
        // 先立即显示页面（用缓存数量，没有则显示占位），再异步统计，避免全盘扫描卡住界面
        prepareCategory();
        showPage(PAGE_CATEGORY);
        loadCountsAsync(currentDevice);
    }

    /**
     * 启动时后台预统计所有设备，保证点进任意设备分类页时数量已是该设备自己的数据，
     * 而不是显示 0 或上一个设备的残留。
     */
    private void preloadAllCounts() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                for (FmDevice d : devices) {
                    countDevice(d);
                }
            }
        }, "fm-count-all").start();
    }

    /** 同步统计单个设备（后台线程调用） */
    private static void countDevice(FmDevice device) {
        if (device == null || device.countsReady) {
            return;
        }
        FileManagerUtil.CategoryCounts c = FileManagerUtil.countAllCategories(device.getRoot());
        device.countAll = c.all;
        device.countApk = c.apk;
        device.countVideo = c.video;
        device.countImage = c.image;
        device.countMusic = c.music;
        device.countsReady = true;
    }

    /** 后台单次遍历统计设备分类数量，完成后刷新分类页 */
    private void loadCountsAsync(final FmDevice device) {
        if (device == null || device.countsReady) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                countDevice(device);
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        // 统计完成后按当前页面即时刷新计数与容量
                        if (currentDevice == device) {
                            if (currentPage == PAGE_CATEGORY) {
                                prepareCategory();
                            } else if (currentPage == PAGE_DEVICES) {
                                deviceAdapter.notifyDataSetChanged();
                            }
                        }
                    }
                });
            }
        }, "fm-count").start();
    }

    /** 文件内容变更后失效统计缓存并刷新容量，后台重算以保证分类页/设备页计数即时生效 */
    private void invalidateCounts() {
        for (FmDevice d : devices) {
            FileManagerUtil.fillCapacity(d);
            d.countsReady = false;
        }
        if (currentDevice != null) {
            loadCountsAsync(currentDevice);
        }
    }

    private void prepareCategory() {
        if (currentDevice == null) {
            return;
        }
        catTitleText.setText(currentDevice.getName());
        long total = currentDevice.getTotalBytes();
        long free = currentDevice.getFreeBytes();
        long used = FileManagerUtil.usedBytes(currentDevice);
        // 用缓存的统计数量（异步任务完成后填入），未就绪时显示占位，绝不在此同步扫描全盘
        catFileCountText.setText(getString(R.string.fm_file_count,
                currentDevice.countsReady ? currentDevice.countAll : 0));
        catAllCapacityText.setText(currentDevice.capacityText());
        usedText.setText(getString(R.string.fm_used, FmDevice.formatSize(used)));
        totalText.setText(getString(R.string.fm_total, FmDevice.formatSize(total)));
        if (capacityFill.getLayoutParams() instanceof RelativeLayout.LayoutParams) {
            int pct = total > 0 ? (int) (used * 100 / total) : 0;
            ((RelativeLayout.LayoutParams) capacityFill.getLayoutParams())
                    .width = dpToPx(820) * pct / 100;
            capacityFill.setLayoutParams(capacityFill.getLayoutParams());
        }
        catAdapter.setCounts(
                currentDevice.countsReady ? currentDevice.countApk : 0,
                currentDevice.countsReady ? currentDevice.countVideo : 0,
                currentDevice.countsReady ? currentDevice.countImage : 0,
                currentDevice.countsReady ? currentDevice.countMusic : 0);
        catAdapter.setSelected(catSel);
        applyCatAllHighlight();
    }

    private void openCategory(int category) {
        pushState();
        final int token = ++navToken;
        currentCategory = category;
        // 统一使用进入设备时锁定的根目录，绝不按"当前设备对象"临时取，避免串到别的设备
        File root = currentRoot != null ? currentRoot
                : (currentDevice != null ? currentDevice.getRoot() : currentDir);
        currentDir = root;
        files.clear();
        if (category == FileManagerUtil.CAT_ALL) {
            files.addAll(FileManagerUtil.listDir(root));
        } else {
            files.addAll(FileManagerUtil.listCategory(root, category));
        }
        listSel = 0;
        refreshList();
        showPage(PAGE_LIST);
        // 重新进入列表时强制滚回顶部，否则沿用上次的滚动位置导致第一个文件高亮不可见
        fileGrid.post(new Runnable() {
            @Override
            public void run() {
                if (token != navToken) {
                    return;
                }
                listFirst = 0;
                fileGrid.setSelectionFromTop(0, 0);
                fileAdapter.setSelected(0);
            }
        });
    }

    private void openFolder(File folder) {
        pushState();
        final int token = ++navToken;
        currentDir = folder;
        currentCategory = FileManagerUtil.CAT_ALL;
        files.clear();
        files.addAll(FileManagerUtil.listDir(currentDir));
        listSel = 0;
        refreshList();
        showPage(PAGE_LIST);
        fileGrid.post(new Runnable() {
            @Override
            public void run() {
                if (token != navToken) {
                    return;
                }
                listFirst = 0;
                fileGrid.setSelectionFromTop(0, 0);
                fileAdapter.setSelected(0);
            }
        });
    }

    private void refreshList() {
        fileAdapter.setSelected(listSel);
        fileAdapter.setMultiSelect(multiSelect);
        // 标题前缀带设备名，任何时候都能明确当前显示的是哪个设备的内容
        String devPrefix = currentDevice != null ? currentDevice.getName() + " · " : "";
        if (currentCategory == FileManagerUtil.CAT_ALL) {
            listTitleText.setText(devPrefix + getString(R.string.fm_title_folder));
        } else {
            String catName;
            switch (currentCategory) {
                case FileManagerUtil.CAT_APK:
                    catName = getString(R.string.fm_cat_apk);
                    break;
                case FileManagerUtil.CAT_VIDEO:
                    catName = getString(R.string.fm_cat_video);
                    break;
                case FileManagerUtil.CAT_IMAGE:
                    catName = getString(R.string.fm_cat_image);
                    break;
                default:
                    catName = getString(R.string.fm_cat_music);
                    break;
            }
            listTitleText.setText(devPrefix + catName);
        }
        listPagerText.setText(getString(R.string.fm_pager, files.isEmpty() ? 0 : listSel + 1, files.size()));
        listEmptyText.setVisibility(files.isEmpty() ? View.VISIBLE : View.GONE);
        fileGrid.setVisibility(files.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---------------- 返回栈 ----------------

    private static final class PageState {
        int page;
        FmDevice device;
        File root;
        int category;
        File dir;
        int deviceSel;
        int catSel;
        int listSel;
        int listFirst;
    }

    private void pushState() {
        PageState s = new PageState();
        s.page = currentPage;
        s.device = currentDevice;
        s.root = currentRoot;
        s.category = currentCategory;
        s.dir = currentDir;
        s.deviceSel = deviceSel;
        s.catSel = catSel;
        s.listSel = listSel;
        s.listFirst = listFirst;
        backStack.add(s);
    }

    private void popState() {
        if (backStack.isEmpty()) {
            finish();
            return;
        }
        PageState s = backStack.remove(backStack.size() - 1);
        // 使进入目录时挂起的定位回调失效，避免返回后被它重置到第一行
        navToken++;
        currentDevice = s.device;
        currentRoot = s.root;
        currentCategory = s.category;
        currentDir = s.dir;
        deviceSel = s.deviceSel;
        catSel = s.catSel;
        listSel = s.listSel;
        listFirst = s.listFirst;
        showPage(s.page);
        if (s.page == PAGE_DEVICES) {
            refreshDevices();
        } else if (s.page == PAGE_CATEGORY) {
            prepareCategory();
            if (currentDevice != null) {
                loadCountsAsync(currentDevice);
            }
        } else {
            reloadCurrentDir();
        }
    }

    private void reloadCurrentDir() {
        files.clear();
        if (currentDir != null) {
            if (currentCategory == FileManagerUtil.CAT_ALL) {
                files.addAll(FileManagerUtil.listDir(currentDir));
            } else {
                files.addAll(FileManagerUtil.listCategory(currentDir, currentCategory));
            }
        }
        if (listSel >= files.size()) {
            listSel = Math.max(0, files.size() - 1);
        }
        // 同步视窗首行，确保刷新/返回后焦点落在完整显示的 3 行内
        int columns = COLUMNS_LIST;
        int lastRowStart = ((Math.max(1, files.size()) - 1) / columns) * columns;
        int maxFirst = Math.max(0, lastRowStart - (VISIBLE_ROWS - 1) * columns);
        if (listFirst > maxFirst) {
            listFirst = maxFirst;
        }
        int selRow = listSel / columns;
        int firstRow = listFirst / columns;
        if (selRow < firstRow) {
            listFirst = selRow * columns;
        } else if (selRow > firstRow + VISIBLE_ROWS - 1) {
            listFirst = Math.max(0, (selRow - VISIBLE_ROWS + 1) * columns);
        }
        refreshList();
        restoreListPosition();
    }

    /** 在 Adapter 重绘与 GridView 布局稳定之后恢复进入前的 3 行滚动位置与焦点白框。
     *  notifyDataSetChanged / setVerticalSpacing 会触发重新布局，故先 post 到队列尾部定位，
     *  再 post 一次兜底，避免返回目录时位置被重置到第一行、白框落在视窗外。 */
    private void restoreListPosition() {
        if (files.isEmpty()) {
            return;
        }
        final int first = Math.max(0, listFirst);
        fileGrid.post(new Runnable() {
            @Override
            public void run() {
                fileGrid.setSelectionFromTop(first, 0);
                applyListSelection();
                fileGrid.post(new Runnable() {
                    @Override
                    public void run() {
                        fileGrid.setSelectionFromTop(first, 0);
                        applyListSelection();
                    }
                });
            }
        });
    }

    private void navigateUp() {
        if (menuOpen) {
            closeMenu();
            return;
        }
        if (multiSelect) {
            showExitMultiDialog();
            return;
        }
        if (currentPage == PAGE_DEVICES) {
            finish();
        } else {
            popState();
        }
    }

    /** 当贝式退出多选确认弹窗：确定仅退出多选留在当前页，取消保留多选 */
    private void showExitMultiDialog() {
        if (exitMultiDialog != null && exitMultiDialog.isShowing()) {
            return;
        }
        exitMultiDialog = new Dialog(this, R.style.FmConfirmDialog);
        exitMultiDialog.setContentView(R.layout.fm_dialog_exit_multi);
        exitMultiDialog.setCancelable(false);
        exitMultiOk = exitMultiDialog.findViewById(R.id.fmExitOk);
        exitMultiCancel = exitMultiDialog.findViewById(R.id.fmExitCancel);
        exitMultiOk.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitMultiMode();
                exitMultiDialog.dismiss();
            }
        });
        exitMultiCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitMultiDialog.dismiss();
            }
        });
        exitMultiDialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override
            public boolean onKey(DialogInterface dialog, int keyCode, KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    return handleExitMultiKey(keyCode);
                }
                return true; // UP 也消费，避免穿透到页面导航
            }
        });
        exitMultiDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                exitMultiDialog = null;
                DialogImeUtil.restoreFocusAndClearIme(fmRoot);
            }
        });
        exitMultiSel = 0;
        updateExitMultiFocus();
        if (exitMultiDialog.getWindow() != null) {
            WindowManager.LayoutParams lp = exitMultiDialog.getWindow().getAttributes();
            lp.gravity = android.view.Gravity.CENTER;
            lp.width = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.6f;
            lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND;
            exitMultiDialog.getWindow().setAttributes(lp);
        }
        exitMultiDialog.show();
    }

    private boolean handleExitMultiKey(int keyCode) {
        if (exitMultiDialog == null || !exitMultiDialog.isShowing()) {
            return false;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            exitMultiDialog.dismiss();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            exitMultiSel = 1 - exitMultiSel;
            updateExitMultiFocus();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (exitMultiSel == 0) {
                exitMultiMode();
            }
            exitMultiDialog.dismiss();
            return true;
        }
        return true;
    }

    private void updateExitMultiFocus() {
        exitMultiOk.setBackgroundColor(exitMultiSel == 0 ? 0xFF2177DE : 0xFF25376B);
        exitMultiCancel.setBackgroundColor(exitMultiSel == 1 ? 0xFF2177DE : 0xFF25376B);
    }

    private void exitMultiMode() {
        multiSelect = false;
        for (FmFile f : files) {
            f.setChecked(false);
        }
        refreshList();
        Toast.makeText(this, R.string.fm_toast_exitmulti, Toast.LENGTH_SHORT).show();
    }

    // ---------------- 文件操作 ----------------

    private void activateFile(int position) {
        if (position < 0 || position >= files.size()) {
            return;
        }
        FmFile item = files.get(position);
        if (multiSelect) {
            item.setChecked(!item.isChecked());
            fileAdapter.notifyDataSetChanged();
            return;
        }
        if (item.isDirectory()) {
            openFolder(item.getFile());
        } else {
            openFile(item.getFile());
        }
    }

    @Override
    protected void onDestroy() {
        if (exitMultiDialog != null && exitMultiDialog.isShowing()) {
            exitMultiDialog.dismiss();
        }
        exitMultiDialog = null;
        if (nameDialog != null) {
            DialogImeUtil.hideKeyboard(nameInput);
            nameDialog.dismiss();
        }
        nameDialog = null;
        nameInput = null;
        super.onDestroy();
    }

    /** 重命名弹窗的返回键统一入口：软键盘显示时第一次返回只收键盘、保留弹窗与光标；
     *  软键盘已收起时再按返回则关闭弹窗。三处按键入口都走这里，避免重复消费。 */
    private void handleNameDialogBack() {
        if (nameDialog == null || !nameDialog.isShowing()) {
            return;
        }
        if (nameKeyboardHidden) {
            closeNameDialog();
        } else {
            dismissNameKeyboardKeepDialog();
        }
    }

    /** 第一次返回只收起软键盘，弹窗保留且光标仍停在输入框，便于继续修改内容 */
    private void dismissNameKeyboardKeepDialog() {
        if (nameDialog == null || !nameDialog.isShowing()) {
            return;
        }
        nameKeyboardHidden = true;
        final EditText input = nameInput;
        if (input != null) {
            DialogImeUtil.hideKeyboard(input);
            input.post(new Runnable() {
                @Override
                public void run() {
                    input.requestFocus();
                    input.setSelection(input.getText().length());
                }
            });
        }
    }

    /** 统一关闭重命名弹窗：收起键盘并销毁弹窗，随后把焦点切回主窗口 */
    private void closeNameDialog() {
        boolean alreadyHidden = nameKeyboardHidden;
        nameKeyboardHidden = false;
        if (!alreadyHidden) {
            DialogImeUtil.hideKeyboard(nameInput);
        }
        if (nameDialog != null) {
            nameDialog.dismiss();
        }
        DialogImeUtil.restoreFocusAndClearIme(fmRoot);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从图片预览页/外部应用返回后恢复原来的 3 行滚动位置和焦点
        if (currentPage == PAGE_LIST && !files.isEmpty()) {
            restoreListPosition();
        }
    }

    private void openFile(File file) {
        int kind = FmFile.kindOf(file);
        if (kind == FmFile.KIND_IMAGE) {
            openImagePreview(file);
            return;
        }
        if (kind == FmFile.KIND_OTHER) {
            // 未知类型不用 *&#47;* 通配，避免弹出全是无关应用的系统选择器
            Toast.makeText(this, R.string.toast_no_opener, Toast.LENGTH_SHORT).show();
            return;
        }
        openFileExternal(file);
    }

    /** 内置图片预览：预览队列取当前列表中的所有图片，退出后回到原位置 */
    private void openImagePreview(File file) {
        ArrayList<String> paths = new ArrayList<>();
        int current = -1;
        String target = file.getAbsolutePath();
        for (FmFile f : files) {
            if (f.getKind() == FmFile.KIND_IMAGE) {
                if (f.getFile().getAbsolutePath().equals(target)) {
                    current = paths.size();
                }
                paths.add(f.getFile().getAbsolutePath());
            }
        }
        if (current < 0) {
            openFileExternal(file);
            return;
        }
        Intent intent = new Intent(this, FmImagePreviewActivity.class);
        intent.putStringArrayListExtra(FmImagePreviewActivity.EXTRA_PATHS, paths);
        intent.putExtra(FmImagePreviewActivity.EXTRA_INDEX, current);
        startActivity(intent);
    }

    private void openFileExternal(File file) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, guessMime(file));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (intent.resolveActivity(getPackageManager()) == null) {
                Toast.makeText(this, R.string.toast_no_opener, Toast.LENGTH_SHORT).show();
                return;
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, R.string.toast_no_opener, Toast.LENGTH_SHORT).show();
        }
    }

    /** MIME 与 FmFile.kindOf 的扩展名分类保持一致，避免部分格式退化成 *&#47;* 导致关联失败 */
    private static String guessMime(File file) {
        switch (FmFile.kindOf(file)) {
            case FmFile.KIND_APK:
                return "application/vnd.android.package-archive";
            case FmFile.KIND_VIDEO:
                return "video/*";
            case FmFile.KIND_IMAGE:
                return "image/*";
            case FmFile.KIND_MUSIC:
                return "audio/*";
            default:
                return "*/*";
        }
    }

    private List<File> targetFiles() {
        List<File> result = new ArrayList<>();
        if (multiSelect) {
            for (FmFile f : files) {
                if (f.isChecked()) {
                    result.add(f.getFile());
                }
            }
        } else if (listSel >= 0 && listSel < files.size()) {
            result.add(files.get(listSel).getFile());
        }
        return result;
    }

    // ---------------- 菜单 ----------------

    private int checkedCount() {
        int count = 0;
        for (FmFile f : files) {
            if (f.isChecked()) {
                count++;
            }
        }
        return count;
    }

    private boolean allSelected() {
        return !files.isEmpty() && checkedCount() == files.size();
    }

    /** 当贝式菜单：仅文件列表页可用，粘贴置顶，多选时为随勾选数量变化的二级弹窗 */
    private void showMenu() {
        if (currentPage != PAGE_LIST || menuOpen) {
            return;
        }
        menuActions.clear();
        boolean realDir = currentPage == PAGE_LIST
                && currentCategory == FileManagerUtil.CAT_ALL;
        boolean pasteAvailable = !clipboard.isEmpty() && realDir;
        if (multiSelect) {
            // 未勾选任何文件时只提供全选/退出全选；勾选后才出现复制/剪切/删除
            if (checkedCount() > 0) {
                if (pasteAvailable) {
                    menuActions.add(ACT_PASTE);
                }
                menuActions.add(ACT_COPY);
                menuActions.add(ACT_CUT);
                menuActions.add(ACT_DELETE);
            }
            menuActions.add(allSelected() ? ACT_DESELECTALL : ACT_SELECTALL);
            menuActions.add(ACT_EXITMULTI);
        } else {
            if (pasteAvailable) {
                menuActions.add(ACT_PASTE);
            }
            menuActions.add(ACT_COPY);
            menuActions.add(ACT_CUT);
            menuActions.add(ACT_DELETE);
            menuActions.add(ACT_MULTI);
            if (realDir) {
                menuActions.add(ACT_NEW);
            }
            menuActions.add(ACT_RENAME);
            menuActions.add(ACT_RESCAN);
        }
        menuSel = 0;
        menuAdapter.setActions(menuActions);
        menuAdapter.setSelected(menuSel);
        menuOverlay.setVisibility(View.VISIBLE);
        menuOpen = true;
    }

    private void closeMenu() {
        menuOverlay.setVisibility(View.GONE);
        menuOpen = false;
    }

    private void moveMenu(int delta) {
        if (menuActions.isEmpty()) {
            return;
        }
        int next = menuSel + delta;
        if (next < 0) {
            next = 0;
        }
        if (next >= menuActions.size()) {
            next = menuActions.size() - 1;
        }
        if (next == menuSel) {
            return;
        }
        menuSel = next;
        menuAdapter.setSelected(menuSel);
        menuList.setSelection(menuSel);
    }

    private void runMenuAction(int index) {
        if (currentPage != PAGE_LIST || index < 0 || index >= menuActions.size()) {
            return;
        }
        int action = menuActions.get(index);
        closeMenu();
        switch (action) {
            case ACT_COPY:
                doCopy(false);
                break;
            case ACT_CUT:
                doCopy(true);
                break;
            case ACT_PASTE:
                doPaste();
                break;
            case ACT_DELETE:
                doDelete();
                break;
            case ACT_MULTI:
                multiSelect = true;
                for (FmFile f : files) {
                    f.setChecked(false);
                }
                refreshList();
                Toast.makeText(this, R.string.fm_toast_multi, Toast.LENGTH_SHORT).show();
                break;
            case ACT_EXITMULTI:
                exitMultiMode();
                break;
            case ACT_SELECTALL:
                for (FmFile f : files) {
                    f.setChecked(true);
                }
                fileAdapter.notifyDataSetChanged();
                break;
            case ACT_DESELECTALL:
                for (FmFile f : files) {
                    f.setChecked(false);
                }
                fileAdapter.notifyDataSetChanged();
                break;
            case ACT_NEW:
                promptName(true);
                break;
            case ACT_RENAME:
                promptName(false);
                break;
            case ACT_RESCAN:
                if (currentPage == PAGE_DEVICES) {
                    devices = FileManagerUtil.scanDevices();
                    deviceAdapter = new FmDeviceAdapter(this, devices);
                    deviceGrid.setAdapter(deviceAdapter);
                    deviceSel = 0;
                    refreshDevices();
                    preloadAllCounts();
                } else if (currentPage == PAGE_CATEGORY) {
                    invalidateCounts();
                    prepareCategory();
                } else {
                    invalidateCounts();
                    reloadCurrentDir();
                }
                Toast.makeText(this, R.string.fm_toast_rescan, Toast.LENGTH_SHORT).show();
                break;
            default:
                break;
        }
    }

    private void doCopy(boolean cut) {
        List<File> targets = targetFiles();
        if (targets.isEmpty()) {
            Toast.makeText(this, R.string.fm_toast_select_first, Toast.LENGTH_SHORT).show();
            return;
        }
        clipboard.clear();
        clipboard.addAll(targets);
        clipboardCut = cut;
        Toast.makeText(this, cut ? R.string.fm_toast_cut : R.string.fm_toast_copied, Toast.LENGTH_SHORT).show();
    }

    private void doPaste() {
        if (clipboard.isEmpty() || currentDir == null) {
            Toast.makeText(this, R.string.fm_toast_nothing_to_paste, Toast.LENGTH_SHORT).show();
            return;
        }
        final List<File> sources = new ArrayList<File>(clipboard);
        final File dest = currentDir;
        final boolean cut = clipboardCut;
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = true;
                for (File src : sources) {
                    boolean r = cut
                            ? FileManagerUtil.move(src, dest)
                            : FileManagerUtil.copy(src, dest);
                    if (!r) {
                        ok = false;
                    }
                }
                final boolean result = ok;
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (cut) {
                            clipboard.clear();
                            clipboardCut = false;
                        }
                        Toast.makeText(FileManagerActivity.this,
                                result ? R.string.fm_toast_pasted : R.string.fm_toast_paste_fail,
                                Toast.LENGTH_SHORT).show();
                        invalidateCounts();
                        reloadCurrentDir();
                    }
                });
            }
        }, "fm-paste").start();
    }

    private void doDelete() {
        final List<File> targets = targetFiles();
        if (targets.isEmpty()) {
            Toast.makeText(this, R.string.fm_toast_select_first, Toast.LENGTH_SHORT).show();
            return;
        }
        Dialog deleteDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.fm_menu_delete)
                .setMessage(getString(R.string.fm_confirm_delete, targets.size()))
                .setNegativeButton(R.string.confirm_cancel, null)
                .setPositiveButton(R.string.confirm_delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                boolean ok = true;
                                for (File f : targets) {
                                    if (!FileManagerUtil.delete(f)) {
                                        ok = false;
                                    }
                                }
                                final boolean result = ok;
                                mainHandler.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        Toast.makeText(FileManagerActivity.this,
                                                result ? R.string.fm_toast_deleted
                                                        : R.string.fm_toast_delete_fail,
                                                Toast.LENGTH_SHORT).show();
                                        invalidateCounts();
                                        reloadCurrentDir();
                                    }
                                });
                            }
                        }, "fm-delete").start();
                    }
                })
                .create();
        DialogImeUtil.attachDismissCleanup(deleteDialog, fmRoot);
        deleteDialog.show();
    }

    /** 软键盘显示时返回键会先到 onKeyPreIme，在这里只收起软键盘、保留弹窗与光标 */
    private static final class PreImeEditText extends EditText {
        private final Runnable onBack;

        PreImeEditText(Context context, Runnable onBack) {
            super(context);
            this.onBack = onBack;
            setFocusable(true);
            setFocusableInTouchMode(true);
        }

        @Override
        public boolean onKeyPreIme(int keyCode, KeyEvent event) {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_DOWN
                    && event.getRepeatCount() == 0 && onBack != null) {
                onBack.run();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                return true; // 长按重复 BACK 不再向下穿透
            }
            return super.onKeyPreIme(keyCode, event);
        }
    }

    private void promptName(final boolean createFolder) {
        nameCreateFolder = createFolder;
        nameKeyboardHidden = false;
        if (nameDialog == null) {
            createNameDialog();
        }
        final EditText input = nameInput;
        final AlertDialog dialog = nameDialog;
        final String originalName;
        if (nameCreateFolder) {
            originalName = "";
            nameOriginal = "";
            renameTargetIsDir = true;
            input.setText("");
            input.setHint(R.string.fm_new_folder_hint);
        } else {
            List<File> targets = targetFiles();
            originalName = targets.isEmpty() ? "" : targets.get(0).getName();
            nameOriginal = originalName;
            renameTargetIsDir = !targets.isEmpty() && targets.get(0).isDirectory();
            input.setText(originalName);
            input.setHint(R.string.fm_input_name);
            selectRenameBaseName(input, originalName, renameTargetIsDir);
        }
        dialog.setTitle(nameCreateFolder ? R.string.fm_menu_new : R.string.fm_menu_rename);
        dialog.show();
        // 窗口首帧就绪后确认选区并主动唤起软键盘
        input.post(new Runnable() {
            @Override
            public void run() {
                if (nameDialog == dialog && !nameKeyboardHidden) {
                    if (!nameCreateFolder && originalName.equals(input.getText().toString())) {
                        selectRenameBaseName(input, originalName, renameTargetIsDir);
                    }
                    DialogImeUtil.showKeyboardForced(input);
                }
            }
        });
    }

    /** 重命名默认只选中文件主名，保留扩展名；文件夹、无扩展名及点开头文件全选。 */
    private static void selectRenameBaseName(EditText input, String original, boolean isDirectory) {
        int dot = original.lastIndexOf('.');
        int end = (!isDirectory && dot > 0) ? dot : original.length();
        input.setSelection(0, end);
    }

    private void createNameDialog() {
        final EditText input = new PreImeEditText(this, new Runnable() {
            @Override
            public void run() {
                handleNameDialogBack();
            }
        });
        // 软键盘收起后，光标仍在输入框；按 OK 重新唤起软键盘继续编辑
        input.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                if (nameKeyboardHidden
                        && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                                || keyCode == KeyEvent.KEYCODE_ENTER)
                        && event.getAction() == KeyEvent.ACTION_DOWN) {
                    nameKeyboardHidden = false;
                    DialogImeUtil.showKeyboardForced(input);
                    return true;
                }
                return false;
            }
        });
        nameInput = input;
        nameDialog = new AlertDialog.Builder(this)
                .setView(input)
                .setNegativeButton(R.string.confirm_cancel, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        closeNameDialog();
                    }
                })
                .setPositiveButton(R.string.confirm_ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        closeNameDialog();
                        String name = input.getText().toString().trim();
                        if (name.isEmpty() || name.contains("/")) {
                            Toast.makeText(FileManagerActivity.this, R.string.fm_toast_invalid_name,
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        boolean create = nameCreateFolder;
                        boolean ok;
                        if (create) {
                            ok = currentDir != null && new File(currentDir, name).mkdirs();
                        } else {
                            List<File> targets = targetFiles();
                            ok = !targets.isEmpty()
                                    && (name.equals(nameOriginal)
                                            || FileManagerUtil.rename(targets.get(0), name));
                        }
                        Toast.makeText(FileManagerActivity.this,
                                ok ? (create ? R.string.fm_toast_created : R.string.fm_toast_renamed)
                                        : (create ? R.string.fm_toast_create_fail
                                                : R.string.fm_toast_rename_fail),
                                Toast.LENGTH_SHORT).show();
                        if (ok) {
                            invalidateCounts();
                        }
                        if (currentPage == PAGE_LIST) {
                            reloadCurrentDir();
                        }
                    }
                })
                .create();
        nameDialog.setCancelable(false);
        nameDialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                nameDialog = null;
                nameInput = null;
                DialogImeUtil.restoreFocusAndClearIme(fmRoot);
            }
        });
        nameDialog.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override
            public boolean onKey(DialogInterface dialog, int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN
                            && event.getRepeatCount() == 0) {
                        handleNameDialogBack();
                    }
                    return true; // 长按重复 BACK 也由弹窗消费，避免穿透到页面导航
                }
                return false;
            }
        });
    }

    // ---------------- 按键：全部在此接管 ----------------

    /** 同一物理方向键的双映射去重时间（两个 KeyEvent 通常在几毫秒内先后到达） */
    private static final long DIR_DEDUPE_MS = 20;
    private static final int[] DPAD_KEYS = {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT
    };
    /** 只去重「不同原始键码」的紧邻双映射，避免误吞长按 repeat 与快速连按 */
    private int lastDirRawKey = -1;
    private long lastDirHandledAt = 0;

    @Override
    public void onBackPressed() {
        // 所有 BACK 均由 dispatchKeyEvent 接管；此处仅阻断系统默认 finish，防止穿透退出
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                return true; // BACK 的 UP 不交给系统，避免触发 onBackPressed
            }
            return super.dispatchKeyEvent(event);
        }
        int keyCode = event.getKeyCode();
        // 这台电视的红外遥控器把方向键同时（或单独）映射为数字小键盘/MOVE_END 键码。
        // 归一化为标准 DPAD 键码，并去重同一次物理按键的双映射：
        // 避免落入 View 树触发焦点搜索掉帧，也避免改名时误输入数字。
        int dir = -1;
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP
                || keyCode == KeyEvent.KEYCODE_NUMPAD_1
                || keyCode == KeyEvent.KEYCODE_MOVE_END) {
            dir = 0;
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                || keyCode == KeyEvent.KEYCODE_NUMPAD_2) {
            dir = 1;
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                || keyCode == KeyEvent.KEYCODE_NUMPAD_4) {
            dir = 2;
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                || keyCode == KeyEvent.KEYCODE_NUMPAD_6) {
            dir = 3;
        }
        if (dir >= 0) {
            long now = SystemClock.uptimeMillis();
            if (lastDirRawKey >= 0 && lastDirRawKey != keyCode
                    && now - lastDirHandledAt < DIR_DEDUPE_MS) {
                return true;
            }
            lastDirRawKey = keyCode;
            lastDirHandledAt = now;
            keyCode = DPAD_KEYS[dir];
        }

        if (nameDialog != null && nameDialog.isShowing()) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                handleNameDialogBack();
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        if (exitMultiDialog != null && exitMultiDialog.isShowing()) {
            if (handleExitMultiKey(keyCode)) {
                return true;
            }
        }

        if (keyCode == KeyEvent.KEYCODE_MENU) {
            // 设备选择页、分类选择页禁用菜单列表操作
            if (menuOpen) {
                closeMenu();
            } else if (currentPage == PAGE_LIST) {
                showMenu();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getRepeatCount() > 0) {
                return true; // 忽略长按重复，避免一次长按连退多级
            }
            navigateUp();
            return true;
        }

        if (menuOpen) {
            // 列表形式：上下移动选中项，左右不动
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                moveMenu(-1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                moveMenu(1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                runMenuAction(menuSel);
                return true;
            }
            return true;
        }

        if (currentPage == PAGE_DEVICES) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                moveDeviceSelection(-1, 0);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                moveDeviceSelection(1, 0);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                moveDeviceSelection(0, -1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                moveDeviceSelection(0, 1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                openDevice(deviceSel);
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        if (currentPage == PAGE_CATEGORY) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                moveCategorySelection(-1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                moveCategorySelection(1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                moveCategoryVertical(-1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                moveCategoryVertical(1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
                if (catSel == -1) {
                    openCategory(FileManagerUtil.CAT_ALL);
                } else {
                    openCategory(FmCategoryAdapter.categoryAt(catSel));
                }
                return true;
            }
            return super.dispatchKeyEvent(event);
        }

        // PAGE_LIST
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            moveListVertical(-1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            moveListVertical(1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            moveListSelection(-1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
            moveListSelection(1);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
            activateFile(listSel);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void moveDeviceSelection(int dx, int dy) {
        int cols = deviceGrid.getNumColumns();
        int next = deviceSel;
        if (dx != 0) {
            next = deviceSel + dx;
            if (next < 0 || next >= devices.size() || (dx > 0 && next / cols != deviceSel / cols)
                    || (dx < 0 && next / cols != deviceSel / cols)) {
                return;
            }
        } else {
            next = deviceSel + dy * cols;
            if (next < 0 || next >= devices.size()) {
                return;
            }
        }
        deviceSel = next;
        deviceAdapter.setSelected(deviceSel);
    }

    /**
     * 分类页布局：左侧"全部文件"大卡(catSel=-1)，右侧 2x2 网格。
     * 网格编号：0=安装包(左上) 1=视频(右上) 2=图片(左下) 3=音乐(右下)
     * 左右：网格内左右列切换，左列再往左回到"全部文件"，"全部文件"往右进入网格。
     */
    private void moveCategorySelection(int dir) {
        if (dir < 0) {
            // 左键
            if (catSel == -1) {
                return; // 已在最左
            }
            int col = catSel % 2;
            if (col > 0) {
                catSel = catSel - 1; // 右列 -> 左列
            } else {
                catSel = -1; // 左列 -> 全部文件大卡
            }
        } else {
            // 右键
            if (catSel == -1) {
                catSel = 0; // 全部文件 -> 安装包
            } else {
                int col = catSel % 2;
                if (col == 0) {
                    catSel = catSel + 1; // 左列 -> 右列
                } // 右列已是边界，不动
            }
        }
        applyCatSelection();
    }

    /** 分类页上下：右侧 2x2 之间上下移动；"全部文件"大卡上下不动 */
    private void moveCategoryVertical(int dir) {
        if (catSel == -1) {
            return; // 大卡占满整列，上下不动
        }
        int row = catSel / 2;
        if (dir < 0) {
            if (row > 0) {
                catSel = catSel - 2; // 下排 -> 上排
            }
        } else {
            if (row == 0) {
                catSel = catSel + 2; // 上排 -> 下排
            }
        }
        applyCatSelection();
    }

    private void applyCatAllHighlight() {
        catAll.setBackgroundResource(
                catSel == -1 ? R.drawable.fm_focus_glow : R.drawable.fm_bg_card_normal);
    }

    private void applyCatSelection() {
        catAdapter.setSelected(catSel);
        applyCatAllHighlight();
    }

    private void moveListSelection(int delta) {
        int next = listSel + delta;
        int columns = COLUMNS_LIST;
        if (delta == -1 && listSel % columns == 0) {
            return;
        }
        if (delta == 1 && (listSel + 1) % columns == 0) {
            return;
        }
        if (next < 0 || next >= files.size()) {
            return;
        }
        listSel = next;
        applyListSelection();
    }

    /**
     * 当贝式 3 行固定视窗滚动：
     * 焦点在屏幕第 3 行向上 -> 第 2 行 -> 第 1 行逐行移动；
     * 焦点在屏幕第 1 行继续向上 -> 整屏下移一行，焦点仍锚定屏幕第 1 行，直到视窗滚到顶部；
     * 焦点在屏幕第 3 行继续向下 -> 整屏上移一行，焦点仍锚定屏幕第 3 行；
     * 滚动始终以整行为单位，焦点永不越出完整显示的 3 行。
     */
    private void moveListVertical(int dir) {
        if (files.isEmpty()) {
            return;
        }
        int columns = COLUMNS_LIST;
        // 最后一屏的起始位置：保证最后一项所在行正好落在屏幕第 3 行（完整显示）
        int lastRowStart = ((files.size() - 1) / columns) * columns;
        int maxFirst = Math.max(0, lastRowStart - (VISIBLE_ROWS - 1) * columns);
        int first = listFirst;
        if (first < 0) {
            first = 0;
        } else if (first > maxFirst) {
            first = maxFirst;
        }
        int row = (listSel - first) / columns;
        if (row < 0) {
            row = 0;
        } else if (row > VISIBLE_ROWS - 1) {
            row = VISIBLE_ROWS - 1;
        }

        if (dir > 0) {
            if (row < VISIBLE_ROWS - 1) {
                int next = listSel + columns;
                if (next >= files.size()) {
                    return;
                }
                listSel = next;
            } else {
                int nextFirst = first + columns;
                if (nextFirst > maxFirst) {
                    return;
                }
                first = nextFirst;
                listSel = Math.min(first + (VISIBLE_ROWS - 1) * columns, files.size() - 1);
            }
        } else {
            // 无论是否处于最底一屏，焦点都先按 第3行 -> 第2行 -> 第1行 逐行上移；
            // 到达屏幕第 1 行后继续向上，才整屏下移一行并保持焦点锚定屏幕第 1 行，
            // 直到视窗滚到顶部。
            if (row > 0) {
                listSel = listSel - columns;
            } else {
                int nextFirst = first - columns;
                if (nextFirst < 0) {
                    // 已在顶部：兜底强制对齐顶部
                    if (listFirst != 0) {
                        listFirst = 0;
                        fileGrid.setSelectionFromTop(0, 0);
                    }
                    applyListSelection();
                    return;
                }
                first = nextFirst;
                listSel = first;
            }
        }
        boolean firstChanged = (listFirst != first);
        listFirst = first;
        // 仅视窗首行变化时对齐顶部，同屏移动不触发 GridView 全量布局重排
        if (firstChanged) {
            fileGrid.setSelectionFromTop(first, 0);
        }
        applyListSelection();
    }

    private void applyListSelection() {
        // 局部更新焦点白框，避免 notifyDataSetChanged 全量重绘与重复提交缩略图任务
        fileAdapter.setSelectedQuiet(listSel);
        fileAdapter.refreshSelection(fileGrid);
        listPagerText.setText(getString(R.string.fm_pager, listSel + 1, files.size()));
    }

    private int dpToPx(int dp) {
        float density = getResources().getDisplayMetrics().density;
        return (int) (dp * density + 0.5f);
    }
}
