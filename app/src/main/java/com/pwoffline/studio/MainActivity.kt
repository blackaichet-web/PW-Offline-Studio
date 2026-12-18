package com.pwoffline.studio

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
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

class MainActivity : Activity() {
    private lateinit var gallery: GridLayout
    private lateinit var status: TextView
    private val prefs by lazy { getSharedPreferences("pw_offline", MODE_PRIVATE) }
    private val imageUris = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        imageUris.addAll(prefs.getStringSet("gallery_uris", emptySet()).orEmpty())
        buildScreen()
        renderGallery()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22, 30, 22, 24)
            setBackgroundColor(Color.rgb(15, 17, 24))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(label("PW OFFLINE STUDIO", 25f, Color.WHITE, true))
        content.addView(label("Локальная студия изображений", 15f, Color.LTGRAY, false))
        content.addView(label("Промпт", 14f, Color.WHITE, true))
        val prompt = EditText(this).apply {
            hint = "Опиши изображение..."
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            textSize = 15f
            minLines = 3
            gravity = Gravity.TOP
            setPadding(14, 12, 14, 12)
            setBackgroundColor(Color.rgb(35, 38, 49))
        }
        content.addView(prompt, params())
        content.addView(label("Модель и офлайн-режим", 18f, Color.WHITE, true))
        val modelButton = button("Выбрать папку с моделью") { chooseModelFolder() }
        content.addView(modelButton, params())
        content.addView(label("Пока приложение не содержит подключённого AI-движка. Выбор папки сохранит доступ к ней, но сам по себе не запускает генерацию.", 13f, Color.rgb(255, 202, 120), false))
        content.addView(label("Локальная галерея", 18f, Color.WHITE, true))
        content.addView(button("Импортировать изображения") { importImages() }, params())
        status = label("Галерея хранится на этом устройстве.", 13f, Color.LTGRAY, false)
        content.addView(status)
        gallery = GridLayout(this).apply { columnCount = 2 }
        content.addView(gallery, params())
        content.addView(label("Генерация станет доступна после интеграции и тестирования нативного движка.", 13f, Color.LTGRAY, false))
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 12, 0, 12)
        }

    private fun params() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = 10 }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        setOnClickListener { action() }
    }

    private fun chooseModelFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        startActivityForResult(intent, REQUEST_MODEL_FOLDER)
    }

    private fun importImages() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, REQUEST_IMAGES)
    }

    @Deprecated("Handled for compatibility with the minimum Android version")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            REQUEST_MODEL_FOLDER -> {
                data.data?.let { uri ->
                    val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    contentResolver.takePersistableUriPermission(uri, flags)
                    prefs.edit().putString("model_tree_uri", uri.toString()).apply()
                    inspectModelFolder(uri)
                }
            }
            REQUEST_IMAGES -> {
                val flags = data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION
                data.clipData?.let { clip ->
                    for (i in 0 until clip.itemCount) addImage(clip.getItemAt(i).uri, flags)
                } ?: data.data?.let { addImage(it, flags) }
                saveGallery()
                renderGallery()
            }
        }
    }

    private fun inspectModelFolder(uri: Uri) {
        val folder = DocumentFile.fromTreeUri(this, uri)
        if (folder == null || !folder.isDirectory) {
            status.text = "Не удалось открыть выбранную папку модели."
            return
        }
        val required = listOf("text_encoder.mnn", "unet.mnn", "vae_decoder.mnn", "tokenizer.mtok")
        val present = folder.listFiles().mapNotNull { it.name }.toSet()
        val missing = required.filterNot { present.contains(it) }
        status.text = if (missing.isEmpty()) {
            "Файлы модели найдены. Нативный движок MNN пока не подключён."
        } else {
            "Папка выбрана. Не найдены: ${missing.joinToString()}"
        }
    }

    private fun addImage(uri: Uri, flags: Int) {
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
            if (!imageUris.contains(uri.toString())) imageUris.add(uri.toString())
        } catch (_: SecurityException) {
            status.text = "Не удалось сохранить доступ к одному из файлов."
        }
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
                        imageUris.remove(value)
                        saveGallery()
                        renderGallery()
                        true
                    }
                } catch (_: Exception) { visibility = View.GONE }
            }
            gallery.addView(image)
        }
        if (imageUris.isEmpty()) status.text = "Пока нет изображений. Импортируй файлы для локальной галереи."
    }

    companion object {
        private const val REQUEST_MODEL_FOLDER = 4101
        private const val REQUEST_IMAGES = 4102
    }
}
