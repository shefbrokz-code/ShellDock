# ShellDock — SSH / SFTP / FTP клиент для Android

Современный клиент в тёмной теме на Kotlin + Jetpack Compose (Material 3).

## Возможности

**Сохранённые хосты**
- SSH/SFTP, FTP и FTPS; авторизация по паролю или приватному ключу (OpenSSH/PEM, RSA/ECDSA/Ed25519, с фразой-паролем)
- Пароли и ключи шифруются Android Keystore (AES-256-GCM), хранятся только на устройстве
- Поиск, цветные метки, дублирование, сортировка по последнему подключению
- Проверка ключа хоста по схеме TOFU (known_hosts), предупреждение при смене ключа

**SSH-терминал**
- Эмуляция xterm-256color: цвета (16/256/truecolor), курсор, alt-screen — работают `htop`, `vim`, `nano`, `mc`, `less`
- История прокрутки до 5000 строк, автопрокрутка и кнопка «вниз»
- **Копирование строк**: долгое нажатие на строку → режим выделения; нажатия добавляют строки, долгое нажатие — диапазон; «Выбрать всё», «Копировать»
- **Выделение произвольного текста**: меню → «Выделить текст» (обычное системное выделение)
- «Копировать экран», «Вставить» (с bracketed paste), «Сохранить вывод в файл»
- Панель клавиш: ESC, TAB, CTRL, ALT, стрелки (с автоповтором), ^C/^D/^Z/^L, HOME/END, PgUp/PgDn, F1–F12, символы
- Два режима ввода: посимвольный (для vim/htop) и построчный (с историей команд)
- Сохранённые команды (сниппеты), масштаб шрифта, поддержка аппаратной клавиатуры
- Несколько одновременных сессий, переподключение

**Файловый менеджер (SFTP / FTP / FTPS)**
- Навигация с «хлебными крошками», скрытые файлы, сортировка (папки сверху)
- Загрузка (несколько файлов сразу) и скачивание через системный выбор файлов, прогресс передачи
- Просмотр и редактирование текстовых файлов прямо на сервере
- Создание папок, переименование, удаление (рекурсивно), копирование пути
- Автоматическое переподключение при обрыве

## Сборка

### Android Studio
1. Откройте папку `ShellDock` (File → Open).
2. Дождитесь синхронизации Gradle (Studio сама скачает Gradle 8.11.1 и SDK 35).
3. Run ▶ на устройстве или эмуляторе (Android 8.0+).

### Командная строка
Нужны JDK 17 и Android SDK (`ANDROID_HOME`). Если в системе есть Gradle 8.11+:
```bash
gradle wrapper --gradle-version 8.11.1
```
```bash
./gradlew assembleDebug
```
APK: `app/build/outputs/apk/debug/app-debug.apk`

### GitHub Actions
Загрузите проект в репозиторий GitHub — workflow `.github/workflows/android.yml`
соберёт debug- и release-APK и приложит их как артефакт сборки (вкладка Actions).

> Release-сборка подписывается debug-ключом, чтобы APK можно было сразу установить.
> Для публикации в Google Play настройте собственный `signingConfig`.

## Стек
- UI: Jetpack Compose, Material 3, Navigation Compose
- SSH/SFTP: [mwiede/jsch](https://github.com/mwiede/jsch) + BouncyCastle (Ed25519)
- FTP/FTPS: Apache Commons Net
- Терминал: собственный эмулятор VT100/xterm (`term/TerminalEmulator.kt`)

## Структура
```
app/src/main/java/com/shelldock/app/
├── data/        Host, HostRepository (хранилище), SecretBox (шифрование)
├── ssh/         SshConnector (подключение, known_hosts, ошибки)
├── term/        TerminalEmulator, TerminalSession, SessionManager
├── fs/          RemoteFs, SftpFs, FtpFs
└── ui/          theme, home, edit, terminal, files
```
