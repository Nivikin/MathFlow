# Privacy Policy — MathFlow

*Last updated: December 16, 2026*

## English

**MathFlow** is a 100% offline scientific and engineering calculator for Android. Protecting your privacy is built into the architecture of the application:

1. **Zero Internet Access & Zero Network Permissions:**
   - MathFlow does **not** declare `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE` in its Android manifest.
   - The application is technically incapable of sending, receiving, or uploading any data over any network.
2. **Zero Telemetry, Analytics, or Ads:**
   - MathFlow contains no analytics SDKs, no crash-reporting servers, no advertising libraries, and no trackers.
3. **Local-Only Camera & Gallery Processing:**
   - The optional `CAMERA` permission is requested **only** when you open the Formula Scanner.
   - Photos taken with the camera or images selected from your gallery are processed exclusively in memory on your device by the bundled offline CoMER ONNX neural network (`assets/comer/`) to recognize mathematical formulas.
   - Images are never stored permanently by MathFlow and never leave your device.
4. **On-Device Storage Only:**
   - Calculation history, saved variables, Live Sheets, and app preferences are stored locally in your device's private app storage (Room SQLite database and Jetpack DataStore).
   - Android cloud auto-backup is disabled (`android:allowBackup="false"`).
5. **User-Initiated Sharing Only:**
   - When you explicitly choose to export a PDF, PNG card, LaTeX/text snippet, or an offline crash log via Android's system share sheet (`FileProvider` / `Intent.ACTION_SEND`), only the file or text you selected is passed to the app you choose.

If you have questions about this policy, you can inspect the full source code in the MathFlow repository.

---

## Русский

**MathFlow** — это полностью автономный (100% офлайн) инженерный калькулятор для Android. Приватность гарантируется на уровне архитектуры приложения:

1. **Отсутствие доступа в интернет и сетевых разрешений:**
   - MathFlow **не запрашивает** разрешения `android.permission.INTERNET` и `android.permission.ACCESS_NETWORK_STATE` в манифесте Android.
   - Приложение технически не способно отправлять или получать какие-либо данные по сети.
2. **Без телеметрии, аналитики и рекламы:**
   - В MathFlow нет SDK аналитики, удалённого сбора крэш-логов, рекламных библиотек и трекеров.
3. **Локальная работа камеры и галереи:**
   - Необязательное разрешение `CAMERA` запрашивается **только** при открытии «Сканера формул».
   - Кадры с камеры и выбранные из галереи изображения обрабатываются исключительно в оперативной памяти устройства встроенной офлайн-нейросетью CoMER ONNX (`assets/comer/`).
   - Снимки не сохраняются постоянно и никогда не покидают ваше устройство.
4. **Хранение только на устройстве:**
   - История вычислений, переменные, «Живые листы» и настройки хранятся локально в защищённом хранилище приложения (Room SQLite и Jetpack DataStore).
   - Облачное авторезервирование Android отключено (`android:allowBackup="false"`).
5. **Экспорт только по действию пользователя:**
   - При явном выборе экспорта в PDF, PNG-карточку, LaTeX/текст или офлайн-отчёт о сбое через системное меню «Поделиться» (`FileProvider` / `Intent.ACTION_SEND`) передаётся только выбранный вами файл в выбранное вами приложение.
