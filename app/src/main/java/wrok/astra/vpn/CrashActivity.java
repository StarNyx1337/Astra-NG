package wrok.astra.vpn;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 纯原生崩溃诊断页：即使 Compose / AndroidX 初始化失败也能正常显示，
 * 避免应用静默闪退，并让问题可直接定位。
 */
public final class CrashActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("AstraNG 启动诊断");

        String report = getIntent().getStringExtra("crash");
        if (report == null || report.isEmpty()) report = "未知异常";

        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(0xFF0B0F19);

        TextView title = new TextView(this);
        title.setText("AstraNG 遇到异常");
        title.setTextColor(0xFFE6ECFF);
        title.setTextSize(20);
        title.setGravity(Gravity.CENTER_HORIZONTAL);
        title.setPadding(0, pad / 2, 0, pad);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("请把以下堆栈信息截图反馈，便于修复。");
        hint.setTextColor(0xFF94A3C4);
        hint.setTextSize(13);
        hint.setPadding(0, 0, 0, pad / 2);
        root.addView(hint);

        ScrollView scroll = new ScrollView(this);
        TextView detail = new TextView(this);
        detail.setText(report);
        detail.setTextColor(0xFFFF6B81);
        detail.setTextSize(11);
        detail.setTypeface(android.graphics.Typeface.MONOSPACE);
        detail.setTextIsSelectable(true);
        scroll.addView(detail);
        scroll.setBackgroundColor(0xFF131A2A);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        Button restart = new Button(this);
        restart.setText("重新启动 AstraNG");
        restart.setOnClickListener(v -> {
            Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
            }
            finish();
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        root.addView(restart, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }
}
