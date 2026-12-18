PW OFFLINE STUDIO — Android source project

Это независимый Android-проект с русским интерфейсом и целью работать с локальной моделью без облачных API.

Сборка:
- JDK 17
- Android SDK 35
- Gradle 8.9
- Команда: gradle :app:assembleDebug

GitHub Actions автоматически собирает debug APK и публикует его как artifact workflow.

ВАЖНО: текущая версия — базовая Android-оболочка. Нативный MNN Diffusion runtime и веса модели пока не подключены, поэтому генерация изображений ещё не работает. Не выдавать эту сборку за готовый AI-генератор.

См. NATIVE_INTEGRATION_STATUS_RU.md.
