# Подключение sing-box (libbox) к VEXA

sing-box на Android используется как библиотека **libbox** (AAR). Приложение:
1. создаёт TUN через `VpnService.Builder`,
2. генерирует JSON-конфиг sing-box из ключа сервера,
3. отдаёт TUN-дескриптор и конфиг в libbox.

> API libbox (`PlatformInterface`, `CommandServer`) меняется от версии к версии.
> Эталон — исходники официального клиента: github.com/SagerNet/sing-box-for-android
> (папка `app/src/main/java/io/nekohasekai/sfa/bg`). Сверяйся с ним для своей версии ядра.

## Шаг 1. Получить libbox.aar

Собрать из исходников sing-box (нужны Go, JDK 17, Android SDK + NDK):

```bash
git clone https://github.com/SagerNet/sing-box
cd sing-box
git checkout v1.12.x          # фиксируй версию, не master
make lib_install              # ставит gomobile-форк
make lib_android              # соберёт libbox.aar
```

Положи файл в `app/libs/libbox.aar` и добавь в `app/build.gradle.kts`:

```kotlin
dependencies {
    implementation(files("libs/libbox.aar"))
}
```

Если хочешь собирать в GitHub Actions — добавь отдельный job со `setup-go` и теми же командами.
Для Hysteria2/VLESS Reality/QUIC теги сборки по умолчанию в `make lib_android` уже включены.

## Шаг 2. Манифест

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_SYSTEM_EXEMPTED" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<service
    android:name=".SingBoxVpnService"
    android:permission="android.permission.BIND_VPN_SERVICE"
    android:foregroundServiceType="systemExempted"
    android:exported="false">
    <intent-filter><action android:name="android.net.VpnService" /></intent-filter>
</service>
```

## Шаг 3. Разрешение на VPN (в Activity)

```kotlin
val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    if (it.resultCode == RESULT_OK) startVpn()
}
fun connect() {
    val intent = VpnService.prepare(this)
    if (intent != null) launcher.launch(intent) else startVpn()
}
```

## Шаг 4. Конфиг sing-box из ключа

`KeyParser` сейчас вытаскивает только имя/хост/порт. Для конфига нужно разобрать ещё
uuid, security, sni, pbk/sid (Reality), flow, transport и т.д. Минимальный каркас конфига:

```json
{
  "log": { "level": "info" },
  "dns": { "servers": [
    { "tag": "remote", "address": "https://1.1.1.1/dns-query", "detour": "proxy" },
    { "tag": "local",  "address": "local" }
  ] },
  "inbounds": [{
    "type": "tun",
    "address": ["172.19.0.1/30"],
    "auto_route": true,
    "stack": "mixed"
  }],
  "outbounds": [
    { "type": "vless", "tag": "proxy", "server": "HOST", "server_port": 443, "uuid": "UUID" },
    { "type": "direct", "tag": "direct" }
  ],
  "route": { "auto_detect_interface": true, "final": "proxy" }
}
```

Поля `outbounds[0]` зависят от протокола (vless / hysteria2 / trojan / vmess / shadowsocks) —
см. документацию sing-box (sing-box.sagernet.org → Configuration → Outbound).
Формат конфига тоже меняется между версиями, проверяй свою.

## Шаг 5. SingBoxVpnService

Скелет (имена интерфейсов сверь со своей версией libbox):

```kotlin
class SingBoxVpnService : VpnService(), PlatformInterface {
    private var box: BoxService? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, buildNotification())          // уведомление обязательно
        Libbox.setup(SetupOptions().apply { basePath = filesDir.path; workingPath = filesDir.path; tempPath = cacheDir.path })
        val config = intent?.getStringExtra("config") ?: return START_NOT_STICKY
        box = Libbox.newService(config, this).also { it.start() }
        return START_STICKY
    }

    // PlatformInterface.openTun — тут строим TUN
    override fun openTun(options: TunOptions): Int {
        val b = Builder().setSession("VEXA").setMtu(options.mtu)
        // добавить адреса/маршруты/DNS из options (см. SFA: VPNService.kt)
        return b.establish()!!.detachFd()
    }

    // protect() сокетов ядра, чтобы они не уходили в туннель
    override fun autoDetectInterfaceControl(fd: Int) { protect(fd) }

    override fun onDestroy() { box?.close(); super.onDestroy() }
}
```

## Шаг 6. Таймер и трафик — что менять

- В `MainViewModel.toggle()` вместо `delay(1200)` — запуск сервиса и ожидание реального статуса.
- Реальный счётчик трафика даёт `CommandServer`/`CommandClient` из libbox
  (статус содержит `uplink`, `downlink`, `uplinkTotal`, `downlinkTotal`).
  Напиши класс `LibboxTrafficSource : TrafficSource` и подставь вместо `UidTrafficSource`.
- Состояние подключения лучше хранить в сервисе, а ViewModel — подписать на него:
  если Android убьёт процесс приложения, VPN в сервисе продолжит работать.

## Частые грабли

- Нет уведомления → Android убивает foreground-сервис.
- Не вызван `protect()` для сокетов ядра → петля трафика, интернета нет.
- Версия libbox и формат конфига не совпадают → ядро падает при старте, смотри логи ядра.
- Hysteria2 работает по UDP: TCP-пинг в списке серверов для него не показателен.
