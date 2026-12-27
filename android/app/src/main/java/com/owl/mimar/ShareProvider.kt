// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * مزوّد مشاركة بسيط بلا مكتبات خارجية: يخدم ملفات cacheDir/share للقراءة فقط
 * عبر content://com.owl.mimar.share/<name> مع حماية من تجاوز المسار.
 * في البيان exported=false: لا يصل إليه تطبيق آخر إلا بمنح مؤقت
 * (FLAG_GRANT_READ_URI_PERMISSION) في نية المشاركة التي يختارها المستخدم،
 * والاسم عشوائي غير قابل للتخمين وتُحذف الملفات السابقة عند كل مشاركة.
 */
class ShareProvider : ContentProvider() {
    private fun fileFor(uri: Uri): File {
        val ctx = context ?: throw FileNotFoundException("no context")
        val dir = File(ctx.cacheDir, "share").canonicalFile
        val name = safeShareFileName(uri.lastPathSegment ?: "")
        val f = File(dir, name).canonicalFile
        if (f.parentFile != dir) throw FileNotFoundException("bad path")
        return f
    }
    override fun onCreate(): Boolean = true
    override fun getType(uri: Uri): String = shareMimeFor(uri.lastPathSegment ?: "")
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("read only")
        val f = fileFor(uri)
        if (!f.isFile) throw FileNotFoundException(f.name)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = fileFor(uri)
        val cols = projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cur = MatrixCursor(cols.toTypedArray())
        cur.addRow(cols.map { when (it) {
            OpenableColumns.DISPLAY_NAME -> f.name
            OpenableColumns.SIZE -> if (f.isFile) f.length() else 0L
            else -> null } })
        return cur
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?,
                        selectionArgs: Array<out String>?): Int = 0
}
