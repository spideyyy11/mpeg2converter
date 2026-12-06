package com.example.mpeg2converter

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlin.math.abs

class MainActivity : Activity() {
    private val pickCode = 1
    private val saveCode = 2
    private var inUri: Uri? = null
    private var inName = "video"

    private lateinit var info: TextView
    private lateinit var status: TextView
    private lateinit var pickBtn: Button
    private lateinit var convertBtn: Button
    private lateinit var cancelBtn: Button
    private lateinit var bar: ProgressBar

    @Volatile private var duration = 0.0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val pad = (20 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        fun text(t: String, size: Float): TextView = TextView(this).apply {
            this.text = t
            textSize = size
            setPadding(0, pad / 2, 0, pad / 2)
        }
        fun button(t: String, onClick: () -> Unit): Button = Button(this).apply {
            this.text = t
            setOnClickListener { onClick() }
        }

        root.addView(text("MPEG-2 Converter", 24f))
        root.addView(text("Any video to MPEG-2 at 360p, quality 3, 24-30 fps. Stays on your phone.", 14f))
        pickBtn = button("Choose video") { pickVideo() }
        root.addView(pickBtn)
        info = text("No video chosen.", 14f)
        root.addView(info)
        convertBtn = button("Convert") { chooseOutput() }
        convertBtn.isEnabled = false
        root.addView(convertBtn)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            visibility = View.GONE
        }
        root.addView(bar)
        status = text("", 14f)
        root.addView(status)
        cancelBtn = button("Cancel") { FFmpegKit.cancel() }
        cancelBtn.visibility = View.GONE
        root.addView(cancelBtn)

        setContentView(root)
    }

    private fun pickVideo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
        }
        startActivityForResult(i, pickCode)
    }

    private fun chooseOutput() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/mpeg"
            putExtra(Intent.EXTRA_TITLE, inName.substringBeforeLast('.') + "_mpeg2.mpg")
        }
        startActivityForResult(i, saveCode)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == pickCode) {
            inUri = uri
            var size = 0L
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (c.moveToFirst()) {
                    if (n >= 0) inName = c.getString(n) ?: inName
                    if (s >= 0) size = c.getLong(s)
                }
            }
            info.text = "$inName  (${size / 1048576} MB)"
            convertBtn.isEnabled = true
            status.text = ""
        } else if (requestCode == saveCode) {
            startConversion(uri)
        }
    }

    private fun setBusy(busy: Boolean) {
        pickBtn.isEnabled = !busy
        convertBtn.isEnabled = !busy
        cancelBtn.visibility = if (busy) View.VISIBLE else View.GONE
        bar.visibility = if (busy) View.VISIBLE else View.GONE
    }

    // MPEG-2 only allows these frame rates, so snap to the nearest one in 24-30.
    private fun pickFps(src: Double): String {
        val rates = listOf(
            "24000/1001" to 23.976, "24" to 24.0, "25" to 25.0,
            "30000/1001" to 29.97, "30" to 30.0
        )
        val v = src.coerceIn(23.976, 30.0)
        return rates.minByOrNull { abs(it.second - v) }!!.first
    }

    private fun parseRate(s: String?): Double {
        if (s.isNullOrBlank()) return 30.0
        val p = s.split("/")
        val n = p[0].toDoubleOrNull() ?: return 30.0
        val d = if (p.size > 1) (p[1].toDoubleOrNull() ?: 1.0) else 1.0
        return if (n == 0.0 || d == 0.0) 30.0 else n / d
    }

    private fun startConversion(outUri: Uri) {
        val src = inUri ?: return
        setBusy(true)
        bar.progress = 0
        status.text = "Reading video info…"

        Thread {
            var fps = 30.0
            try {
                val probePath = FFmpegKitConfig.getSafParameterForRead(this, src)
                val mi = FFprobeKit.getMediaInformation(probePath).mediaInformation
                duration = mi?.duration?.toDoubleOrNull() ?: 0.0
                val v = mi?.streams?.firstOrNull { it.type == "video" }
                fps = parseRate(v?.averageFrameRate)
            } catch (_: Exception) {
                duration = 0.0
            }

            val inPath = FFmpegKitConfig.getSafParameterForRead(this, src)
            val outPath = FFmpegKitConfig.getSafParameterForWrite(this, outUri)
            val args = arrayOf(
                "-y", "-i", inPath,
                "-map", "0:v:0", "-map", "0:a:0?",
                "-vf", "scale='if(gte(iw,ih),-2,360)':'if(gte(iw,ih),360,-2)',setsar=1,format=yuv420p",
                "-r", pickFps(fps),
                "-c:v", "mpeg2video", "-q:v", "3", "-g", "15", "-bf", "2",
                "-c:a", "mp2", "-b:a", "192k", "-ar", "48000", "-ac", "2",
                "-f", "mpeg", outPath
            )
            runOnUiThread { status.text = "Converting… 0%" }

            FFmpegKit.executeWithArgumentsAsync(args, { session ->
                val code = session.returnCode
                val msg: String
                if (ReturnCode.isSuccess(code)) {
                    msg = "Done. Saved as the file you chose."
                } else {
                    try { DocumentsContract.deleteDocument(contentResolver, outUri) } catch (_: Exception) {}
                    msg = if (ReturnCode.isCancel(code)) {
                        "Cancelled."
                    } else {
                        "Failed. " + (session.allLogsAsString ?: "").takeLast(300)
                    }
                }
                runOnUiThread {
                    status.text = msg
                    if (ReturnCode.isSuccess(code)) bar.progress = 1000
                    setBusy(false)
                }
            }, null, { stats ->
                if (duration > 0) {
                    val p = (stats.time.toDouble() / 1000.0 / duration).coerceIn(0.0, 1.0)
                    runOnUiThread {
                        bar.progress = (p * 1000).toInt()
                        status.text = "Converting… ${(p * 100).toInt()}%"
                    }
                }
            })
        }.start()
    }
}
