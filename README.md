# C3 Mirror

把 comma three 的 openpilot 屏幕投到安卓车机、手机或 iPhone。设备端服务就绪后，手机与 C3 接入同一个可信局域网，选中自动发现的设备或输入私网 IPv4 即可连接，无需账号、密码、配对码或在 C3 上点确认。

[安卓 v0.5.0 测试版](https://github.com/yuzucheng/C3Mirror/releases/tag/v0.5.0) · [iOS v0.4.1](https://github.com/yuzucheng/C3Mirror/releases/tag/v0.4.1) · [设备端源码](device/) · [兼容的 openpilot 分支](https://github.com/yuzucheng/openpilot/tree/egpucp) · [MIT 许可](LICENSE)

> 只在自己控制的局域网使用。能访问 C3 投屏端口的其他局域网设备也可能看到画面并发起触控。请勿将端口转发到公网。安装、调试和操作菜单请停车进行。

## Android v0.5.0 首次安装（实验功能）

只下载一个 APK。已运行投屏服务的设备（包括 [egpucp 11baf72 及后续版本](https://github.com/yuzucheng/openpilot/commit/11baf722f3dd8c1af07cef3de8c354256cf7be7a)）直接连接，无需 SSH。请勿对已正常投屏的设备重复安装。

旧 CP 和 sunnypilot 无需切换分支。机主需为首次安装授权一次，兼容性取决于 AGNOS 系统版本和依赖。**尚未通过 CP 或 SP 实机验收。** 无兼容 UI 接口时仅尝试直接采屏，不能反向触控或控制背光。Carrot 网页和声音取决于分支。

1. 停车熄火。输入自己的 C3 / C3X 私网 IP 并点「连接屏幕」。端口拒绝连接时可以进入「首次设置」，也能从首页手动进入。搜索只发现已开启服务的设备。网络超时请先检查 IP 和热点是否允许互访。
2. 在安装页复制本次生成的临时公钥，按 [comma 的 SSH 说明](https://docs.comma.ai/how-to/connect-to-comma/) 授权。在自己的 GitHub 账户添加此 SSH 认证公钥，然后在 C3 上开启 SSH 并用自己的用户名导入公钥。**不要导入他人的 GitHub 用户名或密钥。** 请保持安装页面存活，退出后临时私钥会被丢弃。
3. 授权有效期间该密钥也拥有对应的 GitHub SSH 访问权限。建议使用没有仓库权限的个人专用账户。导入完成后可从 GitHub 删除此临时密钥，设备侧不要提前刷新。APP 不接收 GitHub 密码、令牌或已有 SSH 私钥。
4. 点击「我已授权，连接 C3」。通过可信渠道核对设备 SSH 主机指纹，确认后 APP 才会传输内置组件，检查完整性，安装并启动服务。状态不明确时先检查设备，不要反复安装。已安装但启动超时，可停车重启一次。
5. 无论成功、取消或失败，都请删除 GitHub 上的临时授权，清理 C3 上的临时 SSH 授权并恢复原来的 SSH 设置。后续投屏不需要 SSH。

安装过程会写入 /data/c3mirror，并备份和修改标准 /data/continue.sh 添加自启。不会更新 CP、SP 或自动重启设备。遇到已有目录、自定义启动器、未确认停车或不支持的型号会停止。独立安装的服务可在 C3 终端执行 `python3 /data/c3mirror/boot.py disable` 后停车重启来取消自启。此操作保留目录与证书。

需要 AGNOS、有效的停车状态、标准启动器、可用的 Python 环境和 OpenSSL 等依赖。无 UI 接口的分支还需适配的 1080×2160 显示面板、DRM 采屏权限、gcc、libdrm 开发头和 PyAV 的 libx264 编码器。缺少依赖时不会强行更新系统。

## 使用

1. 已运行 v0.4.0 投屏服务的 C3 可以直接试用新客户端。首次部署请先阅读下方设备端说明。普通 openpilot 未必内置投屏服务。
2. Android 8.0 及以上安装测试 APK。若旧版签名不同，需先卸载旧版，会清除本地设置。iOS 15 及以上使用未签名 IPA，安装前需自行签名并允许访问本地网络。
3. 连接后可切换画质、声音和 C3 背光。安卓支持画中画。Carrot 按钮单独访问设备的 HTTP 7000 端口，需要 C3 本身已运行该网页服务。
4. 提示占用时，先断开另一台客户端。找不到设备时检查热点是否允许设备互访，再手动输入 C3 的 IP。

视频通过 WSS 8743 的 `/stream` 传输 H.264，三档目标为 1024×512、1280×640、1920×960，目标帧率 20 fps。音频为 48 kHz 单声道 PCM。实际效果取决于设备负载、编解码支持及网络。反向触控沿用设备端限制，停车及满足条件的隔离台架支持点击和拖动，行驶中只允许部分菜单导航。物理触摸优先。

### v0.4.1 的连接变化

从 v0.4.0 派生，移除了客户端写死的单台 C3 证书指纹。首次成功连接后，客户端按 IP 自动保存证书的完整 SHA-256 指纹。初次连接无法独立核实设备身份，请在可信网络完成。同一 IP 换设备或重新生成证书时会拒绝连接，请先核实设备，再清除安卓应用数据或删除并重新安装 iOS 应用。换 IP 后会重新建立信任。此机制只作用于投屏连接，Carrot 网页使用明文 HTTP。设备端的诊断接口仍保留原验证。

## 开发者手动部署（与 APK 安装二选一）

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

Android 打包组件需要 Python 3，另需 JDK 17、Android SDK 34 和 Build Tools 35.0.0。设置 JAVA_HOME 和 ANDROID_HOME 后执行

```bash
./gradlew assemblePreview
# app/build/outputs/apk/preview/app-preview.apk
```

iOS 需要 macOS 和完整 Xcode，执行 `bash ios/build_ipa.sh`，未签名 IPA 位于 dist 目录。

完整回环测试需要 aiohttp、numpy、av、cv2 和 OpenSSL。运行 `python3 -B -m unittest discover -s tests -v`。完整测试需把 OPENPILOT_ROOT 指向上述未集成基线仓库根目录，C3_INTEGRATED_ROOT 指向已集成版本仓库根目录，缺少对应仓库时跳过相应测试。安装和回滚测试仅操作临时副本。

## English

C3 Mirror streams the openpilot screen and audio to Android and iOS over a trusted LAN. It includes touch navigation, backlight control and a Carrot web shortcut. The client remembers the first server certificate per IP. There is no client authentication for streaming. Keep the service on an isolated network and operate menus while parked. This independent project requires a compatible C3 service and is not affiliated with comma.ai.

Project code is available under the [MIT license](LICENSE). See [third-party notices](third_party/README.md).
