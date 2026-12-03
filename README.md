# MoriMail

给自己的邮局用的小巧安卓邮箱客户端——纯 Java + Jakarta Mail，
不用 Gradle、不用 AndroidX、不用 Google 服务。整个 App 约 3,100 行、
13 个 Java 文件，APK 约 470 KB。

它原本是轻量个人邮局（小 VPS 上的 docker-mailserver）的配套客户端，
走标准 IMAP（993）/ SMTP（587），填上服务器地址就能连任何标准邮局。

## 功能

- 内置服务器设置：在登录页或设置里填自己的 IMAP/SMTP 服务器（地址和端口）
- 密码加密存在手机里（Android Keystore，AES-GCM）
- 文件夹列表、带未读标记的收件箱、读信 / 回复 / 转发 / 写信
- HTML 邮件安全显示（jsoup 解析式白名单清洗，关 JS，远程图片默认不加载）
- 附件：收发都行，有大小限制和缓存清理
- 服务器端搜索、多选、草稿、签名、多账号
- 新邮件通知走 JobScheduler（不用 Firebase）
- 可选内嵌自己邮局的管理后台页

## 构建

不用 Gradle：`./build.sh` 直接用 aapt2 + javac + d8，并会在常见位置
找 JDK 和 Android SDK（`JAVA_HOME`、`ANDROID_HOME`、`/usr/lib/jvm/...`、
`~/Android/Sdk`）。首次构建会从 Maven Central 下载 Jakarta Mail 和
jsoup 的 jar 并校验 SHA-256。默认产出未签名 APK；
`KEYSTORE_PASS=... ./build.sh --release` 可用自己的 keystore 签名
（keystore 不进 git）。

Ubuntu/Debian 上：

```sh
sudo apt update
sudo apt install -y openjdk-17-jdk-headless unzip zip wget   # JDK 21 也可以
mkdir -p ~/Android/Sdk/cmdline-tools
wget https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
unzip commandlinetools-linux-11076708_latest.zip -d ~/Android/Sdk/cmdline-tools
mv ~/Android/Sdk/cmdline-tools/cmdline-tools ~/Android/Sdk/cmdline-tools/latest
yes | ~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager --licenses
~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager "platforms;android-34" "build-tools;35.0.0"
./build.sh
```

（build-tools 要 35 或更新：34.0.0 的 d8 在 JDK 21 上会崩。）

## 部署自己的邮局

一个脚本就能在小 Ubuntu/Debian VPS 上装好 docker-mailserver、管理后台
和证书：见 [deploy/DEPLOY.md](deploy/DEPLOY.md)。

## 状态

个人项目，原样发布。它替代不了 Thunderbird for Android、FairEmail
这类全功能客户端——它就是故意做得小。

## 许可证

Apache-2.0——见 `LICENSE`。Copyright 2026 the MoriMail authors。
构建时下载的 Jakarta Mail 和 jsoup 各自保留自己的许可证
（Jakarta Mail：EPL-2.0 / GPL-2.0 带 Classpath Exception；jsoup：MIT）；
见 `NOTICE` 和 `third-party/`。
