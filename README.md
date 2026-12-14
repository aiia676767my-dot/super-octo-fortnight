# AutoClicker (Android / Kotlin)

Полнофункциональный автокликер для Android на Kotlin с использованием `AccessibilityService` (`dispatchGesture`) и плавающей панели управления (`WindowManager` overlay).

## Возможности

- **Одиночный и мульти-тап**: добавление произвольного числа точек нажатия на экран с индивидуальной задержкой, длительностью удержания и числом повторов за цикл.
- **Свайпы**: добавление жестов проведения (`S` → `E`) с визуальной стрелкой направления и настройкой длительности свайпа.
- **Плавающая панель управления**: перетаскиваемая панель с кнопками Старт/Пауза, добавления/удаления точек, сворачивания и настроек пресета.
- **Прозрачность нажатий во время работы**: во время выполнения кликов маркеры переходят в режим `FLAG_NOT_TOUCHABLE`, чтобы имитируемые жесты не перехватывались самими маркерами.
- **Anti-detect (рандомизация)**: настройка случайного смещения координат (`px`) и случайной дополнительной задержки (`мс`).
- **Режимы остановки**: бесконечно, по числу циклов или по таймеру (в секундах).
- **Пресеты**: локальное сохранение, выбор, запуск и удаление конфигураций в JSON через `SharedPreferences`.

## Структура проекта

- `app/src/main/java/com/autoclicker/app/model/ClickAction.kt` — модели действий (`TAP`, `SWIPE`), условий остановки и пресета `ClickConfig`.
- `app/src/main/java/com/autoclicker/app/data/PresetRepository.kt` — JSON-сериализатор `ConfigSerializer` и хранилище пресетов.
- `app/src/main/java/com/autoclicker/app/service/GestureEngine.kt` — корутинный движок выполнения жестов через `AccessibilityService.dispatchGesture`.
- `app/src/main/java/com/autoclicker/app/service/AutoClickerAccessibilityService.kt` — служба специальных возможностей, связывающая движок и оверлей.
- `app/src/main/java/com/autoclicker/app/overlay/OverlayController.kt` — управление плавающей панелью, маркерами и диалогами настройки.
- `app/src/main/java/com/autoclicker/app/overlay/SwipeLineOverlayView.kt` — отрисовка соединительных стрелок для свайпов.
- `app/src/main/java/com/autoclicker/app/ui/MainActivity.kt` — экран выдачи разрешений, статуса службы и управления пресетами.
- `app/src/main/java/com/autoclicker/app/ui/PresetAdapter.kt` — адаптер списка пресетов.

## Сборка

1. Откройте папку `/data/data/com.termux/files/home/AutoClicker` в **Android Studio** (AGP 8.7+, JDK 17, Android SDK 35, `minSdk = 26`).
2. Дождитесь синхронизации Gradle и соберите APK (`Build -> Build Bundle(s) / APK(s) -> Build APK(s)`).
3. После установки на устройство выдайте два разрешения в главном окне приложения:
   - **Поверх других окон** (`SYSTEM_ALERT_WINDOW`).
   - **Служба специальных возможностей** (`AutoClicker (Жесты)`).
