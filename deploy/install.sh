#!/bin/bash
# MoriMail 一键部署：docker-mailserver + mailadmin 后台 + Caddy。
#
#   sudo bash deploy/install.sh
#
# 重跑安全：已有的密钥、DKIM 密钥和邮箱账号都会保留。
# 非交互 / 测试时可用环境变量覆盖：
#   MORIMAIL_DOMAIN=example.com MORIMAIL_EMAIL=hello@example.com
#   MORIMAIL_VPS_IP=203.0.113.10 SKIP_DNS_CHECK=1 DRY_RUN=1
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_DIR="$(dirname "$SCRIPT_DIR")"
MAILADMIN_SRC="$REPO_DIR/server/mailadmin.py"
WEBMAIL_SRC="$REPO_DIR/server/webmail.py"
DRY_RUN="${DRY_RUN:-0}"

if [ "$DRY_RUN" = "1" ]; then
  BASE_DIR="$(mktemp -d)/morimail"
  echo "[干跑] 文件将生成在 $BASE_DIR 下"
else
  BASE_DIR="/opt/morimail"
fi
ADMIN_DIR="$BASE_DIR/admin"
WEBMAIL_DIR="$BASE_DIR/webmail"
MS_DIR="$BASE_DIR/mailserver"
CONFIG_FILE="$BASE_DIR/.env"

say() { printf '\n== %s ==\n' "$*"; }
run() {
  if [ "$DRY_RUN" = "1" ]; then echo "[干跑] $*"; else "$@"; fi
}
prompt() { # prompt 变量名 "问题" "默认值"
  local var="$1" q="$2" def="${3:-}" val=""
  if [ -n "${!var:-}" ]; then return; fi
  if [ -t 0 ]; then
    if [ -n "$def" ]; then read -r -p "$q [$def]: " val || true; else read -r -p "$q: " val || true; fi
  fi
  printf -v "$var" '%s' "${val:-$def}"
}

# ---------- 预检 ----------
say "预检"
if [ "$DRY_RUN" != "1" ] && [ "$(id -u)" != "0" ]; then
  echo "请用 root 运行：sudo bash deploy/install.sh"; exit 1
fi
if [ -r /etc/os-release ]; then . /etc/os-release; fi
case "${ID:-}" in
  ubuntu|debian) echo "系统：${PRETTY_NAME:-$ID}" ;;
  *) echo "警告：在 Ubuntu/Debian 上测过，这台像是 ${ID:-unknown}。继续运行。" ;;
esac
if [ ! -f "$MAILADMIN_SRC" ] || [ ! -f "$WEBMAIL_SRC" ]; then
  echo "在 $REPO_DIR/server 下找不到服务器文件——请在完整的 MoriMail 仓库里运行本脚本。"; exit 1
fi

SSH_PORT="$(ss -tlnp 2>/dev/null | grep -oE 'sshd.*:([0-9]+)' | grep -oE '[0-9]+$' | head -1 || true)"
SSH_PORT="${SSH_PORT:-22}"
echo "检测到 SSH 端口：$SSH_PORT（会先在防火墙放行）"

for p in 25 80 443 587 993; do
  if ss -tln 2>/dev/null | grep -qE "[:.]$p[[:space:]]"; then
    echo "端口 $p 已被占用。停掉占用它的服务（postfix/exim4/nginx/apache2？）再重跑。"
    echo "本脚本绝不会替你停其他服务。"
    [ "$DRY_RUN" = "1" ] || exit 1
  fi
done

RAM_MB="$(free -m 2>/dev/null | awk '/^Mem:/{print $2}')"
SWAP_MB="$(free -m 2>/dev/null | awk '/^Swap:/{print $2}')"
echo "内存：${RAM_MB:-?} MB，swap：${SWAP_MB:-?} MB"
if [ "$DRY_RUN" != "1" ] && [ "${RAM_MB:-9999}" -le 1536 ] && [ "${SWAP_MB:-0}" -eq 0 ]; then
  echo "内存小且没有 swap。创建 2 GB swap 文件让邮局稳定运行..."
  fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# 出站 25 端口探测（MOCK_PORT25=open|blocked 可覆盖，测试用）
PORT25="${MOCK_PORT25:-}"
if [ -z "$PORT25" ]; then
  if timeout 5 bash -c '</dev/tcp/gmail-smtp-in.l.google.com/25' 2>/dev/null; then PORT25=open; else PORT25=blocked; fi
