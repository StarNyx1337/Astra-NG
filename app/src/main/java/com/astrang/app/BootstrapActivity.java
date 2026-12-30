package com.astrang.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

/**
 * API 8 兼容启动入口。
 * 只有满足 API 21+ 的设备才加载 Compose / V2Ray 核心界面，
 * 低版本设备显示明确的兼容性提示，避免直接崩溃。
 */
public final class BootstrapActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.unsupported_device)
                .setMessage(getString(R.string.unsupported_device_msg, Build.VERSION.SDK_INT))
                .setPositiveButton(R.string.ok, (dialog, which) -> finish())
                .setCancelable(false)
                .show();
    }
}
