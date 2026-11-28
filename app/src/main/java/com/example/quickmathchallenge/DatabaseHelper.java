package com.example.quickmathchallenge;

import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * จัดการฐานข้อมูล SQLite ของตารางคะแนนสูงสุด (คนที่ 5)
 *
 * วิธีใช้จาก Activity อื่น:
 *   DatabaseHelper db = DatabaseHelper.getInstance(context);
 *   db.addScore(name, score, rating);   // GameActivity ตอนกดบันทึกคะแนน
 *   db.getAllScores();                  // HighScoreActivity
 *   db.deleteScore(id);                 // HighScoreActivity หลังยืนยันใน AlertDialog
 *
 * ทุกเมธอดเป็น synchronous: งานเล็กๆ (insert 1 แถว) เรียกบน main thread ได้
 * ส่วนการโหลดทั้งตารางควรเรียกจาก background thread (HighScoreActivity ทำไว้แล้ว)
 */
public final class DatabaseHelper extends SQLiteOpenHelper {

    private static final String TAG = "DatabaseHelper";

    private static final String DATABASE_NAME = "quick_math.db";
    /**
     * เพิ่มเลขนี้ทุกครั้งที่แก้โครงสร้างตาราง แล้วเขียนขั้นตอนอัปเกรดใน onUpgrade()
     * ประวัติเวอร์ชัน:
     *   1 = ตาราง high_scores (_id, name, score, rating, created_at)
     */
    private static final int DATABASE_VERSION = 1;

    // ===== ชื่อตารางและคอลัมน์ (ใช้ค่าคงที่ทุกที่ ห้ามพิมพ์ชื่อตรงๆ ในโค้ด) =====
    public static final String TABLE_SCORES = "high_scores";
    public static final String COL_ID = "_id";
    public static final String COL_NAME = "name";
    public static final String COL_SCORE = "score";
    public static final String COL_RATING = "rating";
    public static final String COL_CREATED_AT = "created_at";

    static final String SQL_CREATE_SCORES =
            "CREATE TABLE " + TABLE_SCORES + " ("
                    + COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + COL_NAME + " TEXT NOT NULL, "
                    + COL_SCORE + " INTEGER NOT NULL CHECK (" + COL_SCORE + " >= 0), "
                    + COL_RATING + " INTEGER NOT NULL CHECK (" + COL_RATING + " BETWEEN "
                    + ScoreItem.MIN_RATING + " AND " + ScoreItem.MAX_RATING + "), "
                    + COL_CREATED_AT + " INTEGER NOT NULL)";

    static final String SQL_CREATE_RANK_INDEX =
            "CREATE INDEX idx_" + TABLE_SCORES + "_rank ON " + TABLE_SCORES + " ("
                    + COL_SCORE + " DESC, " + COL_RATING + " DESC, " + COL_CREATED_AT + " ASC)";

    /** ลำดับอันดับ: คะแนนมากก่อน → ดาวมากก่อน → ใครทำได้ก่อนอยู่บน */
    static final String ORDER_BY_RANK =
            COL_SCORE + " DESC, " + COL_RATING + " DESC, " + COL_CREATED_AT + " ASC, " + COL_ID + " ASC";

    private static final String[] ALL_COLUMNS =
            {COL_ID, COL_NAME, COL_SCORE, COL_RATING, COL_CREATED_AT};

    // ===== คิวคะแนนชั่วคราวของ GameActivity (คนที่ 4) =====
    // ค่าเหล่านี้ต้องตรงกับค่าคงที่ PENDING_PREFS / KEY_PENDING_SCORES / FIELD_* ใน GameActivity
    // เพื่อย้ายคะแนนที่ถูกเก็บไว้ก่อนเชื่อมฐานข้อมูลเข้ามาใน SQLite ไม่ให้หาย
    static final String PENDING_PREFS = "PendingGameScores";
    static final String KEY_PENDING_SCORES = "scores";
    static final String FIELD_NAME = "name";
    static final String FIELD_SCORE = "score";
    static final String FIELD_RATING = "rating";

