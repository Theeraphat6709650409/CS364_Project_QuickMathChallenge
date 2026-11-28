package com.example.quickmathchallenge;

import android.content.Context;
import android.database.SQLException;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Button;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * หน้าตารางคะแนนสูงสุด (คนที่ 5)
 *
 * - ดึงคะแนนจาก SQLite เรียงจากมากไปน้อย แสดง อันดับ / ชื่อ / คะแนน / ดาว
 * - แตะรายการใดๆ → AlertDialog ยืนยัน → ลบออกจาก SQLite จริง
 * - หมุนจอระหว่างที่ Dialog เปิดอยู่ Dialog จะกลับมาให้ยืนยันต่อ
 * - กด Back → ปิดหน้านี้กลับไป MainActivity (พฤติกรรมปกติของระบบ)
 *
 * ใช้ id จาก activity_high_score.xml ของคนที่ 1: lvHighScores, cardHighScoreList
 */
public class HighScoreActivity extends AppCompatActivity {

    private static final String TAG = "HighScoreActivity";
    private static final String STATE_PENDING_DELETE_ID = "pendingDeleteId";
    private static final long NO_PENDING_DELETE = -1L;
    private static final int EMPTY_TEXT_SIZE_SP = 16;
    private static final int EMPTY_PADDING_DP = 24;

