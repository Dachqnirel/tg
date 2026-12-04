// Fennec на телефоне: Telegram — через локальный прокси Incy, всё остальное напрямую
// (а значит, через системный фильтр DNS — семейный AdGuard).
function FindProxyForURL(url, host) {
  host = host.toLowerCase();
  if (shExpMatch(host, "telegram.org") || shExpMatch(host, "*.telegram.org") ||
      shExpMatch(host, "t.me") || shExpMatch(host, "*.t.me") ||
      shExpMatch(host, "telegram.me") || shExpMatch(host, "*.telegram.me") ||
      shExpMatch(host, "telesco.pe") || shExpMatch(host, "*.telesco.pe") ||
      shExpMatch(host, "*.cdn-telegram.org"))
    // HTTP-прокси Incy: логин и пароль Fennec спросит один раз и запомнит
    return "PROXY 127.0.0.1:10809";
  return "DIRECT";
}
