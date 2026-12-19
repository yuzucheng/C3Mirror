package cn.c3.mirror;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

public final class SetupActivity extends Activity {
    private LinearLayout list;
    private TextView status;
    private Button copy, install;
    private String ip;
    private volatile OwnerInstall owner;
    private volatile boolean stopped;
    private boolean busy;
    private volatile ArrayBlockingQueue<Boolean> pending;
    private final int mint = Color.rgb(88,232,192);

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setPadding(0, dp(7), 0, dp(7));
        list.addView(view, -1, -2);
        return view;
    }

    private Button button(String value, Runnable action) {
        Button view = new Button(this);
        view.setText(value);
        view.setAllCaps(false);
        view.setOnClickListener(v -> action.run());
        list.addView(view, -1, -2);
        return view;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ip = getIntent().getStringExtra("ip");
        if (!CarrotActivity.localAddress(ip)) { finish(); return; }
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(10,22,35));
        scroll.setFillViewport(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_VERTICAL);
        list.setPadding(dp(22),dp(14),dp(22),dp(22));
        scroll.addView(list);
        setContentView(scroll);
        text("首次安装  /  " + ip, 21, mint);
        text("仅限自己的 C3 / C3X。请停车熄火，使用可信 Wi-Fi。新版 egpucp 已内置服务，无需安装。其他分支可能只支持观看，SP 尚未实机验证。", 15, Color.WHITE);
        text("1   为这次安装授权", 17, mint);
        text("复制临时公钥，在自己的 GitHub 账户添加 SSH 认证密钥。再在 C3 上开启 SSH，通过自己的 GitHub 用户名导入公钥。切换应用时请保留此页。", 14, Color.LTGRAY);
        copy = button("复制临时公钥", () -> {
            ClipboardManager clipboard = (ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            clipboard.setPrimaryClip(ClipData.newPlainText("C3 Mirror public key",owner.publicKey()));
            Toast.makeText(this,"已复制公钥",Toast.LENGTH_SHORT).show();
        });
        button("打开 GitHub 添加公钥", () -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/settings/ssh/new"))); }
            catch (android.content.ActivityNotFoundException e) {
                Toast.makeText(this,"请用浏览器打开 github.com/settings/ssh/new",Toast.LENGTH_LONG).show();
            }
        });
        text("2   连接并安装", 17, mint);
        text("授权期间该密钥也可访问你的 GitHub 仓库。完成或取消后请从 GitHub 和 C3 移除临时授权，按需关闭 SSH。退出本页会丢弃临时私钥。", 14, Color.LTGRAY);
        status = text("正在生成本次安装的密钥…", 15, mint);
        install = button("我已授权，连接 C3", this::startInstall);
        copy.setEnabled(false);
        install.setEnabled(false);
        button("返回投屏", this::onBackPressed);
        new Thread(() -> {
            try {
                OwnerInstall created = new OwnerInstall();
                runOnUiThread(() -> {
                    if (stopped) { created.close(); return; }
                    owner = created;
                    copy.setEnabled(true);
                    install.setEnabled(true);
                    status.setText("组件已内置，无需另行下载");
                });
            } catch (Exception | LinkageError e) {
                runOnUiThread(() -> status.setText("本机无法初始化 SSH，请使用独立安装包"));
            }
        }, "mirror-key").start();
    }

    private boolean confirm(String fingerprint) {
        ArrayBlockingQueue<Boolean> queue = new ArrayBlockingQueue<>(1);
        pending = queue;
        runOnUiThread(() -> {
            if (stopped || !hasWindowFocus()) { queue.offer(false); return; }
            new AlertDialog.Builder(this)
                .setTitle("确认设备并安装")
                .setMessage("请核对 " + ip + " 的 SSH 主机指纹。确认后将安装到 /data/c3mirror，修改 /data/continue.sh 添加自启并启动局域网免配对投屏。同网设备可能查看画面并请求触控。\n\n" + fingerprint)
                .setNegativeButton("取消", (d,w) -> queue.offer(false))
                .setPositiveButton("已核对，安装", (d,w) -> queue.offer(true))
                .setOnCancelListener(d -> queue.offer(false)).show();
        });
        try { return Boolean.TRUE.equals(queue.poll(75,TimeUnit.SECONDS)) && !stopped; }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
        finally { pending = null; }
    }

    private void startInstall() {
        if (busy || owner == null) return;
        busy = true;
        install.setEnabled(false);
        copy.setEnabled(false);
        status.setText("正在连接 " + ip + "，请留在此页…");
        new Thread(() -> {
            String result;
            try {
                byte[] file = OwnerInstall.readPackage(getAssets().open("C3Mirror-Portable.pyz"));
                result = owner.run(ip, file, this::confirm);
            } catch (Exception | LinkageError e) {
                String message = String.valueOf(e.getMessage());
                result = message.contains("Auth fail") ? "auth" : message.contains("reject HostKey") ? "cancel" : "network";
            }
            final String code = result;
            runOnUiThread(() -> complete(code));
        }, "mirror-install").start();
    }

    private void complete(String result) {
        if (stopped) return;
        busy = false;
        install.setEnabled(true);
        copy.setEnabled(true);
        switch (result) {
            case "started":
            case "reboot":
                boolean ready = "started".equals(result);
                owner.close();
                copy.setEnabled(false);
                install.setEnabled(false);
                status.setText("安装完成，请撤销临时授权");
                new AlertDialog.Builder(this).setTitle(ready ? "投屏已启动" : "组件已安装")
                    .setMessage((ready ? "可以连接屏幕了。" : "请停车重启 C3 后再连接。")
                            + "请在 GitHub 和 C3 移除临时授权，按需关闭 SSH。")
                    .setCancelable(false).setPositiveButton(ready ? "连接屏幕" : "返回", (d,w) -> {
                        if (ready) setResult(RESULT_OK);
                        finish();
                    }).show();
                break;
            case "auth": status.setText("未获授权，请确认 C3 已导入本页生成的公钥"); break;
            case "park": status.setText("未确认停车熄火，安装已停止"); break;
            case "exists": status.setText("已有组件，已保留原目录。请检查服务或重启 C3"); break;
            case "bundled": status.setText("此分支已内置投屏，请重启 C3 后直接连接"); break;
            case "launcher": status.setText("自定义启动器不兼容，已保留原配置"); break;
            case "capture": status.setText("当前系统不支持直接采屏，无法安装"); break;
            case "model": status.setText("设备型号、端口或运行环境不符合要求"); break;
            case "cancel": status.setText("已取消主机验证"); break;
            case "network": status.setText("SSH 连接中断或失败，请核对 IP 和 SSH 开关，再检查投屏状态"); break;
            default: status.setText("安装未完成，请检查系统依赖与分支兼容性");
        }
    }

    @Override public void onBackPressed() {
        if (busy) Toast.makeText(this,"请等待本次操作结束，或取消主机确认",Toast.LENGTH_SHORT).show();
        else finish();
    }

    @Override protected void onDestroy() {
        stopped = true;
        ArrayBlockingQueue<Boolean> q = pending;
        if (q != null) q.offer(false);
        if (owner != null) owner.close();
        super.onDestroy();
    }
}