fi
echo "出站 25 端口：$PORT25"

# ---------- 配置 ----------
say "配置"
mkdir -p "$BASE_DIR" "$ADMIN_DIR" "$WEBMAIL_DIR" "$MS_DIR"
if [ -f "$CONFIG_FILE" ]; then
  while IFS='=' read -r k v; do
    case "$k" in
      MORIMAIL_DOMAIN|MORIMAIL_EMAIL|MORIMAIL_VPS_IP|MORIMAIL_MAILBOX_PASSWORD|RELAY_HOST|RELAY_PORT|RELAY_USER|RELAY_PASSWORD)
        printf -v "$k" '%s' "$v" ;;
    esac
  done < "$CONFIG_FILE"
  echo "已从 $CONFIG_FILE 载入已有配置（重跑保留你的设置）"
fi
prompt MORIMAIL_DOMAIN "你的邮件域名（如 example.com）" ""
if [ -z "${MORIMAIL_DOMAIN:-}" ]; then echo "必须填域名。"; exit 1; fi
MAIL_HOST="mail.$MORIMAIL_DOMAIN"
ADMIN_HOST="admin.$MORIMAIL_DOMAIN"
WEBMAIL_HOST="webmail.$MORIMAIL_DOMAIN"
prompt MORIMAIL_EMAIL "第一个邮箱" "hello@$MORIMAIL_DOMAIN"
prompt MORIMAIL_VPS_IP "这台服务器的公网 IPv4" "$(curl -4 -s --max-time 5 https://api.ipify.org || true)"
# 严格校验输入：这些值会拼进生成的配置，只接受规整的域名、邮箱和 IPv4。
if ! printf '%s' "$MORIMAIL_DOMAIN" | grep -Eq '^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$'; then
  echo "域名不合规：$MORIMAIL_DOMAIN"; exit 1
fi
if ! printf '%s' "$MORIMAIL_EMAIL" | grep -Eq '^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$'; then
  echo "邮箱地址不合规：$MORIMAIL_EMAIL"; exit 1
fi
case "$MORIMAIL_EMAIL" in
  *@$MORIMAIL_DOMAIN) ;;
  *) echo "邮箱必须在 @$MORIMAIL_DOMAIN 下"; exit 1 ;;
esac
if ! printf '%s' "$MORIMAIL_VPS_IP" | grep -Eq '^([0-9]{1,3}\.){3}[0-9]{1,3}$'; then
  echo "IPv4 地址不合规：$MORIMAIL_VPS_IP"; exit 1
fi
if [ -z "${MORIMAIL_MAILBOX_PASSWORD:-}" ]; then
  MORIMAIL_MAILBOX_PASSWORD="$(openssl rand -base64 18 | tr -d '/+=' | head -c 20)"
  GENERATED_MAILBOX_PW=1
fi

RELAY_HOST="${RELAY_HOST:-}"; RELAY_PORT="${RELAY_PORT:-587}"; RELAY_USER="${RELAY_USER:-}"; RELAY_PASSWORD="${RELAY_PASSWORD:-}"
# 上次保存的中继永远保留，不管今天 25 端口探测结果如何；
# 只有没配中继时才询问是否设置。
if [ -n "$RELAY_HOST" ]; then
  echo "保留已有的中继（$RELAY_HOST）。"
elif [ "$PORT25" = "blocked" ]; then
  echo "你的服务商似乎封了出站 25 端口。收信不受影响；"
  echo "发信需要服务商解封，或用 SMTP 中继（如 Brevo 免费版）。"
  prompt SETUP_RELAY "现在配置 SMTP 中继吗？(y/n)" "n"
  if [ "${SETUP_RELAY:-n}" = "y" ]; then
    prompt RELAY_HOST "中继服务器" "smtp-relay.brevo.com"
    prompt RELAY_PORT "中继端口" "587"
    prompt RELAY_USER "中继用户名" ""
    prompt RELAY_PASSWORD "中继密码 / SMTP 密钥" ""
  fi
fi

if [ -n "$RELAY_HOST" ]; then
  if ! printf '%s' "$RELAY_HOST" | grep -Eq '^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$'; then
    echo "中继服务器不合规：$RELAY_HOST"; exit 1
  fi
  case "$RELAY_PORT" in *[!0-9]*|'') echo "中继端口不合规：$RELAY_PORT"; exit 1 ;; esac
fi

