# mailadmin —— docker-mailserver 的小网页后台

一个 Python 文件，仅标准库。它给 docker-mailserver 容器补上它没有的
小网页后台：登录、邮箱账号（添加 / 删除 / 改密码）、别名、出站中继
设置、邮件日志、容器状态 / 重启。

想一键装好整套（邮局 + 本后台 + HTTPS），见
[../deploy/DEPLOY.md](../deploy/DEPLOY.md)。手动运行后台：

## 运行

- 把 `mailadmin.py` 放在 `mailserver/` compose 目录旁边，在邮局主机上
  运行（比如用 systemd）。它监听 `MAILADMIN_PORT`（默认 8787），通过
  `docker exec ... setup ...` 和 `mailserver` 容器说话——不用 shell，
  输入严格校验。
- 首次启动会在自己旁边生成 `.admin_pw`（如果不存在）；这个文件要保密
  （权限 600），绝不要提交进仓库。
- 只能放在 HTTPS 反向代理后面。它是服务器管理面，不是公开页面。

## 配置（环境变量）

- `MAILADMIN_DOMAINS` —— 逗号分隔的邮件域名，如
  `example.com,example.org`（默认 `example.com`）
- `MAILADMIN_PROTECTED` —— 逗号分隔的受保护账号，后台里不能删，
  比如你的主邮箱
- `MAILADMIN_PORT` —— 监听端口（默认 8787）
- `MAILADMIN_BIND` —— 绑定地址（默认 `127.0.0.1`，只能经反向代理访问）
- `MAILADMIN_COOKIE_SECURE=1` —— HTTPS 时给会话 cookie 加 `Secure`

界面故意黑白极简，和 MoriMail 开源客户端一致。

## webmail.py —— 小网页邮箱

单文件、仅标准库：用邮箱地址和密码登录（IMAP 认证；密码只存在内存
会话里）。在浏览器里读信、写信、删信、批量清理。邮件正文按纯文本显示。

请放在 HTTPS 反向代理后面；默认绑 `127.0.0.1:8788`。环境变量配置：
`WEBMAIL_BIND`、`WEBMAIL_PORT`、`WEBMAIL_IMAP_HOST`、`WEBMAIL_IMAP_PORT`、
`WEBMAIL_SMTP_HOST`、`WEBMAIL_SMTP_PORT`、`WEBMAIL_COOKIE_SECURE=1`、
`WEBMAIL_TLS_VERIFY=0`（仅回环放宽；默认校验）。
