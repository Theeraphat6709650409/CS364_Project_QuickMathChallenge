
package com.example.quickmathchallenge;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/**
 * ไฟล์ชั่วคราวจากคนที่ 3 เพื่อใช้ทดสอบว่าค่าจากหน้าเมนูส่งมาถูกต้อง
 * คนที่ 4: ลบไฟล์นี้ทิ้งแล้วเขียน GameActivity จริงทับได้เลย
 * (อ่านค่าจาก Intent ด้วย key ชุดเดียวกับตัวอย่างข้างล่างนี้)
 */
public class GameActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // ค่าที่ MainActivity ส่งมา
        String name = getIntent().getStringExtra(MainActivity.EXTRA_NAME);
        int maxNumber = getIntent().getIntExtra(MainActivity.EXTRA_MAX_NUMBER, 10);
        int operator = getIntent().getIntExtra(MainActivity.EXTRA_OPERATOR, 0); // 0 = +, 1 = -, 2 = ×
        boolean musicOn = getIntent().getBooleanExtra(MainActivity.EXTRA_MUSIC_ON, true);

        String[] operatorSymbols = {"+", "-", "×"};

        TextView tv = new TextView(this);
        tv.setTextSize(20);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(48, 48, 48, 48);
        tv.setText("GameActivity (ชั่วคราว)\n\n"
                + "name = " + name + "\n"
                + "maxNumber = " + maxNumber + "\n"
                + "operator = " + operator + " (" + operatorSymbols[operator] + ")\n"
                + "musicOn = " + musicOn);

        setContentView(tv);
    }
}