# 后台管理员密码：只生成一次，绝不覆盖
if [ ! -f "$ADMIN_DIR/.admin_pw" ]; then
  ( umask 077; openssl rand -base64 24 > "$ADMIN_DIR/.admin_pw" )
  chmod 600 "$ADMIN_DIR/.admin_pw"
fi

# ---------- 安装软件包 ----------
say "安装软件包（Docker、Caddy、Certbot）"
run apt-get update -qq
run apt-get install -y -qq curl ca-certificates dnsutils ufw python3 certbot openssl >/dev/null
if ! command -v docker >/dev/null; then
  run bash -c 'curl -fsSL https://get.docker.com | sh'
fi
if ! command -v caddy >/dev/null; then
  run bash -c 'apt-get install -y -qq debian-keyring debian-archive-keyring apt-transport-https >/dev/null'
  run bash -c 'curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/gpg.key | gpg --dearmor -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg'
  run bash -c 'curl -1sLf https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt | tee /etc/apt/sources.list.d/caddy-stable.list >/dev/null'
  run apt-get update -qq
  run apt-get install -y -qq caddy >/dev/null
fi

# ---------- 防火墙 ----------
say "防火墙"
run ufw allow "$SSH_PORT/tcp"
run ufw allow 25/tcp
run ufw allow 80/tcp
run ufw allow 443/tcp
run ufw allow 587/tcp
run ufw allow 993/tcp
run ufw --force enable

# ---------- 邮局文件 ----------
say "写入邮局配置"
mkdir -p "$MS_DIR/dms/mail-data" "$MS_DIR/dms/mail-state" "$MS_DIR/dms/mail-logs" "$MS_DIR/dms/config"
cat > "$MS_DIR/docker-compose.yml" <<EOF
services:
  mailserver:
    image: ghcr.io/docker-mailserver/docker-mailserver:14.0.0
    container_name: mailserver
    hostname: $MAIL_HOST
    env_file: mailserver.env
    ports:
      - "25:25"
      - "587:587"
      - "993:993"
    volumes:
      - ./dms/mail-data:/var/mail
      - ./dms/mail-state:/var/mail-state
      - ./dms/mail-logs:/var/log/mail
      - ./dms/config:/tmp/docker-mailserver
      - /etc/letsencrypt:/etc/letsencrypt:ro
      - /etc/localtime:/etc/localtime:ro
    cap_add:
      - NET_ADMIN
    restart: unless-stopped
EOF
{
  echo "OVERRIDE_HOSTNAME=$MAIL_HOST"
  echo "ONE_DIR=1"
  echo "PERMIT_DOCKER=none"
  echo "SSL_TYPE=letsencrypt"
  echo "ENABLE_FAIL2BAN=1"
  echo "ENABLE_CLAMAV=0"
  echo "ENABLE_SPAMASSASSIN=0"
  echo "ENABLE_AMAVIS=0"
  echo "ENABLE_OPENDKIM=1"
  echo "ENABLE_OPENDMARC=1"
  echo "ENABLE_POLICYD_SPF=1"
  echo "SPOOF_PROTECTION=1"
  echo "POSTFIX_MESSAGE_SIZE_LIMIT=26214400"
  if [ -n "$RELAY_HOST" ]; then
    echo "RELAY_HOST=$RELAY_HOST"
    echo "RELAY_PORT=$RELAY_PORT"
    echo "RELAY_USER=$RELAY_USER"
    echo "RELAY_PASSWORD=$RELAY_PASSWORD"
  fi
} > "$MS_DIR/mailserver.env"
chmod 600 "$MS_DIR/mailserver.env"
cp "$MAILADMIN_SRC" "$ADMIN_DIR/mailadmin.py"
cp "$WEBMAIL_SRC" "$WEBMAIL_DIR/webmail.py"

# DKIM（密钥已存在就跳过：重新生成会弄坏线上 DNS）
DKIM_TXT_FILE="$MS_DIR/dms/config/opendkim/keys/$MORIMAIL_DOMAIN/mail.txt"
if [ ! -f "$DKIM_TXT_FILE" ]; then
  run docker compose -f "$MS_DIR/docker-compose.yml" run --rm --no-deps mailserver setup config dkim keysize 2048
fi

# ---------- DNS ----------
say "DNS 记录"
SPF_VALUE="v=spf1 mx -all"
if [ -n "$RELAY_HOST" ] && [ "${RELAY_HOST#*brevo}" != "$RELAY_HOST" ]; then
  SPF_VALUE="v=spf1 mx include:spf.brevo.com ~all"