    private static volatile DatabaseHelper instance;

    /** ใช้ instance เดียวทั้งแอป ป้องกันการเปิดฐานข้อมูลซ้อนกันหลายตัว */
    @NonNull
    public static DatabaseHelper getInstance(@NonNull Context context) {
        DatabaseHelper local = instance;
        if (local == null) {
            synchronized (DatabaseHelper.class) {
                local = instance;
                if (local == null) {
                    // ใช้ ApplicationContext กัน Activity รั่ว (memory leak)
                    local = new DatabaseHelper(context.getApplicationContext());
                    instance = local;
                }
            }
        }
        return local;
    }

    private DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(SQL_CREATE_SCORES);
        db.execSQL(SQL_CREATE_RANK_INDEX);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // อัปเกรดทีละขั้นโดยไม่ลบข้อมูลเดิมของผู้เล่น ตัวอย่างเมื่อขึ้นเวอร์ชัน 2:
        //
        // if (oldVersion < 2) {
        //     db.execSQL("ALTER TABLE " + TABLE_SCORES + " ADD COLUMN difficulty INTEGER NOT NULL DEFAULT 0");
        // }
        // if (oldVersion < 3) { ... }
    }

    // =====================================================================
    // เพิ่ม
    // =====================================================================

    /**
     * บันทึกคะแนนใหม่
     *
     * @param name   ชื่อผู้เล่น (ตัดช่องว่างหัวท้าย ต้องไม่ว่าง)
     * @param score  คะแนน (ต้องไม่ติดลบ)
     * @param rating จำนวนดาว จะถูกบีบให้อยู่ในช่วง 1–5
     * @return id ของแถวที่เพิ่ม
     * @throws IllegalArgumentException ถ้าชื่อว่างหรือคะแนนติดลบ
     * @throws android.database.SQLException ถ้าเขียนลงฐานข้อมูลไม่สำเร็จ
     */
    public long addScore(String name, int score, int rating) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) throw new IllegalArgumentException("name is empty");
        if (score < 0) throw new IllegalArgumentException("score < 0");
        return insertScore(getWritableDatabase(), cleanName, score, ScoreItem.clampRating(rating));
    }

    private static long insertScore(SQLiteDatabase db, String name, int score, int rating) {
        ContentValues values = new ContentValues();
        values.put(COL_NAME, name);
        values.put(COL_SCORE, score);
        values.put(COL_RATING, rating);
        values.put(COL_CREATED_AT, System.currentTimeMillis());
        return db.insertOrThrow(TABLE_SCORES, null, values);
    }

    // =====================================================================
    // อ่าน
    // =====================================================================

    /** คะแนนทั้งหมด เรียงจากมากไปน้อย */
    @NonNull
    public List<ScoreItem> getAllScores() {
        return queryScores(null);
    }

    /** เฉพาะ N อันดับแรก (เผื่อทำหน้า Top 10 หรือโชว์อันดับในหน้าเกม) */
    @NonNull
    public List<ScoreItem> getTopScores(int limit) {
        if (limit <= 0) return new ArrayList<>();
        return queryScores(String.valueOf(limit));
    }

    /** คะแนนสูงสุดที่เคยทำได้ ถ้ายังไม่มีข้อมูลคืนค่า 0 (เผื่อทำ "New Record!") */
    public int getHighestScore() {
        List<ScoreItem> top = getTopScores(1);
        return top.isEmpty() ? 0 : top.get(0).getScore();
    }

    public long getScoreCount() {
        return DatabaseUtils.queryNumEntries(getReadableDatabase(), TABLE_SCORES);
    }

    @NonNull
    private List<ScoreItem> queryScores(String limit) {
        List<ScoreItem> items = new ArrayList<>();
        try (Cursor c = getReadableDatabase().query(TABLE_SCORES, ALL_COLUMNS,
                null, null, null, null, ORDER_BY_RANK, limit)) {
            int iId = c.getColumnIndexOrThrow(COL_ID);
            int iName = c.getColumnIndexOrThrow(COL_NAME);
            int iScore = c.getColumnIndexOrThrow(COL_SCORE);
            int iRating = c.getColumnIndexOrThrow(COL_RATING);
            int iCreated = c.getColumnIndexOrThrow(COL_CREATED_AT);
            while (c.moveToNext()) {
                items.add(new ScoreItem(
                        c.getLong(iId),
                        c.getString(iName),
                        c.getInt(iScore),
                        c.getInt(iRating),
                        c.getLong(iCreated)));
            }
        }
        return items;
    }

    // =====================================================================
    // ลบ
    // =====================================================================

    /** ลบคะแนนตาม id คืนค่า true ถ้ามีแถวถูกลบจริง */
    public boolean deleteScore(long id) {
        return getWritableDatabase().delete(TABLE_SCORES, COL_ID + " = ?",
                new String[]{String.valueOf(id)}) > 0;
    }

    /** ลบทั้งหมด (เผื่อทำปุ่มล้างตารางในอนาคต) คืนจำนวนแถวที่ถูกลบ */
    public int deleteAllScores() {
        return getWritableDatabase().delete(TABLE_SCORES, null, null);
    }

    // =====================================================================
    // ย้ายคะแนนจากคิวชั่วคราวของ GameActivity
    // =====================================================================

    /**
     * ย้ายคะแนนที่ GameActivity เคยเก็บไว้ใน SharedPreferences (ช่วงก่อนเชื่อมฐานข้อมูล)
     * เข้ามาใน SQLite แล้วลบออกจากคิว เรียกซ้ำได้ ถ้าไม่มีคิวจะไม่ทำอะไร
     *
     * @return จำนวนคะแนนที่ย้ายสำเร็จ
     */
    public synchronized int importPendingScores(@NonNull Context context) {
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PENDING_PREFS, Context.MODE_PRIVATE);
        String raw;
        try {
            raw = prefs.getString(KEY_PENDING_SCORES, null);
        } catch (ClassCastException e) {
            Log.w(TAG, "Pending score queue has an unexpected type", e);
            return 0;
        }
        if (raw == null || raw.isEmpty()) return 0;

        JSONArray queue;
        try {
            queue = new JSONArray(raw);
        } catch (JSONException e) {
            // ไม่ลบทิ้ง เผื่อทีมต้องการตรวจข้อมูลที่เสีย
            Log.w(TAG, "Pending score queue is not valid JSON", e);
            return 0;
        }

        int imported = 0;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (int i = 0; i < queue.length(); i++) {
                JSONObject item = queue.optJSONObject(i);
                if (item == null) continue;
                String name = item.optString(FIELD_NAME, "").trim();
                int score = item.optInt(FIELD_SCORE, -1);
                int rating = item.optInt(FIELD_RATING, ScoreItem.MIN_RATING);
                if (name.isEmpty() || score < 0) continue; // ข้ามรายการที่ข้อมูลไม่ครบ
                insertScore(db, name, score, ScoreItem.clampRating(rating));
                imported++;
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }

        // ระหว่างย้าย อาจมีคะแนนใหม่ถูกต่อท้ายคิว: เก็บส่วนที่ยังไม่ได้ย้ายไว้ ไม่ลบทิ้ง
        String latest = prefs.getString(KEY_PENDING_SCORES, null);
        SharedPreferences.Editor editor = prefs.edit();
        if (raw.equals(latest)) {
            editor.remove(KEY_PENDING_SCORES);
        } else {
            editor.putString(KEY_PENDING_SCORES, remainingQueue(latest, queue.length()));
        }
        editor.commit();
        return imported;
    }

    private static String remainingQueue(String latest, int alreadyImported) {
        if (latest == null) return new JSONArray().toString();
        try {
            JSONArray all = new JSONArray(latest);
            JSONArray rest = new JSONArray();
            for (int i = alreadyImported; i < all.length(); i++) rest.put(all.get(i));
            return rest.toString();
        } catch (JSONException e) {
            return latest;
        }
    }
}
