# Статус AI-интеграции

## Подтверждено CI (18 декабря 2026)
- Обычная Android debug-сборка проходит.
- MNN Diffusion успешно собран для Android `arm64-v8a`.
- Интегрированная Android debug-сборка с `-PwithMnn` завершилась успешно.
- Полученный APK проверен как ZIP-архив: внутри есть `lib/arm64-v8a/libMNN.so` и `lib/arm64-v8a/libpw_mnn.so`.
- Проверены JNI-экспорты `nativeCreate`, `nativeGenerate`, `nativeRelease` в `libpw_mnn.so`.
- Проверен экспорт MNN `Diffusion::createDiffusion` в `libMNN.so`.
- У `libpw_mnn.so` динамические зависимости — MNN и стандартные Android system libraries.
- APK собран для ABI `arm64-v8a`; другие ABI не включены.

## Артефакты CI
- Workflow: https://github.com/blackaichet-web/PW-Offline-Studio/actions/runs/50259744107
- Интегрированный APK artifact: `pw-offline-studio-mnn-debug` (временное хранение CI).
- Нативные библиотеки и заголовки: `mnn-diffusion-android-arm64`.
- APK доступен в GitHub Actions Artifacts и в текущем чате как собранный файл.

## Ещё НЕ подтверждено
- Установка и запуск APK на реальном TECNO POVA 6 Pro 5G.
- Совместимость конкретной модели скомпилированного MNN Diffusion.
- Загрузка модели, работа OpenCL/Mali и успешная генерация PNG на телефоне.
- Работа в полностью отключённой сети, фактическое потребление RAM, нагрев и время генерации.

## Модель
Текущая реализация ожидает совместимую MNN-версию Stable Diffusion 1.5 с файлами:
- `text_encoder.mnn`
- `unet.mnn`
- `vae_decoder.mnn`
- `tokenizer.mtok`

Проверка имён файлов в приложении — только предварительная проверка структуры. Она не доказывает совместимость весов, параметров или tokenizer. Модельные веса не включены в APK; их необходимо получить и преобразовать из законного источника в точном формате, поддерживаемом выбранной версией MNN.

## Следующие этапы
1. Установить APK на TECNO POVA 6 Pro 5G и проверить запуск приложения.
2. Подготовить или найти совместимый комплект MNN SD 1.5 и проверить его структуру.
3. Запустить генерацию с тестовым prompt; сохранить logcat и результат.
4. Проверить работу без SIM/Wi-Fi/мобильных данных.
5. Если OpenCL на Mali не запускается — проверить доступный CPU backend и режим низкого потребления памяти.
6. Измерить время, RAM, нагрев и стабильность, после чего настроить разрешение/число шагов.

## Ограничения
- Успешная CI-компиляция не означает, что inference уже проверен на телефоне.
- Нельзя обещать скорость, стабильность или поддержку GPU до теста на устройстве.
- Модель не входит в APK.
- Перед распространением проверить лицензии MNN и выбранной модели.

## Официальные материалы
- MNN Diffusion README: https://github.com/alibaba/MNN/blob/master/transformers/diffusion/README.md
- Android build guide: https://github.com/alibaba/MNN/wiki/diffusion
- Android MNN Chat build notes: https://github.com/alibaba/MNN/blob/master/apps/Android/MnnLlmChat/README.md