fi
DKIM_VALUE="（在服务器上生成；重跑可打印）"
if [ -f "$DKIM_TXT_FILE" ]; then
  DKIM_VALUE="$(tr -d '\n' < "$DKIM_TXT_FILE" | sed -E 's/.*\( *//; s/ *\).*//; s/"//g; s/  +/ /g')"
fi
cat <<EOF
在你的 DNS 服务商处添加这些记录（TTL 填 300）：

  类型  主机            值
  A     mail            $MORIMAIL_VPS_IP
  A     admin           $MORIMAIL_VPS_IP
  A     webmail         $MORIMAIL_VPS_IP
  MX    @               $MAIL_HOST   (priority 10)
  TXT   @               "$SPF_VALUE"
  TXT   mail._domainkey "$DKIM_VALUE"
  TXT   _dmarc          "v=DMARC1; p=quarantine; rua=mailto:postmaster@$MORIMAIL_DOMAIN"

另外在 VPS 服务商面板（不是域名注册商）把 $MORIMAIL_VPS_IP 的 PTR /
反向 DNS 设为 $MAIL_HOST。没有 PTR 时直发可能被拦；用中继（见 DEPLOY.md）也能解决。
EOF

dns_check() {
  local ok=1
  check_rec() { # 名字 类型 期望子串 标签
    if dig +short "$2" "$1" @1.1.1.1 2>/dev/null | grep -qi "$3"; then echo "  [OK] $4"; else echo "  [缺失] $4"; ok=0; fi
  }
  check_rec "$MAIL_HOST" A "$MORIMAIL_VPS_IP" "A mail"
  check_rec "$ADMIN_HOST" A "$MORIMAIL_VPS_IP" "A admin"
  check_rec "$WEBMAIL_HOST" A "$MORIMAIL_VPS_IP" "A webmail"
  check_rec "$MORIMAIL_DOMAIN" MX "$MAIL_HOST" "MX"
  check_rec "$MORIMAIL_DOMAIN" TXT "v=spf1" "SPF"
  check_rec "mail._domainkey.$MORIMAIL_DOMAIN" TXT "v=DKIM1" "DKIM"
  check_rec "_dmarc.$MORIMAIL_DOMAIN" TXT "v=DMARC1" "DMARC"
  [ "$ok" = "1" ]
}
if [ "${SKIP_DNS_CHECK:-0}" != "1" ] && [ "$DRY_RUN" != "1" ]; then
  while true; do
    if dns_check; then echo "DNS 记录都好了。"; break; fi
    if [ -t 0 ]; then
      read -r -p "按回车重新检查，w 等待轮询，s 跳过非 A 记录检查： " ans || ans=s
      case "${ans:-}" in
        s|S) break ;;
        w|W) for i in $(seq 1 20); do sleep 15; if dns_check; then break 2; fi; done ;;
        *) ;;
      esac
    else
      echo "DNS 还没生效；等记录传播后重跑脚本。"; exit 1
    fi
  done
fi

# ---------- TLS + 反向代理 ----------
say "TLS 证书和后台 HTTPS"
if [ "$DRY_RUN" = "1" ]; then CADDYFILE="$BASE_DIR/Caddyfile"; else CADDYFILE="/etc/caddy/Caddyfile"; fi
mkdir -p "$(dirname "$CADDYFILE")"
cat > "$CADDYFILE" <<EOF
$ADMIN_HOST {
	reverse_proxy 127.0.0.1:8787
}

$WEBMAIL_HOST {
	reverse_proxy 127.0.0.1:8788
}

http://$MAIL_HOST {
	root * /var/www/certbot
	file_server
}
EOF
run mkdir -p /var/www/certbot
run systemctl reload caddy
if [ "$DRY_RUN" = "1" ] || [ ! -f "/etc/letsencrypt/live/$MAIL_HOST/fullchain.pem" ]; then
  run certbot certonly --webroot -w /var/www/certbot -d "$MAIL_HOST" \
    --non-interactive --agree-tos -m "postmaster@$MORIMAIL_DOMAIN"
fi

# ---------- 后台服务 ----------
say "后台服务"
if [ "$DRY_RUN" = "1" ]; then UNIT_FILE="$BASE_DIR/morimail-admin.service"; else UNIT_FILE="/etc/systemd/system/morimail-admin.service"; fi
cat > "$UNIT_FILE" <<EOF
[Unit]
Description=MoriMail 管理后台
After=network.target docker.service