    // งานฐานข้อมูลทำทีละงานบน background thread ไม่ให้หน้าจอค้าง
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    private DatabaseHelper db;
    private ScoreAdapter adapter;
    private ListView lvHighScores;
    private TextView tvEmpty;
    private AlertDialog deleteDialog;
    private long pendingDeleteId = NO_PENDING_DELETE;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_high_score);

        db = DatabaseHelper.getInstance(this);
        lvHighScores = findViewById(R.id.lvHighScores);
        Button btnBack = findViewById(R.id.btnBack);
        btnBack.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        tvEmpty = createEmptyView();

        adapter = new ScoreAdapter(this);
        lvHighScores.setAdapter(adapter);
        lvHighScores.setOnItemClickListener((parent, view, position, id) -> {
            ScoreItem item = adapter.getItem(position);
            if (item != null) showDeleteDialog(item);
        });

        if (savedInstanceState != null) {
            pendingDeleteId = savedInstanceState.getLong(STATE_PENDING_DELETE_ID, NO_PENDING_DELETE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadScores(); // โหลดใหม่ทุกครั้งที่กลับมาหน้านี้ ข้อมูลจะสดเสมอ
    }

    /**
     * layout ของคนที่ 1 ไม่มี TextView สำหรับตอนตารางว่าง จึงสร้างเพิ่มในโค้ด
     * แล้ววางไว้ใน cardHighScoreList ซ้อนกับ ListView (CardView เป็น FrameLayout)
     */
    private TextView createEmptyView() {
        TextView tv = new TextView(this);
        tv.setText(R.string.empty_high_score);
        tv.setGravity(Gravity.CENTER);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, EMPTY_TEXT_SIZE_SP);
        int pad = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP,
                EMPTY_PADDING_DP, getResources().getDisplayMetrics()));
        tv.setPadding(pad, pad, pad, pad);
        tv.setVisibility(View.GONE);

        ViewGroup card = findViewById(R.id.cardHighScoreList);
        card.addView(tv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return tv;
    }

    // =====================================================================
    // โหลดข้อมูล
    // =====================================================================

    private void loadScores() {
        Context appContext = getApplicationContext();
        dbExecutor.execute(() -> {
            List<ScoreItem> items;
            try {
                // ย้ายคะแนนที่ค้างในคิวชั่วคราวของ GameActivity (ถ้ามี) ก่อนอ่าน
                db.importPendingScores(appContext);
                items = db.getAllScores();
            } catch (SQLException | IllegalStateException e) {
                Log.e(TAG, "Could not load high scores", e);
                runOnUiThread(() -> {
                    if (isUiGone()) return;
                    Toast.makeText(this, R.string.toast_high_score_load_failed, Toast.LENGTH_SHORT).show();
                });
                return;
            }
            runOnUiThread(() -> {
                if (isUiGone()) return;
                showScores(items);
                restoreDeleteDialog(items);
            });
        });
    }

    private void showScores(List<ScoreItem> items) {
        adapter.setItems(items);
        // ตั้ง empty view หลังโหลดเสร็จครั้งแรก ไม่ให้ข้อความ "ยังไม่มีคะแนน" กะพริบตอนกำลังโหลด
        if (lvHighScores.getEmptyView() == null) lvHighScores.setEmptyView(tvEmpty);
    }

    // =====================================================================
    // ลบข้อมูล (ยืนยันด้วย AlertDialog)
    // =====================================================================

    private void showDeleteDialog(@NonNull ScoreItem item) {
        if (deleteDialog != null && deleteDialog.isShowing()) return;
        pendingDeleteId = item.getId();
        deleteDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_delete_title)
                .setMessage(getString(R.string.dialog_delete_message, item.getName(), item.getScore()))
                .setPositiveButton(R.string.btn_delete, (dialog, which) -> deleteScore(item))
                .setNegativeButton(R.string.btn_cancel, (dialog, which) -> clearPendingDelete())
                .setOnCancelListener(dialog -> clearPendingDelete())
                .create();
        deleteDialog.show();
    }

    private void clearPendingDelete() {
        pendingDeleteId = NO_PENDING_DELETE;
    }

    /** หลังหมุนจอ ถ้า Dialog เคยเปิดค้างอยู่ ให้เปิดกลับมาสำหรับรายการเดิม */
    private void restoreDeleteDialog(List<ScoreItem> items) {
        if (pendingDeleteId == NO_PENDING_DELETE) return;
        if (deleteDialog != null && deleteDialog.isShowing()) return;
        for (ScoreItem item : items) {
            if (item.getId() == pendingDeleteId) {
                showDeleteDialog(item);
                return;
            }
        }
        clearPendingDelete(); // รายการถูกลบไปแล้ว
    }

    private void deleteScore(@NonNull ScoreItem item) {
        clearPendingDelete();
        dbExecutor.execute(() -> {
            boolean deleted;
            List<ScoreItem> items;
            try {
                deleted = db.deleteScore(item.getId());
                items = db.getAllScores();
            } catch (SQLException | IllegalStateException e) {
                Log.e(TAG, "Could not delete score " + item.getId(), e);
                deleted = false;
                items = null;
            }
            boolean ok = deleted;
            List<ScoreItem> result = items;
            runOnUiThread(() -> {
                if (isUiGone()) return;
                Toast.makeText(this, ok ? R.string.toast_score_deleted : R.string.toast_delete_failed,
                        Toast.LENGTH_SHORT).show();
                if (result != null) showScores(result);
            });
        });
    }

    // =====================================================================
    // Lifecycle
    // =====================================================================

    private boolean isUiGone() {
        return isFinishing() || isDestroyed();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(STATE_PENDING_DELETE_ID, pendingDeleteId);
    }

    @Override
    protected void onDestroy() {
        if (deleteDialog != null) deleteDialog.dismiss();
        dbExecutor.shutdown();
        super.onDestroy();
    }

    // =====================================================================
    // Adapter
    // =====================================================================

    /** แสดง 1 แถวด้วยรูปแบบ score_row_format: "1. ชื่อ — 120 คะแนน · 5 ★" */
    private static final class ScoreAdapter extends ArrayAdapter<ScoreItem> {

        ScoreAdapter(@NonNull Context context) {
            super(context, android.R.layout.simple_list_item_1, new ArrayList<>());
        }

        void setItems(@NonNull List<ScoreItem> items) {
            setNotifyOnChange(false);
            clear();
            addAll(items);
            notifyDataSetChanged();
        }

        @Override
        public long getItemId(int position) {
            ScoreItem item = getItem(position);
            return item == null ? position : item.getId();
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            TextView row = (TextView) super.getView(position, convertView, parent);
            ScoreItem item = getItem(position);
            if (item != null) {
                row.setText(getContext().getString(R.string.score_row_format,
                        position + 1, item.getName(), item.getScore(), item.getRating()));
            }
            return row;
        }
    }
}
