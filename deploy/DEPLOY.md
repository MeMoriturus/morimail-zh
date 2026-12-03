# 部署自己的 MoriMail 邮局

一个脚本在小 VPS 上装好整套：docker-mailserver 收发信、HTTPS 后面的
MoriMail 管理后台、证书、防火墙和 DKIM。之后安卓 App 只需要填服务器地址。

## 开始之前

- 一台干净的 **Ubuntu 22.04/24.04 或 Debian 12** VPS，有公网 IPv4。
  最低配置：**1 核 CPU、1 GB 内存、10 GB 硬盘**（邮局容器空转约 100 MB；
  小机器上脚本会加 2 GB swap）。邮件量大时 2 GB 内存更舒服。
- 一个你能改 DNS 的**域名**。
- VPS 上 **25、80、443、587、993** 端口空闲。
- 有些服务商封出站 25 端口。脚本会检测并给出中继方案（见下文）；
  无论如何收信都能用。

## 安装

```sh
git clone <本仓库> morimail
cd morimail
sudo bash deploy/install.sh
```

脚本会问域名、第一个邮箱名和这台服务器的公网 IP（自动检测）。
然后打印要添加的 DNS 记录，并等你加好。

重跑脚本是安全的：邮件、DKIM 密钥、管理员密码和邮箱账号都会保留。

## DNS 记录

脚本会打印确切的值（包括 DKIM 密钥）。大致是：

| 类型 | 主机 | 值 |
|---|---|---|
| A | `mail` | 你的 VPS IPv4 |
| A | `admin` | 你的 VPS IPv4 |
| A | `webmail` | 你的 VPS IPv4 |
| MX | `@` | `mail.<域名>` 优先级 10 |
| TXT | `@` | `v=spf1 mx -all` |
| TXT | `mail._domainkey` | `v=DKIM1; ...`（脚本打印） |
| TXT | `_dmarc` | `v=DMARC1; p=quarantine; rua=mailto:postmaster@<域名>` |

常见坑：

- 主机填 `mail._domainkey`，不要填成
  `mail._domainkey.<域名>.<域名>`——大多数 DNS 面板会自动补域名。
- DKIM 值很长，整段粘贴成一条。有些面板会自动拆分 TXT 记录。
- **PTR / 反向 DNS** 在 VPS 服务商面板里设，不在域名注册商：
  把 IP 的 PTR 指向 `mail.<域名>`。没有 PTR 时大服务商可能拦直发；
  用中继可以避开这个问题。

## 连接 App

打开 MoriMail，在登录页点**服务器设置**，填脚本最后打印的内容：

- 服务器地址：`mail.<域名>`
- IMAP 端口：`993`
- SMTP 端口：`587`
- 后台地址：`https://admin.<域名>`

用完整邮箱地址和它的密码登录。管理后台用脚本生成的管理员密码；
它存在服务器的 `/opt/morimail/admin/.admin_pw`。

想用浏览器？打开 `https://webmail.<域名>`，用同样的邮箱地址和密码
登录——网页邮箱能读信、写信、删信和批量清理。

## 出站 25 端口被封时

收信和 App 登录都不受影响，只有直发受影响。两条路：

1. 请 VPS 服务商解封 25 端口并设好 PTR。
2. 用 Brevo 免费版这类 SMTP 中继。重跑脚本，接受中继提示，
   填中继服务器、用户名和 SMTP 密钥。用 Brevo 时把 SPF 记录改成
   `v=spf1 mx include:spf.brevo.com ~all`（脚本会打印）。

## 检查送达率

给自己的另一个地址和 [mail-tester.com](https://www.mail-tester.com)
各发一封测试信。SPF、DKIM、DMARC 都应该通过。

## 备份

所有东西都在两个地方：

```sh
sudo tar czf morimail-backup.tgz /opt/morimail /etc/letsencrypt
```

## 卸载

```sh
sudo docker compose -f /opt/morimail/mailserver/docker-compose.yml down
sudo systemctl disable --now morimail-admin
sudo rm /etc/systemd/system/morimail-admin.service
```

之后删掉 `/opt/morimail` 会移除服务器**和全部邮件**——拿不准就先备份。