[Service]
ExecStart=/usr/bin/python3 $ADMIN_DIR/mailadmin.py
WorkingDirectory=$ADMIN_DIR
Environment=MAILADMIN_DOMAINS=$MORIMAIL_DOMAIN
Environment=MAILADMIN_PROTECTED=$MORIMAIL_EMAIL
Environment=MAILADMIN_BIND=127.0.0.1
Environment=MAILADMIN_COOKIE_SECURE=1
Restart=on-failure

[Install]
WantedBy=multi-user.target
EOF
run systemctl daemon-reload
run systemctl enable --now morimail-admin

# ---------- 网页邮箱服务 ----------
say "网页邮箱服务"
if [ "$DRY_RUN" = "1" ]; then WUNIT_FILE="$BASE_DIR/morimail-webmail.service"; else WUNIT_FILE="/etc/systemd/system/morimail-webmail.service"; fi
cat > "$WUNIT_FILE" <<EOF
[Unit]
Description=MoriMail 网页邮箱
After=network.target docker.service

[Service]
ExecStart=/usr/bin/python3 $WEBMAIL_DIR/webmail.py
WorkingDirectory=$WEBMAIL_DIR
Environment=WEBMAIL_BIND=127.0.0.1
Environment=WEBMAIL_PORT=8788
Environment=WEBMAIL_IMAP_HOST=$MAIL_HOST
Environment=WEBMAIL_SMTP_HOST=$MAIL_HOST
Environment=WEBMAIL_TLS_VERIFY=1
Environment=WEBMAIL_COOKIE_SECURE=1
Restart=on-failure

[Install]
WantedBy=multi-user.target
EOF
run systemctl daemon-reload
run systemctl enable --now morimail-webmail

# ---------- 启动邮局 ----------
say "启动邮局"
ACCOUNT_CREATED=0
[ "$DRY_RUN" = "1" ] && ACCOUNT_CREATED=1
run docker compose -f "$MS_DIR/docker-compose.yml" up -d
if [ "$DRY_RUN" != "1" ]; then
  for i in $(seq 1 30); do
    if docker exec mailserver setup email list >/dev/null 2>&1; then break; fi
    sleep 2
  done
  if ! docker exec mailserver setup email list 2>/dev/null | grep -oE '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}' | grep -Fxq "$MORIMAIL_EMAIL"; then
    docker exec mailserver setup email add "$MORIMAIL_EMAIL" "$MORIMAIL_MAILBOX_PASSWORD"
    ACCOUNT_CREATED=1
  fi
  docker exec mailserver setup alias add "postmaster@$MORIMAIL_DOMAIN" "$MORIMAIL_EMAIL" 2>/dev/null || true
fi

# ---------- 保存配置 + 汇总 ----------
{
  echo "MORIMAIL_DOMAIN=$MORIMAIL_DOMAIN"
  echo "MORIMAIL_EMAIL=$MORIMAIL_EMAIL"
  echo "MORIMAIL_VPS_IP=$MORIMAIL_VPS_IP"
  echo "MORIMAIL_MAILBOX_PASSWORD=$MORIMAIL_MAILBOX_PASSWORD"
  echo "RELAY_HOST=$RELAY_HOST"
  echo "RELAY_PORT=$RELAY_PORT"
  echo "RELAY_USER=$RELAY_USER"
  echo "RELAY_PASSWORD=$RELAY_PASSWORD"
} > "$CONFIG_FILE"
chmod 600 "$CONFIG_FILE"

say "完成"
cat <<EOF
你的邮局已经就绪。

网页邮箱：    https://$WEBMAIL_HOST  （用邮箱登录）
管理后台：    https://$ADMIN_HOST
管理员密码：$(cat "$ADMIN_DIR/.admin_pw")   （存在 $ADMIN_DIR/.admin_pw）

第一个邮箱：$MORIMAIL_EMAIL
$(if [ "$ACCOUNT_CREATED" = "1" ]; then echo "邮箱密码：$MORIMAIL_MAILBOX_PASSWORD"; else echo "邮箱密码：未改动（保留已有邮箱；存在 $CONFIG_FILE）"; fi)

在 MoriMail App 里打开服务器设置，填：
  服务器地址：$MAIL_HOST
  IMAP 端口：993
  SMTP 端口：587
  后台地址：  https://$ADMIN_HOST

然后用 $MORIMAIL_EMAIL 和上面的邮箱密码登录。
重跑本脚本是安全的：邮件、密钥和密码都会保留。
EOF
