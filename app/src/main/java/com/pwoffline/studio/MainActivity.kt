package com.pwoffline.studio

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.documentfile.provider.DocumentFile
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var gallery: GridLayout
    private lateinit var status: TextView
    private lateinit var prompt: EditText
    private lateinit var generateButton: Button
    private lateinit var modelFolderStatus: TextView
    private val prefs by lazy { getSharedPreferences("pw_offline", MODE_PRIVATE) }
    private val imageUris = mutableListOf<String>()
    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        imageUris.addAll(prefs.getStringSet("gallery_uris", emptySet()).orEmpty())
        buildScreen()
        renderGallery()
        restoreModelFolderStatus()
        val previousStage = prefs.getString("diagnostic_stage", null)
        val nativeStage = nativeDiagnosticFile().takeIf { it.isFile }?.readText()?.trim().orEmpty()
        if (nativeStage.isNotBlank()) {
            status.text = "Диагностика MNN: $nativeStage"
        } else if (!previousStage.isNullOrBlank() && previousStage != "Генерация завершилась успешно") {
            status.text = "Диагностика: предыдущий запуск остановился на этапе — $previousStage."
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 30, 22, 24)
            setBackgroundColor(Color.rgb(15, 17, 24))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(label("PW OFFLINE STUDIO", 25f, Color.WHITE, true))
        content.addView(label("Локальная студия изображений · ARM64", 15f, Color.LTGRAY, false))
        content.addView(label("Промпт", 14f, Color.WHITE, true))
        prompt = EditText(this).apply {
            hint = "Опиши изображение..."
            setHintTextColor(Color.GRAY); setTextColor(Color.WHITE); textSize = 15f
            minLines = 3; gravity = Gravity.TOP; setPadding(14, 12, 14, 12)
            setBackgroundColor(Color.rgb(35, 38, 49))
        }
        content.addView(prompt, params())
        content.addView(label("Модель Stable Diffusion 1.5 (MNN)", 18f, Color.WHITE, true))
        content.addView(button("Выбрать папку с моделью") { chooseModelFolder() }, params())
        modelFolderStatus = label("Папка модели не выбрана.", 12f, Color.LTGRAY, false)
        content.addView(modelFolderStatus)
        content.addView(label("Нужны совместимые файлы MNN: text_encoder.mnn, unet.mnn, vae_decoder.mnn и tokenizer.mtok. Они не входят в APK.", 13f, Color.rgb(255, 202, 120), false))
        generateButton = button("Сгенерировать изображение") { generateImage() }
        content.addView(generateButton, params())
        content.addView(label("Первая загрузка модели может занять время. Обработка выполняется локально; сеть приложению не требуется.", 12f, Color.LTGRAY, false))
        content.addView(label("Локальная галерея", 18f, Color.WHITE, true))
        content.addView(button("Импортировать изображения") { importImages() }, params())
        status = label("Галерея хранится на этом устройстве.", 13f, Color.LTGRAY, false)
        content.addView(status)
        gallery = GridLayout(this).apply { columnCount = 2 }
        content.addView(gallery, params())
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 12, 0, 12)
        }

    private fun params() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = 10 }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value; setOnClickListener { action() }
    }

    private fun chooseModelFolder() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_MODEL_FOLDER)
    }

    private fun importImages() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, REQUEST_IMAGES)
    }

    @Deprecated("Handled for compatibility with the minimum Android version")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_MODEL_FOLDER -> data.data?.let { uri ->
                val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                contentResolver.takePersistableUriPermission(uri, flags)
                prefs.edit().putString("model_tree_uri", uri.toString()).remove("cached_model_uri").apply()
                inspectModelFolder(uri)
            }
            REQUEST_IMAGES -> {
                val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                data.clipData?.let { clip -> for (i in 0 until clip.itemCount) addImage(clip.getItemAt(i).uri, flags) }
                    ?: data.data?.let { addImage(it, flags) }
                saveGallery(); renderGallery()
            }
        }
    }

    private fun inspectModelFolder(uri: Uri) {
        val folder = DocumentFile.fromTreeUri(this, uri)
        if (folder == null || !folder.isDirectory) { status.text = "Не удалось открыть выбранную папку модели."; return }
        val present = folder.listFiles().mapNotNull { it.name }.toSet()
        val required = listOf("text_encoder.mnn", "unet.mnn", "vae_decoder.mnn", "tokenizer.mtok")
        val missing = required.filterNot { present.contains(it) }
        val label = folder.name ?: uri.lastPathSegment ?: "выбранная папка"
        modelFolderStatus.text = "Модель: $label"
        status.text = if (missing.isEmpty()) "Файлы модели найдены. Можно пробовать запуск." else "Не найдены: ${missing.joinToString()}"
    }

    private fun restoreModelFolderStatus() {
        val saved = prefs.getString("model_tree_uri", null) ?: return
        val uri = Uri.parse(saved)
        try {
            val folder = DocumentFile.fromTreeUri(this, uri)
            if (folder != null && folder.isDirectory) {
                modelFolderStatus.text = "Сохранённая папка модели: ${folder.name ?: "выбрана"}"
            } else {
                modelFolderStatus.text = "Доступ к сохранённой папке потерян. Выбери её снова."
            }
        } catch (_: Exception) {
            modelFolderStatus.text = "Нет доступа к папке модели. Выбери её снова."
        }
    }

    private fun saveDiagnosticStage(stage: String) {
        prefs.edit().putString("diagnostic_stage", stage).commit()
    }

    private fun nativeDiagnosticFile() = File(filesDir, "mnn_native_diagnostic.txt")

    private fun writeNativeDiagnostic(stage: String) {
        nativeDiagnosticFile().writeText("${System.currentTimeMillis()} | $stage")
    }

    private fun generateImage() {
        val tree = prefs.getString("model_tree_uri", null)?.let(Uri::parse)
        val text = prompt.text.toString().trim()
        if (tree == null) { status.text = "Сначала выбери папку с моделью."; return }
        if (text.isEmpty()) { status.text = "Введи описание изображения."; return }
        generateButton.isEnabled = false
        status.text = "Подготовка модели и запуск локального движка…"
        executor.execute {
            var handle = 0L
            try {
                val source = DocumentFile.fromTreeUri(this, tree) ?: error("Папка модели недоступна. Выбери папку заново.")
                if (!source.isDirectory) error("Выбранный путь больше не является папкой модели.")
                val modelDir = File(filesDir, "models/sd15")
                val required = listOf("text_encoder.mnn", "unet.mnn", "vae_decoder.mnn", "tokenizer.mtok")
                val cachedFor = prefs.getString("cached_model_uri", null)
                val cacheValid = cachedFor == tree.toString() && required.all { File(modelDir, it).isFile && File(modelDir, it).length() > 0L }
                if (!cacheValid) {
                    saveDiagnosticStage("копирование файлов модели в локальный кэш")
                    if (modelDir.exists()) modelDir.deleteRecursively()
                    modelDir.mkdirs()
                    copyTree(source, modelDir)
                    val missing = required.filterNot { File(modelDir, it).isFile && File(modelDir, it).length() > 0L }
                    if (missing.isNotEmpty()) error("Не найдены или пустые файлы модели: ${missing.joinToString()}")
                    prefs.edit().putString("cached_model_uri", tree.toString()).commit()
                    saveDiagnosticStage("кэш модели сохранён")
                } else {
                    saveDiagnosticStage("используется сохранённая локальная копия модели")
                }
                saveDiagnosticStage("перед nativeCreate: загрузка MNN на OpenCL")
                val native = NativeDiffusion()
                // MNNForwardType::MNN_FORWARD_OPENCL = 3. This model is exported for OpenCL.
                handle = native.nativeCreate(modelDir.absolutePath, 0, 3)
                saveDiagnosticStage("nativeCreate завершился, handle=$handle")
                if (handle == 0L) error("MNN не смог загрузить модель через OpenCL. Проверь, поддерживает ли устройство OpenCL и совместимы ли файлы модели.")
                val outputDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir
                outputDir.mkdirs()
                val output = File(outputDir, "pw_${System.currentTimeMillis()}.png")
                writeNativeDiagnostic("Kotlin: подготовка к nativeGenerate")
                saveDiagnosticStage("перед nativeGenerate: запуск генерации")
                val ok = native.nativeGenerate(handle, text, output.absolutePath, 20, (System.currentTimeMillis() % Int.MAX_VALUE).toInt(), nativeDiagnosticFile().absolutePath)
                saveDiagnosticStage("nativeGenerate завершился: $ok")
                if (!ok || !output.isFile || output.length() == 0L) error("Движок не смог создать изображение.")
                val uri = Uri.fromFile(output)
                runOnUiThread {
                    if (!imageUris.contains(uri.toString())) imageUris.add(uri.toString())
                    saveGallery(); renderGallery(); status.text = "Готово: ${output.name}"
                    saveDiagnosticStage("Генерация завершилась успешно")
                }
            } catch (e: Exception) {
                saveDiagnosticStage("ошибка Java: ${e.javaClass.simpleName}: ${e.message ?: "без сообщения"}")
                runOnUiThread { status.text = "Ошибка генерации: ${e.message ?: "неизвестная ошибка"}" }
            } finally {
                if (handle != 0L) try { NativeDiffusion().nativeRelease(handle) } catch (_: Exception) {}
                runOnUiThread { generateButton.isEnabled = true }
            }
        }
    }

    private fun copyTree(source: DocumentFile, destination: File) {
        if (source.isDirectory) {
            destination.mkdirs()
            source.listFiles().forEach { child ->
                val name = child.name ?: return@forEach
                copyTree(child, File(destination, name))
            }
        } else {
            contentResolver.openInputStream(source.uri)?.use { input ->
                destination.parentFile?.mkdirs()
                destination.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Не удалось прочитать ${source.name}")
        }
    }

    private fun addImage(uri: Uri, flags: Int) {
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
            if (!imageUris.contains(uri.toString())) imageUris.add(uri.toString())
        } catch (_: SecurityException) { status.text = "Не удалось сохранить доступ к одному из файлов." }
    }

    private fun saveGallery() {
        prefs.edit().putStringSet("gallery_uris", imageUris.toSet()).apply()
        status.text = "Изображений в локальной галерее: ${imageUris.size}"
    }

    private fun renderGallery() {
        gallery.removeAllViews()
        imageUris.toList().forEach { value ->
            val image = ImageView(this).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = resources.displayMetrics.widthPixels / 2 - 36
                    height = resources.displayMetrics.widthPixels / 2 - 36
                    setMargins(5, 5, 5, 5)
                }
                scaleType = ImageView.ScaleType.CENTER_CROP
                try {
                    setImageURI(Uri.parse(value))
                    setOnClickListener {
                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(value), "image/*")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(viewIntent, "Открыть изображение"))
                    }
                    setOnLongClickListener {
                        imageUris.remove(value); saveGallery(); renderGallery(); true
                    }
                } catch (_: Exception) { visibility = View.GONE }
            }
            gallery.addView(image)
        }
        if (imageUris.isEmpty()) status.text = "Пока нет изображений. Импортируй файлы для локальной галереи."
    }

    override fun onDestroy() { executor.shutdown(); super.onDestroy() }

    companion object {
        private const val REQUEST_MODEL_FOLDER = 4101
        private const val REQUEST_IMAGES = 4102
    }
}
