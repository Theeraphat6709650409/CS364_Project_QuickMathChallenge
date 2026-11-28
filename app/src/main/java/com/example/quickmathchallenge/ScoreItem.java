package com.example.quickmathchallenge;

import androidx.annotation.NonNull;

/**
 * Model ของคะแนน 1 แถวในตาราง high_scores (คนที่ 5)
 *
 * เป็น immutable object: สร้างครั้งเดียวแล้วแก้ค่าไม่ได้ ป้องกันข้อมูลในลิสต์ถูกแก้โดยไม่ตั้งใจ
 * ถ้าอนาคตเพิ่มคอลัมน์ (เช่น ระดับความยาก/เครื่องหมาย) ให้เพิ่ม field + getter ที่นี่
 * และอ่านค่าใน DatabaseHelper.readScore() ตามลำดับเดียวกัน
 */
public final class ScoreItem {

    /** ช่วงดาวของ RatingBar ตอนจบเกม (1–5 ดาว) */
    public static final int MIN_RATING = 1;
    public static final int MAX_RATING = 5;

    private final long id;
    private final String name;
    private final int score;
    private final int rating;
    private final long createdAt;

    public ScoreItem(long id, @NonNull String name, int score, int rating, long createdAt) {
        this.id = id;
        this.name = name;
        this.score = score;
        this.rating = rating;
        this.createdAt = createdAt;
    }

    public long getId() { return id; }

    @NonNull
    public String getName() { return name; }

    public int getScore() { return score; }

    public int getRating() { return rating; }

    /** เวลาที่บันทึก (System.currentTimeMillis) ใช้ตัดสินอันดับเมื่อคะแนนและดาวเท่ากัน */
    public long getCreatedAt() { return createdAt; }

    /** บีบค่าดาวให้อยู่ในช่วง 1–5 เสมอ */
    public static int clampRating(int rating) {
        return Math.max(MIN_RATING, Math.min(MAX_RATING, rating));
    }

    @NonNull
    @Override
    public String toString() {
        return "ScoreItem{id=" + id + ", name='" + name + "', score=" + score
                + ", rating=" + rating + ", createdAt=" + createdAt + '}';
    }
}
