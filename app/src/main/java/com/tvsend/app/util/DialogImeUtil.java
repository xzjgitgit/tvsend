package com.tvsend.app.util;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.view.inputmethod.InputMethodManager;

/**
 * TV 弹窗 IME 与焦点生命周期统一处理：
 * 1. 带输入框的弹窗由 showKeyboardForced() 主动唤起软键盘；
 * 2. 收起键盘时保留弹窗与输入光标；
 * 3. 弹窗关闭后把焦点切回页面主窗口，避免焦点丢失。
 */
public final class DialogImeUtil {

    private DialogImeUtil() {
    }

    /** 保证页面根视图持有焦点，避免弹窗关闭后 getCurrentFocus() 为 null 引发系统焦点搜索卡顿 */
    public static void restoreFocus(View root) {
        if (root != null && !root.hasFocus()) {
            root.setFocusable(true);
            root.setFocusableInTouchMode(true);
            root.requestFocus();
        }
    }

    /** 弹窗关闭后恢复页面焦点，post 到下一帧避免窗口销毁竞态 */
    public static void restoreFocusAndClearIme(View root) {
        if (root == null) {
            return;
        }
        root.post(new Runnable() {
            @Override
            public void run() {
                restoreFocus(root);
            }
        });
    }

    /** 给弹窗挂统一的 OnDismiss 焦点恢复 */
    public static void attachDismissCleanup(Dialog dialog, final View root) {
        if (dialog == null) {
            return;
        }
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dialog) {
                restoreFocusAndClearIme(root);
            }
        });
    }

    /** 收起软键盘（但保留弹窗与输入光标） */
    public static void hideKeyboard(View view) {
        if (view == null) {
            return;
        }
        try {
            InputMethodManager imm =
                    (InputMethodManager) view.getContext().getSystemService(
                            Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            }
        } catch (Exception ignored) {
        }
    }

    /** 主动唤起软键盘（SHOW_FORCED） */
    public static void showKeyboardForced(View input) {
        if (input == null) {
            return;
        }
        try {
            InputMethodManager imm =
                    (InputMethodManager) input.getContext().getSystemService(
                            Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                input.requestFocus();
                imm.showSoftInput(input, InputMethodManager.SHOW_FORCED);
            }
        } catch (Exception ignored) {
        }
    }
}
