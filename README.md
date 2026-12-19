# C3 Mirror

把 comma three 的 openpilot 屏幕投到安卓车机、手机或 iPhone。手机与 C3 接入同一个可信局域网，选中自动发现的设备或输入私网 IPv4 即可连接，无需账号、密码、配对码或在 C3 上点确认。

[下载安装包](https://github.com/yuzucheng/C3Mirror/releases/latest) · [设备端源码](device/) · [兼容的 openpilot 分支](https://github.com/yuzucheng/openpilot/tree/egpucp) · [MIT 许可](LICENSE)

> 只在自己控制的局域网使用。能访问 C3 投屏端口的其他局域网设备也可能看到画面并发起触控。请勿将端口转发到公网。安装、调试和操作菜单请停车进行。

## 使用

1. 已运行 v0.4.0 投屏服务的 C3 可以直接试用新客户端。首次部署请先阅读下方设备端说明。普通 openpilot 未必内置投屏服务。
2. Android 8.0 及以上安装测试 APK。若旧版签名不同，需先卸载旧版，会清除本地设置。iOS 15 及以上使用未签名 IPA，安装前需自行签名并允许访问本地网络。
3. 连接后可切换画质、声音和 C3 背光。安卓支持画中画。Carrot 按钮单独访问设备的 HTTP 7000 端口，需要 C3 本身已运行该网页服务。
4. 提示占用时，先断开另一台客户端。找不到设备时检查热点是否允许设备互访，再手动输入 C3 的 IP。

视频通过 WSS 8743 的 `/stream` 传输 H.264，三档目标为 1024×512、1280×640、1920×960，目标帧率 20 fps。音频为 48 kHz 单声道 PCM。实际效果取决于设备负载、编解码支持及网络。反向触控沿用设备端限制，停车及满足条件的隔离台架支持点击和拖动，行驶中只允许部分菜单导航。物理触摸优先。

### v0.4.1 的连接变化

从 v0.4.0 派生，移除了客户端写死的单台 C3 证书指纹。首次成功连接后，客户端按 IP 自动保存证书的完整 SHA-256 指纹。初次连接无法独立核实设备身份，请在可信网络完成。同一 IP 换设备或重新生成证书时会拒绝连接，请先核实设备，再清除安卓应用数据或删除并重新安装 iOS 应用。换 IP 后会重新建立信任。此机制只作用于投屏连接，Carrot 网页使用明文 HTTP。设备端的诊断接口仍保留原验证。

## 在 C3 上部署

仅适配特定 AGNOS 和 Python UI 版本。先备份设备，确认停车、熄火并退出行驶状态。以下步骤针对全新安装，已有安装请保留证书和 backup 目录，避免直接覆盖。需要 gcc、libdrm 开发头、tmux、OpenSSL、Avahi、curl 和 openpilot Python 环境（含 aiohttp、NumPy、PyAV）。硬编码依赖兼容分支中的 libcluster_h264_encoder_bridge.so，失败时会尝试软件编码。

将本仓库的 device 目录内容复制到 C3 的 /data/c3mirror，进入设备终端执行

```bash
cd /data/c3mirror
chmod 700 . *.sh
bash manage.sh build
```

根据检查结果选择操作。

| 输出 | 操作 |
| --- | --- |
| Integrated UI | 已识别[内置触控的版本](https://github.com/yuzucheng/openpilot/commit/ff172291fd180883c1cdb9a42a79cbbf870a2928)，直接执行 `bash manage.sh control` |
| Compatible UI | [支持安装的基线](https://github.com/yuzucheng/openpilot/commit/31b1382758ee8c01d756f23e19135bb432f2895d)可用 `bash manage.sh start` 仅投屏。需要触控时先停止服务，执行 `bash manage.sh install-input`，待 openpilot 正常重启后再执行 `bash manage.sh control` |
| 其他版本或报错 | 停止安装，检查依赖和 UI 版本。不要跳过版本检查 |

v0.4.1 增加了内置 UI 文件比对，匹配时无需再次打补丁。启动脚本只识别兼容的原始 /data/continue.sh。

- 开机启动用 `python3 boot.py enable`，取消用 `python3 boot.py disable`。
- 停止服务用 `bash manage.sh stop`。查看 service.log 和 boot.log 可排查启动失败。
- 卸载用 `bash manage.sh uninstall`，会停用自启、停止服务并移走部署目录。由安装器打过补丁的 UI 会尝试从备份恢复，分支内置的 UI 保持原样。

## 从源码构建

Android 需要 JDK 17、Android SDK 34 和 Build Tools 35.0.0。设置 JAVA_HOME 和 ANDROID_HOME 后执行

```bash
./gradlew assembleDebug
# app/build/outputs/apk/debug/app-debug.apk
```

iOS 需要 macOS 和完整 Xcode，执行 `bash ios/build_ipa.sh`，未签名 IPA 位于 dist 目录。

运行 `python3 -B -m unittest discover -s tests -v`。完整测试需把 OPENPILOT_ROOT 指向上述未集成基线仓库根目录，C3_INTEGRATED_ROOT 指向已集成版本仓库根目录，缺少对应仓库时跳过相应测试。安装和回滚测试仅操作临时副本。

## English

C3 Mirror streams the openpilot screen and audio to Android and iOS over a trusted LAN. It includes touch navigation, backlight control and a Carrot web shortcut. The client remembers the first server certificate per IP. There is no client authentication for streaming. Keep the service on an isolated network and operate menus while parked. This independent project requires a compatible C3 service and is not affiliated with comma.ai.

Project code is available under the [MIT license](LICENSE). See [third-party notices](third_party/README.md).
