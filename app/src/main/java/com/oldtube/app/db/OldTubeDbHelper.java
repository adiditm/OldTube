package com.oldtube.app.db;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.oldtube.app.R;
import com.oldtube.app.model.PlaylistModel;
import com.oldtube.app.model.VideoItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Local SQLite database for Watch History, Search History, and Offline/Local Playlists.
 */
public class OldTubeDbHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "oldtube.db";
    private static final int DB_VERSION = 2;

    private static volatile OldTubeDbHelper instance;
    private final Context appContext;

    public static OldTubeDbHelper getInstance(Context context) {
        if (instance == null) {
            synchronized (OldTubeDbHelper.class) {
                if (instance == null) {
                    instance = new OldTubeDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private OldTubeDbHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
        this.appContext = context.getApplicationContext();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE watch_history (" +
                "video_id TEXT PRIMARY KEY, " +
                "title TEXT NOT NULL, " +
                "channel_name TEXT, " +
                "thumbnail_url TEXT, " +
                "duration_sec INTEGER DEFAULT 0, " +
                "upload_date TEXT, " +
                "last_position_ms INTEGER DEFAULT 0, " +
                "watched_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE search_history (" +
                "query TEXT PRIMARY KEY, " +
                "searched_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE local_playlists (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "title TEXT NOT NULL, " +
                "description TEXT, " +
                "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE local_playlist_items (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "playlist_id INTEGER NOT NULL, " +
                "video_id TEXT NOT NULL, " +
                "title TEXT NOT NULL, " +
                "channel_name TEXT, " +
                "thumbnail_url TEXT, " +
                "duration_sec INTEGER DEFAULT 0, " +
                "upload_date TEXT, " +
                "added_at INTEGER NOT NULL, " +
                "UNIQUE(playlist_id, video_id))");

        // Default local playlist so user can save videos immediately
        ContentValues cv = new ContentValues();
        cv.put("title", appContext.getString(R.string.default_local_playlist_title));
        cv.put("description", appContext.getString(R.string.default_local_playlist_desc));
        cv.put("created_at", System.currentTimeMillis());
        db.insert("local_playlists", null, cv);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE watch_history ADD COLUMN upload_date TEXT");
            } catch (Exception ignored) {
            }
            try {
                db.execSQL("ALTER TABLE local_playlist_items ADD COLUMN upload_date TEXT");
            } catch (Exception ignored) {
            }
        }
    }

    // --- Watch History ---

    public synchronized void recordWatch(VideoItem video, long positionMs) {
        if (video == null || video.videoId == null || video.videoId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("video_id", video.videoId);
        cv.put("title", video.title != null ? video.title : "Video");
        cv.put("channel_name", video.channelName != null ? video.channelName : "");
        cv.put("thumbnail_url", video.thumbnailUrl != null ? video.thumbnailUrl : "");
        cv.put("duration_sec", video.durationSec);
        cv.put("upload_date", video.uploadDate != null ? video.uploadDate : "");
        cv.put("last_position_ms", Math.max(0L, positionMs));
        cv.put("watched_at", System.currentTimeMillis());
        db.insertWithOnConflict("watch_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized void updateWatchPosition(String videoId, long positionMs) {
        if (videoId == null || videoId.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("last_position_ms", Math.max(0L, positionMs));
        cv.put("watched_at", System.currentTimeMillis());
        db.update("watch_history", cv, "video_id = ?", new String[]{videoId});
    }

    public synchronized long getSavedPosition(String videoId) {
        if (videoId == null || videoId.isEmpty()) return 0L;
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("watch_history", new String[]{"last_position_ms"},
                "video_id = ?", new String[]{videoId}, null, null, null)) {
            if (c.moveToFirst()) {
                return c.getLong(0);
            }
        }
        return 0L;
    }

    public synchronized List<VideoItem> getWatchHistory(int limit) {
        List<VideoItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("watch_history", null, null, null, null, null,
                "watched_at DESC", limit > 0 ? String.valueOf(limit) : null)) {
            while (c.moveToNext()) {
                VideoItem v = new VideoItem();
                v.videoId = c.getString(c.getColumnIndexOrThrow("video_id"));
                v.title = c.getString(c.getColumnIndexOrThrow("title"));
                v.channelName = c.getString(c.getColumnIndexOrThrow("channel_name"));
                v.thumbnailUrl = c.getString(c.getColumnIndexOrThrow("thumbnail_url"));
                v.durationSec = c.getLong(c.getColumnIndexOrThrow("duration_sec"));
                int upIdx = c.getColumnIndex("upload_date");
                if (upIdx >= 0) v.uploadDate = c.getString(upIdx);
                v.lastPositionMs = c.getLong(c.getColumnIndexOrThrow("last_position_ms"));
                v.watchedAt = c.getLong(c.getColumnIndexOrThrow("watched_at"));
                list.add(v);
            }
        }
        return list;
    }

    public synchronized void deleteWatchHistoryItem(String videoId) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("watch_history", "video_id = ?", new String[]{videoId});
    }

    public synchronized void clearWatchHistory() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("watch_history", null, null);
    }

    // --- Search History ---

    public synchronized void recordSearch(String query) {
        if (query == null) return;
        String trimmed = query.trim();
        if (trimmed.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("query", trimmed);
        cv.put("searched_at", System.currentTimeMillis());
        db.insertWithOnConflict("search_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public synchronized List<String> getSearchHistory(int limit) {
        List<String> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("search_history", new String[]{"query"}, null, null, null, null,
                "searched_at DESC", limit > 0 ? String.valueOf(limit) : null)) {
            while (c.moveToNext()) {
                list.add(c.getString(0));
            }
        }
        return list;
    }

    public synchronized void deleteSearchQuery(String query) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("search_history", "query = ?", new String[]{query});
    }

    public synchronized void clearSearchHistory() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("search_history", null, null);
    }

    // --- Local Playlists ---

    public synchronized long createLocalPlaylist(String title, String description) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("title", title.trim());
        cv.put("description", description != null ? description.trim() : "");
        cv.put("created_at", System.currentTimeMillis());
        return db.insert("local_playlists", null, cv);
    }

    public synchronized void deleteLocalPlaylist(long playlistId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("local_playlist_items", "playlist_id = ?", new String[]{String.valueOf(playlistId)});
            db.delete("local_playlists", "id = ?", new String[]{String.valueOf(playlistId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public synchronized List<PlaylistModel> getLocalPlaylists() {
        List<PlaylistModel> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        String sql = "SELECT p.id, p.title, p.description, " +
                "(SELECT COUNT(*) FROM local_playlist_items i WHERE i.playlist_id = p.id) AS cnt, " +
                "(SELECT i.thumbnail_url FROM local_playlist_items i WHERE i.playlist_id = p.id ORDER BY i.added_at DESC LIMIT 1) AS thumb " +
                "FROM local_playlists p ORDER BY p.created_at ASC";
        try (Cursor c = db.rawQuery(sql, null)) {
            while (c.moveToNext()) {
                PlaylistModel pm = new PlaylistModel(
                        String.valueOf(c.getLong(0)),
                        c.getString(1),
                        c.getString(2),
                        c.getString(4),
                        c.getInt(3),
                        false
                );
                list.add(pm);
            }
        }
        return list;
    }

    public synchronized boolean addVideoToLocalPlaylist(long playlistId, VideoItem video) {
        if (video == null || video.videoId == null || video.videoId.isEmpty()) return false;
        SQLiteDatabase db = getWritableDatabase();
        ContentValues cv = new ContentValues();
        cv.put("playlist_id", playlistId);
        cv.put("video_id", video.videoId);
        cv.put("title", video.title != null ? video.title : "Video");
        cv.put("channel_name", video.channelName != null ? video.channelName : "");
        cv.put("thumbnail_url", video.thumbnailUrl != null ? video.thumbnailUrl : "");
        cv.put("duration_sec", video.durationSec);
        cv.put("upload_date", video.uploadDate != null ? video.uploadDate : "");
        cv.put("added_at", System.currentTimeMillis());
        long rowId = db.insertWithOnConflict("local_playlist_items", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
        return rowId != -1;
    }

    public synchronized void removeVideoFromLocalPlaylist(long playlistId, String videoId) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("local_playlist_items", "playlist_id = ? AND video_id = ?",
                new String[]{String.valueOf(playlistId), videoId});
    }

    public synchronized List<VideoItem> getLocalPlaylistVideos(long playlistId) {
        List<VideoItem> list = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query("local_playlist_items", null, "playlist_id = ?",
                new String[]{String.valueOf(playlistId)}, null, null, "added_at DESC")) {
            while (c.moveToNext()) {
                VideoItem v = new VideoItem();
                v.videoId = c.getString(c.getColumnIndexOrThrow("video_id"));
                v.title = c.getString(c.getColumnIndexOrThrow("title"));
                v.channelName = c.getString(c.getColumnIndexOrThrow("channel_name"));
                v.thumbnailUrl = c.getString(c.getColumnIndexOrThrow("thumbnail_url"));
                v.durationSec = c.getLong(c.getColumnIndexOrThrow("duration_sec"));
                int upIdx = c.getColumnIndex("upload_date");
                if (upIdx >= 0) v.uploadDate = c.getString(upIdx);
                list.add(v);
            }
        }
        return list;
    }
}
