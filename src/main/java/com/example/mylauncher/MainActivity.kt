package com.example.mylauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.SoundPool
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.io.File

// Easy things to tweak
private const val COLUMNS = 4
private const val ICON_DP = 56
private const val TEXT_SP = 12f

private const val PICK_ICON = 1
private const val PICK_FONT = 2
private const val PICK_SOUND = 3

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("custom", MODE_PRIVATE) }
    private var apps = listOf<ResolveInfo>()
    private lateinit var grid: GridView
    private val soundPool = SoundPool.Builder().setMaxStreams(4).build()
    private var soundId = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        val settings = Button(this).apply {
            text = "Font & sound"
            setOnClickListener { showSettings() }
        }
        grid = GridView(this).apply { numColumns = COLUMNS }
        root.addView(settings)
        root.addView(grid)
        setContentView(root)

        grid.setOnItemClickListener { _, _, i, _ ->
            if (soundId != 0) soundPool.play(soundId, 1f, 1f, 1, 0, 1f)
            val info = apps[i].activityInfo
            startActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(info.packageName, info.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        grid.setOnItemLongClickListener { _, _, i, _ -> editApp(apps[i]); true }
        loadSound()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        soundPool.release()
        super.onDestroy()
    }

    private fun key(app: ResolveInfo) = app.activityInfo.packageName + "_" + app.activityInfo.name

    private fun label(app: ResolveInfo): String =
        prefs.getString("name_" + key(app), null) ?: app.loadLabel(packageManager).toString()

    private fun icon(app: ResolveInfo): Drawable {
        val file = File(filesDir, "icon_" + key(app))
        if (file.exists()) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val options = BitmapFactory.Options().apply {
                inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 256)
            }
            BitmapFactory.decodeFile(file.path, options)?.let { return BitmapDrawable(resources, it) }
        }
        return app.loadIcon(packageManager)
    }

    private fun font(): Typeface {
        val file = File(filesDir, "font")
        return try {
            if (file.exists()) Typeface.createFromFile(file) else Typeface.DEFAULT
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
    }

    private fun loadSound() {
        if (soundId != 0) soundPool.unload(soundId)
        val file = File(filesDir, "sound")
        soundId = if (file.exists()) soundPool.load(file.path, 1) else 0
    }

    private fun refresh() {
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(query, 0).sortedBy { label(it).lowercase() }
        val typeface = font()
        val size = (ICON_DP * resources.displayMetrics.density).toInt()

        grid.adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(i: Int) = apps[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val cell = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(8, 24, 8, 24)
                }
                val image = ImageView(this@MainActivity).apply { setImageDrawable(icon(apps[i])) }
                val name = TextView(this@MainActivity).apply {
                    text = label(apps[i])
                    this.typeface = typeface
                    textSize = TEXT_SP
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
                cell.addView(image, LinearLayout.LayoutParams(size, size))
                cell.addView(name)
                return cell
            }
        }
    }

    private fun editApp(app: ResolveInfo) {
        val key = key(app)
        AlertDialog.Builder(this)
            .setTitle(label(app))
            .setItems(arrayOf("Rename", "Change icon", "Reset")) { _, choice ->
                when (choice) {
                    0 -> rename(app)
                    1 -> {
                        prefs.edit().putString("pending", "icon_$key").apply()
                        pick("image/*", PICK_ICON)
                    }
                    2 -> {
                        prefs.edit().remove("name_$key").apply()
                        File(filesDir, "icon_$key").delete()
                        refresh()
                    }
                }
            }
            .show()
    }

    private fun rename(app: ResolveInfo) {
        val input = EditText(this).apply { setText(label(app)) }
        AlertDialog.Builder(this)
            .setTitle("New name")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit().putString("name_" + key(app), input.text.toString()).apply()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSettings() {
        val options = arrayOf("Choose font (.ttf)", "Choose tap sound", "Reset font", "Reset sound")
        AlertDialog.Builder(this)
            .setItems(options) { _, choice ->
                when (choice) {
                    0 -> pick("*/*", PICK_FONT)
                    1 -> pick("audio/*", PICK_SOUND)
                    2 -> { File(filesDir, "font").delete(); refresh() }
                    3 -> { File(filesDir, "sound").delete(); loadSound() }
                }
            }
            .show()
    }

    private fun pick(type: String, request: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(type)
        startActivityForResult(intent, request)
    }

    private fun copy(uri: Uri, fileName: String) {
        contentResolver.openInputStream(uri)?.use { input ->
            File(filesDir, fileName).outputStream().use { input.copyTo(it) }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            PICK_ICON -> copy(uri, prefs.getString("pending", null) ?: return)
            PICK_FONT -> copy(uri, "font")
            PICK_SOUND -> { copy(uri, "sound"); loadSound() }
        }
        refresh()
    }
}
