# Статус AI-интеграции

## Сейчас
- Android-оболочка на Kotlin.
- Сборка APK через GitHub Actions.
- В манифесте нет INTERNET permission.
- Никакой фальшивой генерации: приложение прямо сообщает, что движок не подключён.

## Не готово
- Нативный JNI-слой для MNN Diffusion.
- Компиляция и включение библиотек MNN для arm64-v8a.
- Чтение файлов модели из SAF и передача их inference runtime.
- Проверка OpenCL/Mali на TECNO POVA 6 Pro 5G.
- Измерение расхода памяти и времени генерации на устройстве.

Не считать приложение полноценным AI-генератором, пока эти пункты не выполнены и не проверены на реальном телефоне.

## Целевой формат модели
Для SD 1.5 планируется MNN Diffusion с компонентами:
- text_encoder.mnn
- unet.mnn
- vae_decoder.mnn
- tokenizer.mtok

Лицензии движка и весов должны быть проверены до распространения. Пользователь получает модель из законного источника самостоятельно.


## Подтверждённый путь Android-сборки MNN (по официальной документации)

Официальная инструкция MNN для Android указывает сборку arm64 через `project/android/build_64.sh` с параметрами:

```bash
-DMNN_LOW_MEMORY=ON
-DMNN_BUILD_DIFFUSION=ON
-DMNN_BUILD_LLM=ON
-DMNN_OPENCL=ON
-DMNN_BUILD_OPENCV=ON
-DMNN_IMGCODECS=ON
-DMNN_SEP_BUILD=OFF
-DMNN_SUPPORT_TRANSFORMER_FUSE=ON
```

После сборки необходимо выполнить `make install` и включить в приложение библиотеки, которые реально созданы NDK-сборкой. Нельзя считать наличие только `libMNN.so` достаточным: Diffusion JNI должен быть собран и связан с diffusion runtime.

Официальные материалы:
- MNN Diffusion README: https://github.com/alibaba/MNN/blob/master/transformers/diffusion/README.md
- Android build guide: https://github.com/alibaba/MNN/wiki/diffusion
- Android MNN Chat build notes: https://github.com/alibaba/MNN/blob/master/apps/Android/MnnLlmChat/README.md

## Следующий технический этап

1. Собрать MNN для `arm64-v8a` в отдельном CI job с NDK.
2. Зафиксировать точный набор выходных `.so` и JNI entry points из той же версии MNN.
3. Подключить JNI-сессию к Kotlin через явный жизненный цикл (создание, генерация, освобождение).
4. Генерировать во временный файл и сохранять результат через MediaStore/SAF.
5. Только после этого включать кнопку генерации в интерфейсе.

Проверка модели в приложении сейчас только проверяет наличие четырёх ожидаемых файлов в выбранной папке. Это не означает, что модель совместима с текущей версией MNN или что её можно запустить.
