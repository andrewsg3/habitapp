package dev.habitsync.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class HttpException(val code: Int, message: String) : Exception("Google API error $code: $message")

/** Minimal client for the bits of the Sheets v4 and Drive v3 REST APIs we use. */
class GoogleApi(private val accessToken: String) {

    private val sheets = "https://sheets.googleapis.com/v4/spreadsheets".toHttpUrl()
    private val drive = "https://www.googleapis.com/drive/v3/files".toHttpUrl()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** True if the spreadsheet exists and we can still access it (not deleted). */
    suspend fun spreadsheetExists(id: String): Boolean = try {
        val o = call("GET", sheets.newBuilder().addPathSegment(id).addQueryParameter("fields", "spreadsheetId").build())
        o.has("spreadsheetId")
    } catch (e: HttpException) {
        if (e.code == 404 || e.code == 403) false else throw e
    }

    /** Finds a spreadsheet this app created earlier (drive.file only lets us see our own files). */
    suspend fun findSpreadsheet(title: String): String? {
        val q = "name = '${title.replace("'", "\\'")}' and " +
            "mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false"
        val url = drive.newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("orderBy", "createdTime")
            .addQueryParameter("fields", "files(id)")
            .build()
        val files = call("GET", url).optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    /** Sheet id and current column count of the tab called [title], or null if there is none. */
    suspend fun sheetColumns(id: String, title: String): Pair<Int, Int>? {
        val url = sheets.newBuilder().addPathSegment(id)
            .addQueryParameter("fields", "sheets.properties(sheetId,title,gridProperties.columnCount)").build()
        val arr = call("GET", url).optJSONArray("sheets") ?: return null
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i).getJSONObject("properties")
            if (p.optString("title") == title) {
                return p.getInt("sheetId") to p.optJSONObject("gridProperties")!!.optInt("columnCount")
            }
        }
        return null
    }

    suspend fun createSpreadsheet(body: JSONObject): String =
        call("POST", sheets, body).getString("spreadsheetId")

    suspend fun batchUpdate(id: String, requests: JSONArray) {
        if (requests.length() == 0) return
        call("POST", sheets.newBuilder().addPathSegment("$id:batchUpdate").build(),
            JSONObject().put("requests", requests))
    }

    /** Reads several ranges. Booleans come back as Boolean, dates as their formatted strings. */
    suspend fun getValues(id: String, ranges: List<String>): List<List<List<Any?>>> {
        val url = sheets.newBuilder().addPathSegment(id).addPathSegment("values:batchGet").apply {
            ranges.forEach { addQueryParameter("ranges", it) }
            addQueryParameter("valueRenderOption", "UNFORMATTED_VALUE")
            addQueryParameter("dateTimeRenderOption", "FORMATTED_STRING")
        }.build()
        val vrs = call("GET", url).optJSONArray("valueRanges") ?: JSONArray()
        return (0 until vrs.length()).map { i ->
            val rows = vrs.getJSONObject(i).optJSONArray("values") ?: JSONArray()
            (0 until rows.length()).map { r ->
                val row = rows.getJSONArray(r)
                (0 until row.length()).map { c -> row.opt(c).takeUnless { it == JSONObject.NULL } }
            }
        }
    }

    /** Writes values as if typed by a user (so "2026-12-04" becomes a date and "=..." a formula). */
    suspend fun updateValues(id: String, data: List<Pair<String, List<List<Any>>>>) {
        if (data.isEmpty()) return
        val arr = JSONArray()
        data.forEach { (range, rows) -> arr.put(JSONObject().put("range", range).put("values", toJson(rows))) }
        call("POST", sheets.newBuilder().addPathSegment(id).addPathSegment("values:batchUpdate").build(),
            JSONObject().put("valueInputOption", "USER_ENTERED").put("data", arr))
    }

    suspend fun appendValues(id: String, range: String, rows: List<List<Any>>) {
        if (rows.isEmpty()) return
        val url = sheets.newBuilder().addPathSegment(id).addPathSegment("values")
            .addPathSegment("$range:append")
            .addQueryParameter("valueInputOption", "USER_ENTERED")
            .addQueryParameter("insertDataOption", "OVERWRITE")
            .build()
        call("POST", url, JSONObject().put("values", toJson(rows)))
    }

    private fun toJson(rows: List<List<Any>>) = JSONArray(rows.map { JSONArray(it) })

    private suspend fun call(method: String, url: HttpUrl, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .method(method, body?.toString()?.toRequestBody(jsonType))
                .build()
            client.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(text).getJSONObject("error").getString("message") }
                        .getOrDefault(text.take(200))
                    throw HttpException(resp.code, msg)
                }
                if (text.isBlank()) JSONObject() else JSONObject(text)
            }
        }

    companion object {
        private val client = OkHttpClient()
    }
}
